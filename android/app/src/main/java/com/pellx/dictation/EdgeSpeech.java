package com.pellx.dictation;

import org.java_websocket.client.WebSocketClient;
import org.java_websocket.drafts.Draft_6455;
import org.java_websocket.extensions.IExtension;
import org.java_websocket.extensions.permessage_deflate.PerMessageDeflateExtension;
import org.java_websocket.handshake.ServerHandshake;
import org.java_websocket.protocols.Protocol;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

final class EdgeSpeech {
    private static final Set<String> VOICES = new HashSet<>(Arrays.asList(
        "en-US-AvaNeural", "en-US-AndrewNeural", "en-US-EmmaNeural",
        "en-US-BrianNeural", "en-US-JennyNeural", "en-US-GuyNeural",
        "en-US-AriaNeural", "en-US-ChristopherNeural", "en-US-EricNeural",
        "en-US-MichelleNeural", "en-US-RogerNeural", "en-US-SteffanNeural"
    ));

    private EdgeSpeech() {}

    static byte[] synthesize(String text, String voice) throws Exception {
        if (text == null || text.trim().isEmpty() || text.length() > 1000) {
            throw new IllegalArgumentException("Invalid speech text");
        }
        if (!VOICES.contains(voice)) throw new IllegalArgumentException("Unsupported voice");
        Exception lastFailure = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                return synthesizeOnce(text, voice);
            } catch (Exception exception) {
                lastFailure = exception;
            }
        }
        throw lastFailure;
    }

    private static byte[] synthesizeOnce(String text, String voice) throws Exception {
        String url = "wss://api.msedgeservices.com/tts/cognitiveservices/websocket/v1"
            + "?Ocp-Apim-Subscription-Key=" + EdgeToken.CLIENT_TOKEN
            + "&Sec-MS-GEC=" + EdgeToken.generate(System.currentTimeMillis() / 1000)
            + "&Sec-MS-GEC-Version=" + EdgeToken.VERSION;
        Map<String, String> headers = new HashMap<>();
        headers.put("Pragma", "no-cache");
        headers.put("Cache-Control", "no-cache");
        headers.put("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36 Edg/143.0.0.0");
        headers.put("Accept-Encoding", "gzip, deflate, br, zstd");
        headers.put("Accept-Language", "en-US,en;q=0.9");
        SpeechSocket socket = new SpeechSocket(URI.create(url), headers);
        try {
            if (!socket.connectBlocking(20, TimeUnit.SECONDS)) {
                if (socket.failure != null) throw socket.failure;
                throw new GeneralSecurityException("Speech connection timed out");
            }
            socket.send("Content-Type:application/json; charset=utf-8\r\nPath:speech.config\r\n\r\n"
                + "{\"context\":{\"synthesis\":{\"audio\":{\"metadataoptions\":{"
                + "\"sentenceBoundaryEnabled\":\"false\",\"wordBoundaryEnabled\":\"true\"},"
                + "\"outputFormat\":\"audio-24khz-48kbitrate-mono-mp3\"}}}}");
            byte[] random = new byte[16];
            new SecureRandom().nextBytes(random);
            StringBuilder requestId = new StringBuilder(32);
            for (byte value : random) requestId.append(String.format("%02x", value & 255));
            String escaped = escapeXml(text);
            socket.send("X-RequestId:" + requestId + "\r\nContent-Type:application/ssml+xml"
                + "\r\nPath:ssml\r\n\r\n<speak version=\"1.0\" "
                + "xmlns=\"http://www.w3.org/2001/10/synthesis\" "
                + "xmlns:mstts=\"https://www.w3.org/2001/mstts\" xml:lang=\"en-US\">"
                + "<voice name=\"" + voice + "\"><prosody rate=\"+0%\" pitch=\"+0%\" "
                + "volume=\"+0%\">" + escaped + "</prosody></voice></speak>");
            return socket.awaitAudio(45, TimeUnit.SECONDS);
        } finally {
            socket.closeBlocking();
        }
    }

    private static String escapeXml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;").replace("'", "&apos;");
    }

    private static final class SpeechSocket extends WebSocketClient {
        private final Object monitor = new Object();
        private final ByteArrayOutputStream audio = new ByteArrayOutputStream();
        private boolean finished;
        private Exception failure;

        SpeechSocket(URI uri, Map<String, String> headers) {
            super(uri, new Draft_6455(
                Collections.singletonList((IExtension) new PerMessageDeflateExtension()),
                Collections.singletonList(new Protocol("")), 4 * 1024 * 1024), headers);
            addHeader("Origin", "chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold");
            setConnectionLostTimeout(20);
        }

        @Override public void onOpen(ServerHandshake handshake) {}

        @Override public void onMessage(String message) {
            if (message.contains("Path:turn.end")) {
                synchronized (monitor) {
                    finished = true;
                    monitor.notifyAll();
                }
            }
        }

        @Override public void onMessage(ByteBuffer message) {
            byte[] bytes = new byte[message.remaining()];
            message.get(bytes);
            if (bytes.length < 2) {
                fail(new IllegalArgumentException("Invalid audio frame"));
                return;
            }
            int offset = ((bytes[0] & 255) << 8 | (bytes[1] & 255)) + 2;
            if (offset > bytes.length) {
                fail(new IllegalArgumentException("Invalid audio header"));
                return;
            }
            synchronized (monitor) {
                if (!finished && audio.size() + bytes.length - offset <= 4 * 1024 * 1024) {
                    audio.write(bytes, offset, bytes.length - offset);
                } else if (!finished) {
                    failure = new IllegalArgumentException("Audio response too large");
                    finished = true;
                }
                monitor.notifyAll();
            }
        }

        @Override public void onClose(int code, String reason, boolean remote) {
            synchronized (monitor) {
                if (!finished) failure = new IllegalStateException(
                    "Speech connection closed before completion (code " + code + ": " + reason + ")");
                finished = true;
                monitor.notifyAll();
            }
        }

        @Override public void onError(Exception exception) {
            fail(exception);
        }

        private void fail(Exception exception) {
            synchronized (monitor) {
                failure = exception;
                finished = true;
                monitor.notifyAll();
            }
        }

        byte[] awaitAudio(long timeout, TimeUnit unit) throws Exception {
            long deadline = System.nanoTime() + unit.toNanos(timeout);
            synchronized (monitor) {
                while (!finished) {
                    long remaining = deadline - System.nanoTime();
                    if (remaining <= 0) throw new IllegalStateException("Speech synthesis timed out");
                    TimeUnit.NANOSECONDS.timedWait(monitor, remaining);
                }
                if (failure != null) throw failure;
                if (audio.size() == 0) throw new IllegalStateException("No audio received");
                return audio.toByteArray();
            }
        }
    }
}
