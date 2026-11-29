package de.neitzel.net.http;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Java HTTP helper for bounded UTF-8 server-sent events, shared by Standard JMAP
 * Core (RFC 8620 §7.3) and Stalwart HTTP endpoints.
 */
public final class ServerSentEvents {
    /** Maximum buffered character count for an SSE event. */
    private static final int MAX_EVENT_CHARS = 256 * 1024;

    /** Transport interruption while opening or reading a server-sent event stream. */
    public static final class DisconnectedException extends IOException {
        /**
         * Wraps the I/O failure that interrupted the HTTP event stream.
         * @param cause underlying failure
         */
        private DisconnectedException(IOException cause) {
            super("HTTP event stream disconnected", cause);
        }
    }

    /** Receives one complete named HTTP SSE frame. */
    @FunctionalInterface
    public interface Event {
        /**
         * Receives one SSE event, with multiple data lines joined by a newline.
         * @param name wire event name, empty if omitted
         * @param data decoded wire data
         * @param stopped cancellation or timeout state for a callback that emits multiple values
         * @return true when this frame ends a finite protocol stream
         * @throws IOException for invalid event data
         */
        boolean accept(String name, String data, java.util.function.BooleanSupplier stopped)
                throws IOException;
    }

    /** Keeps this collection of static operations uninstantiable. */
    private ServerSentEvents() {}

    /**
     * Opens one already-authorized HTTP SSE request and processes frames in order.
     * @param http transport owned by the caller
     * @param request request with endpoint-specific credential policy
     * @param deadline total deadline for finite operations, null for a continuous subscription
     * @param statusFailure creates an exception for an unsuccessful HTTP response code
     * @param opened callback after successful SSE headers, before processing potentially buffered events
     * @param onEvent callback on a background thread
     * @return cancellable completion future, exceptional for truncated streams, invalid framing or HTTP errors
     */
    public static CompletableFuture<Void> receive(
            HttpClient http,
            HttpRequest request,
            Duration deadline,
            java.util.function.IntFunction<? extends IOException> statusFailure,
            Runnable opened,
            Event onEvent) {
        var result = new CompletableFuture<Void>();
        var active = new AtomicReference<Closeable>();
        var worker =
                Thread.ofVirtual()
                        .unstarted(
                                () -> {
                                    try {
                                        if (result.isDone()) return;
                                        HttpResponse<java.io.InputStream> response;
                                        try {
                                            response =
                                                    http.send(
                                                            request,
                                                            HttpResponse.BodyHandlers
                                                                    .ofInputStream());
                                        } catch (javax.net.ssl.SSLHandshakeException rejected) {
                                            throw rejected;
                                        } catch (IOException disconnected) {
                                            throw new DisconnectedException(disconnected);
                                        }
                                        try (var stream = response.body()) {
                                            active.set(stream);
                                            if (result.isDone()) return;
                                            if (response.statusCode() != 200)
                                                throw statusFailure.apply(response.statusCode());
                                            String media =
                                                    response.headers()
                                                            .firstValue("Content-Type")
                                                            .orElse("")
                                                            .split(";", 2)[0];
                                            if (!media.trim().equalsIgnoreCase("text/event-stream"))
                                                throw new IOException("Expected HTTP event stream");
                                            var reader =
                                                    new BufferedReader(
                                                            new InputStreamReader(
                                                                    stream,
                                                                    StandardCharsets.UTF_8));
                                            opened.run();
                                            consume(reader, onEvent, result::isDone);
                                        } finally {
                                            active.set(null);
                                        }
                                        result.complete(null);
                                    } catch (Exception failure) {
                                        result.completeExceptionally(failure);
                                    }
                                });
        result.whenComplete(
                (ignored, failure) -> {
                    if (failure != null && Thread.currentThread() != worker) {
                        worker.interrupt();
                        var stream = active.get();
                        if (stream != null) {
                            try {
                                stream.close();
                            } catch (IOException ignoredClose) {
                                /* Original outcome is retained. */
                            }
                        }
                    }
                });
        // One-shot diagnostics own a total deadline; passive subscriptions keep reading until
        // cancellation or EOF.
        if (deadline != null) result.orTimeout(deadline.toNanos(), TimeUnit.NANOSECONDS);
        worker.start();
        return result;
    }

    /**
     * Reads the next character and classifies an I/O failure as a disconnect.
     * @param reader character input from the HTTP response
     * @return the character or end-of-stream indicator
     * @throws IOException if the event stream disconnects during a read
     */
    private static int next(BufferedReader reader) throws IOException {
        try {
            return reader.read();
        } catch (IOException disconnected) {
            throw new DisconnectedException(disconnected);
        }
    }

    /**
     * Accumulates bounded SSE fields and dispatches complete events until cancellation or end of input.
     * @param reader character input from the HTTP response
     * @param onEvent consumer of complete SSE events
     * @param stopped predicate reporting requested cancellation
     * @throws IOException if the stream disconnects, an event exceeds the bound or event processing fails
     */
    private static void consume(
            BufferedReader reader, Event onEvent, java.util.function.BooleanSupplier stopped)
            throws IOException {
        var data = new StringBuilder();
        var name = "";
        var line = new StringBuilder();
        boolean skipLf = false;
        boolean first = true;
        for (int ch; (ch = next(reader)) != -1; ) {
            if (stopped.getAsBoolean()) return;
            if (first) {
                first = false;
                if (ch == 0xfeff) continue;
            }
            if (ch == '\n' && skipLf) {
                skipLf = false;
                continue;
            }
            skipLf = ch == '\r';
            if (ch != '\n' && ch != '\r') {
                if (line.length() >= MAX_EVENT_CHARS)
                    throw new IOException("HTTP event line too large");
                line.append((char) ch);
                continue;
            }
            if (line.isEmpty()) {
                if (!data.isEmpty()
                        && onEvent.accept(name, data.substring(0, data.length() - 1), stopped))
                    return;
                data.setLength(0);
                name = "";
            } else if (line.charAt(0) != ':') {
                String text = line.toString();
                int colon = text.indexOf(':');
                String key = colon < 0 ? text : text.substring(0, colon);
                String value = colon < 0 ? "" : text.substring(colon + 1);
                if (value.startsWith(" ")) value = value.substring(1);
                if (key.equals("event")) name = value;
                if (key.equals("data")) {
                    if (data.length() + value.length() + 1 > MAX_EVENT_CHARS)
                        throw new IOException("HTTP event too large");
                    data.append(value).append('\n');
                }
            }
            line.setLength(0);
        }
        throw new EOFException("HTTP event stream closed before completion");
    }
}
