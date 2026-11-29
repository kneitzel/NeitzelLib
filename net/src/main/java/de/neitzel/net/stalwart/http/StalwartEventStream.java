package de.neitzel.net.stalwart.http;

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

/** Reads bounded UTF-8 server-sent events from an authenticated Stalwart endpoint. */
final class StalwartEventStream {
    private static final int MAX_EVENT_CHARS = 256 * 1024;

    @FunctionalInterface
    interface Event {
        boolean accept(String name, String data, java.util.function.BooleanSupplier stopped) throws IOException;
    }

    private StalwartEventStream() { }

    static CompletableFuture<Void> receive(HttpClient http, HttpRequest request, Duration deadline, Event onEvent) {
        var result = new CompletableFuture<Void>();
        var active = new AtomicReference<Closeable>();
        var worker = Thread.ofVirtual().unstarted(() -> {
            try {
                if (result.isDone()) return;
                var response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
                try (var stream = response.body()) {
                    active.set(stream);
                    if (result.isDone()) return;
                    if (response.statusCode() != 200) throw new StalwartHttpException(response.statusCode(), "");
                    String media = response.headers().firstValue("Content-Type").orElse("").split(";",2)[0];
                    if (!media.trim().equalsIgnoreCase("text/event-stream")) throw new IOException("Expected Stalwart event stream");
                    var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
                    consume(reader,onEvent,result::isDone);
                } finally {
                    active.set(null);
                }
                result.complete(null);
            } catch (Exception failure) {
                result.completeExceptionally(failure);
            }
        });
        result.whenComplete((ignored, failure) -> {
            if (failure != null && Thread.currentThread() != worker) {
                worker.interrupt();
                var stream = active.get();
                if (stream != null) {
                    try { stream.close(); } catch (IOException ignoredClose) { /* Original outcome is retained. */ }
                }
            }
        });
        // One-shot diagnostics own a total deadline; passive subscriptions keep reading until cancellation or EOF.
        if (deadline != null) result.orTimeout(deadline.toNanos(), TimeUnit.NANOSECONDS);
        worker.start();
        return result;
    }

    private static void consume(BufferedReader reader, Event onEvent, java.util.function.BooleanSupplier stopped) throws IOException {
        var data = new StringBuilder();
        var name = "";
        var line = new StringBuilder();
        boolean skipLf = false;
        boolean first = true;
        for (int ch; (ch=reader.read()) != -1;) {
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
                if (line.length() >= MAX_EVENT_CHARS) throw new IOException("Stalwart event line too large");
                line.append((char) ch);
                continue;
            }
            if (line.isEmpty()) {
                if (!data.isEmpty() && onEvent.accept(name, data.substring(0,data.length()-1), stopped)) return;
                data.setLength(0);
                name = "";
            } else if (line.charAt(0) != ':') {
                String text = line.toString();
                int colon = text.indexOf(':');
                String key = colon < 0 ? text : text.substring(0,colon);
                String value = colon < 0 ? "" : text.substring(colon+1);
                if (value.startsWith(" ")) value = value.substring(1);
                if (key.equals("event")) name = value;
                if (key.equals("data")) {
                    if (data.length() + value.length() + 1 > MAX_EVENT_CHARS) throw new IOException("Stalwart event too large");
                    data.append(value).append('\n');
                }
            }
            line.setLength(0);
        }
        throw new EOFException("Stalwart event stream closed before completion");
    }
}
