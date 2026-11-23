package com.pellx.dictation;

/** Minimal parser for the flat text/voice request sent by this app. */
final class JsonReader {
    private final String source;
    private int position;

    JsonReader(String source) {
        this.source = source;
    }

    String getString(String name) {
        position = 0;
        skipWhitespace();
        expect('{');
        skipWhitespace();
        if (take('}')) throw error("Missing field: " + name);
        while (true) {
            String key = readString();
            skipWhitespace();
            expect(':');
            skipWhitespace();
            if (key.equals(name)) return readString();
            skipValue();
            skipWhitespace();
            if (take('}')) break;
            expect(',');
            skipWhitespace();
        }
        throw error("Missing field: " + name);
    }

    private String readString() {
        skipWhitespace();
        expect('"');
        StringBuilder result = new StringBuilder();
        while (position < source.length()) {
            char value = source.charAt(position++);
            if (value == '"') return result.toString();
            if (value == '\\') {
                if (position >= source.length()) throw error("Incomplete escape");
                char escaped = source.charAt(position++);
                switch (escaped) {
                    case '"': case '\\': case '/': result.append(escaped); break;
                    case 'b': result.append('\b'); break;
                    case 'f': result.append('\f'); break;
                    case 'n': result.append('\n'); break;
                    case 'r': result.append('\r'); break;
                    case 't': result.append('\t'); break;
                    case 'u':
                        if (position + 4 > source.length()) throw error("Incomplete Unicode escape");
                        try {
                            result.append((char) Integer.parseInt(source.substring(position, position + 4), 16));
                        } catch (NumberFormatException exception) {
                            throw error("Invalid Unicode escape");
                        }
                        position += 4;
                        break;
                    default: throw error("Invalid escape");
                }
            } else {
                if (value < 0x20) throw error("Control character in string");
                result.append(value);
            }
        }
        throw error("Unterminated string");
    }

    private void skipValue() {
        skipWhitespace();
        if (position >= source.length()) throw error("Missing value");
        char start = source.charAt(position);
        if (start == '"') {
            readString();
            return;
        }
        if (start == '{' || start == '[') {
            char close = start == '{' ? '}' : ']';
            position++;
            skipWhitespace();
            if (take(close)) return;
            while (true) {
                if (start == '{') {
                    readString();
                    skipWhitespace();
                    expect(':');
                }
                skipValue();
                skipWhitespace();
                if (take(close)) return;
                expect(',');
                skipWhitespace();
            }
        }
        int end = position;
        while (end < source.length() && ",}] \t\r\n".indexOf(source.charAt(end)) < 0) end++;
        String value = source.substring(position, end);
        if (!value.matches("true|false|null|-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")) {
            throw error("Invalid value");
        }
        position = end;
    }

    private void skipWhitespace() {
        while (position < source.length() && " \t\r\n".indexOf(source.charAt(position)) >= 0) position++;
    }

    private boolean take(char expected) {
        if (position < source.length() && source.charAt(position) == expected) {
            position++;
            return true;
        }
        return false;
    }

    private void expect(char expected) {
        if (!take(expected)) throw error("Expected " + expected);
    }

    private IllegalArgumentException error(String message) {
        return new IllegalArgumentException(message);
    }
}
