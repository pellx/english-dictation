package com.pellx.dictation;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.EOFException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** App-private loopback endpoint. It accepts speech requests only from the packaged page. */
final class SpeechServer implements Closeable {
    private static final String APP_ORIGIN = "https://appassets.androidplatform.net";
    private final ServerSocket server;
    private final ExecutorService workers = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "speech-request");
        thread.setDaemon(true);
        return thread;
    });
    private volatile boolean running = true;

    SpeechServer() throws IOException {
        server = new ServerSocket();
        server.setReuseAddress(true);
        server.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 8);
        Thread listener = new Thread(this::listen, "speech-listener");
        listener.setDaemon(true);
        listener.start();
    }

    int getPort() {
        return server.getLocalPort();
    }

    private void listen() {
        while (running) {
            try {
                Socket socket = server.accept();
                socket.setSoTimeout(50000);
                workers.execute(() -> handle(socket));
            } catch (IOException exception) {
                if (running) exception.printStackTrace();
            } catch (RuntimeException exception) {
                exception.printStackTrace();
            }
        }
    }

    private void handle(Socket socket) {
        try (Socket connection = socket) {
            BufferedInputStream input = new BufferedInputStream(connection.getInputStream());
            BufferedOutputStream output = new BufferedOutputStream(connection.getOutputStream());
            String requestLine = readLine(input);
            if (requestLine == null) return;
            String[] parts = requestLine.split(" ");
            if (parts.length != 3) {
                send(output, 400, "text/plain; charset=utf-8", "Bad request".getBytes(StandardCharsets.UTF_8), false);
                return;
            }
            Map<String, String> headers = new HashMap<>();
            String line;
            while ((line = readLine(input)) != null && !line.isEmpty()) {
                int colon = line.indexOf(':');
                if (colon <= 0) throw new IOException("Invalid header");
                headers.put(line.substring(0, colon).trim().toLowerCase(Locale.US), line.substring(colon + 1).trim());
            }
            if (!APP_ORIGIN.equals(headers.get("origin"))) {
                send(output, 403, "text/plain; charset=utf-8", "Forbidden".getBytes(StandardCharsets.UTF_8), false);
                return;
            }
            if (!"/api/tts".equals(parts[1])) {
                send(output, 404, "text/plain; charset=utf-8", "Not found".getBytes(StandardCharsets.UTF_8), false);
                return;
            }
            if ("OPTIONS".equals(parts[0])) {
                send(output, 204, "text/plain", new byte[0], true);
                return;
            }
            if (!"POST".equals(parts[0])) {
                send(output, 405, "text/plain; charset=utf-8", "Method not allowed".getBytes(StandardCharsets.UTF_8), false);
                return;
            }
            int length = Integer.parseInt(headers.getOrDefault("content-length", "0"));
            if (length <= 0 || length > 4096) {
                send(output, 400, "text/plain; charset=utf-8", "Invalid request size".getBytes(StandardCharsets.UTF_8), false);
                return;
            }
            byte[] body = new byte[length];
            int offset = 0;
            while (offset < length) {
                int read = input.read(body, offset, length - offset);
                if (read < 0) throw new EOFException("Incomplete request");
                offset += read;
            }
            JsonReader request = new JsonReader(new String(body, StandardCharsets.UTF_8));
            try {
                byte[] audio = EdgeSpeech.synthesize(request.getString("text"), request.getString("voice"));
                send(output, 200, "audio/mpeg", audio, false);
            } catch (IllegalArgumentException exception) {
                send(output, 400, "text/plain; charset=utf-8", "Invalid speech request".getBytes(StandardCharsets.UTF_8), false);
            } catch (Exception exception) {
                exception.printStackTrace();
                send(output, 502, "text/plain; charset=utf-8", "Speech synthesis failed".getBytes(StandardCharsets.UTF_8), false);
            }
        } catch (Exception exception) {
            if (running) exception.printStackTrace();
        }
    }

    private static String readLine(BufferedInputStream input) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        while (line.size() < 16384) {
            int value = input.read();
            if (value < 0) return line.size() == 0 ? null : line.toString(StandardCharsets.UTF_8.name());
            if (value == '\n') {
                byte[] bytes = line.toByteArray();
                int length = bytes.length > 0 && bytes[bytes.length - 1] == '\r' ? bytes.length - 1 : bytes.length;
                return new String(bytes, 0, length, StandardCharsets.UTF_8);
            }
            line.write(value);
        }
        throw new IOException("Header line too long");
    }

    private static void send(BufferedOutputStream output, int status, String type, byte[] body, boolean preflight)
            throws IOException {
        String reason = status == 200 ? "OK" : status == 204 ? "No Content" : status == 400 ? "Bad Request"
            : status == 403 ? "Forbidden" : status == 404 ? "Not Found" : status == 405 ? "Method Not Allowed" : "Bad Gateway";
        String headers = "HTTP/1.1 " + status + " " + reason + "\r\n"
            + "Content-Type: " + type + "\r\n"
            + "Content-Length: " + body.length + "\r\n"
            + "Access-Control-Allow-Origin: " + APP_ORIGIN + "\r\n"
            + "Vary: Origin\r\n"
            + "Cache-Control: no-store\r\n"
            + "Connection: close\r\n"
            + (preflight ? "Access-Control-Allow-Methods: POST, OPTIONS\r\n"
                + "Access-Control-Allow-Headers: Content-Type\r\n"
                + "Access-Control-Allow-Private-Network: true\r\n"
                + "Access-Control-Max-Age: 600\r\n" : "")
            + "\r\n";
        output.write(headers.getBytes(StandardCharsets.US_ASCII));
        output.write(body);
        output.flush();
    }

    @Override public void close() throws IOException {
        running = false;
        server.close();
        workers.shutdownNow();
    }
}
