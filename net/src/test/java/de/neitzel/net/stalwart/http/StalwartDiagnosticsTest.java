package de.neitzel.net.stalwart.http;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Checks unauthenticated health endpoints and streaming delivery diagnostics. */
class StalwartDiagnosticsTest {
    /** Creates an isolated test instance for JUnit. */
    StalwartDiagnosticsTest() {}

    /** Loopback HTTP listener owned by this fixture. */
    private HttpServer server;
    /** Administrative HTTP client pointing at the loopback server. */
    private StalwartAccess access;
    /** Controlled recipient used by the delivery diagnostics fixture. */
    private static final String TARGET = "probe@example.test";

    /**
     * Starts a fresh loopback server for each test.
     * @throws IOException if the fixture cannot complete its I/O
     */
    @BeforeEach void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.start();
        access = new StalwartAccess(URI.create("http://127.0.0.1:"+server.getAddress().getPort()), Duration.ofSeconds(7), () -> "Bearer test");
    }

    /** Closes the fixture client and stops its loopback listener. */
    @AfterEach void stop() { access.close(); server.stop(0); }

    /** Checks that anonymous liveness and readiness requests can yield different results. */
    @Test void distinguishesProcessLivenessFromStorageReadinessWithoutCredentials() {
        var auth = new java.util.concurrent.atomic.AtomicReference<String>("unvisited");
        for (String endpoint : List.of("live","ready")) {
            server.createContext("/healthz/"+endpoint, ex -> {
                try (ex) {
                    auth.set(ex.getRequestHeaders().getFirst("Authorization"));
                    ex.sendResponseHeaders(endpoint.equals("live") ? 200 : 503,-1);
                }
            });
        }
        assertEquals(200,access.liveness().join());
        assertEquals(503,access.readiness().join());
        assertNull(auth.get());
    }

    /** Checks streamed target and stage records and the requirement for a final completion frame. */
    @Test void streamsTargetAndStageDataAndRequiresACompletedFrame() {
        var events = new CopyOnWriteArrayList<StalwartDeliveryStage>();
        var frames = new java.util.concurrent.atomic.AtomicReference<>(String.join("\r\n",
                ": server heartbeat", "", "event: event", "data: [{\"type\":\"readGreetingSuccess\",\"elapsed\":12}]","",
                "event: event","data: [{\"type\":\"rcptToError\",\"elapsed\":4,\"reason\":\"550 rejected\"}]","",
                "event: event","data: [{\"type\":\"completed\"}]","",""));
        server.createContext("/api/live/delivery/", ex -> {
            try (ex) {
                if (!TARGET.equals(ex.getRequestURI().getPath().substring("/api/live/delivery/".length()))
                        || !"Bearer test".equals(ex.getRequestHeaders().getFirst("Authorization"))) {
                    ex.sendResponseHeaders(403,-1);
                    return;
                }
                ex.getResponseHeaders().set("Content-Type","text/event-stream; charset=utf-8");
                byte[] payload = frames.get().getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(200,payload.length);
                ex.getResponseBody().write(payload);
            }
        });
        access.diagnoseDelivery(TARGET,events::add).join();
        assertEquals(List.of("readGreetingSuccess","rcptToError","completed"),events.stream().map(StalwartDeliveryStage::type).toList());
        assertEquals(4L,events.get(1).elapsedMillis());
        assertEquals(TARGET,events.get(1).target());
        assertEquals("550 rejected",events.get(1).reason());
        frames.set("event: event\ndata: [{\"type\":\"mxLookupStart\"}]\n\n");
        var cut = assertThrows(CompletionException.class, () -> access.diagnoseDelivery(TARGET, events::add).join());
        assertInstanceOf(java.io.EOFException.class,cut.getCause());
        var denied = assertThrows(CompletionException.class, () -> access.diagnoseDelivery("restricted.test", events::add).join());
        assertEquals(403,assertInstanceOf(StalwartHttpException.class,denied.getCause()).status());
    }

    /**
     * Checks that cancellation prevents later callbacks from an already buffered stream chunk.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test void cancellationStopsCallbacksWithinAnAlreadyBufferedBatch() throws Exception {
        var first = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var late = new CountDownLatch(1);
        server.createContext("/api/live/delivery/", ex -> {
            try (ex) {
                ex.getResponseHeaders().set("Content-Type","text/event-stream");
                byte[] data = "event: event\ndata: [{\"type\":\"ehloStart\"},{\"type\":\"completed\"}]\n\n"
                        .getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(200,data.length);
                ex.getResponseBody().write(data);
            }
        });
        var task = access.diagnoseDelivery(TARGET, event -> {
            if (event.type().equals("completed")) late.countDown();
            else {
                first.countDown();
                try { release.await(2,TimeUnit.SECONDS); }
                catch (InterruptedException ignored) { /* Caller deliberately clears interrupt status. */ }
            }
        });
        assertTrue(first.await(2,TimeUnit.SECONDS));
        assertTrue(task.cancel(true));
        release.countDown();
        assertFalse(late.await(200,TimeUnit.MILLISECONDS));
    }

    /**
     * Checks that cancelling a stalled diagnostic stream closes the underlying connection.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test void cancellingAStalledStreamClosesTheServerConnection() throws Exception {
        var stage = new CountDownLatch(1);
        var closed = new CountDownLatch(1);
        server.createContext("/api/live/delivery/",ex -> {
            try (ex) {
                ex.getResponseHeaders().set("Content-Type","text/event-stream");
                ex.sendResponseHeaders(200,0);
                ex.getResponseBody().write("event: event\ndata: [{\"type\":\"ehloStart\"}]\n\n".getBytes(StandardCharsets.UTF_8));
                ex.getResponseBody().flush();
                byte[] ping = (":"+".".repeat(2000)+"\n\n").getBytes(StandardCharsets.UTF_8);
                while (true) { ex.getResponseBody().write(ping); ex.getResponseBody().flush(); }
            } catch (IOException disconnected) { closed.countDown(); }
        });
        var task = access.diagnoseDelivery(TARGET, ignored -> stage.countDown());
        assertTrue(stage.await(3, TimeUnit.SECONDS));
        assertTrue(task.cancel(true));
        assertTrue(closed.await(3, TimeUnit.SECONDS));
    }
}
