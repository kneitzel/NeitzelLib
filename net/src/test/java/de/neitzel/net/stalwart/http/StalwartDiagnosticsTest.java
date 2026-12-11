package de.neitzel.net.stalwart.http;

import com.sun.net.httpserver.HttpServer;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.SocketException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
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
        try (var listener = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             var client = new StalwartAccess(URI.create("http://127.0.0.1:" + listener.getLocalPort()),
                     Duration.ofSeconds(7), () -> "Bearer test")) {
            listener.setSoTimeout(3000);
            var peerClosed = new FutureTask<Void>(() -> {
                serveStalledStream(listener);
                return null;
            });
            Thread.startVirtualThread(peerClosed);
            var task = client.diagnoseDelivery(TARGET, ignored -> stage.countDown());
            assertTrue(stage.await(3, TimeUnit.SECONDS), "Expected the first diagnostic event");
            assertTrue(task.cancel(true));
            peerClosed.get(3, TimeUnit.SECONDS);
        }
    }

    /**
     * Serves one SSE frame and observes the peer closing the socket while the response is open.
     * @param listener loopback server for one HTTP/1.1 request
     * @throws IOException if the request, response or close probe fails unexpectedly
     */
    private static void serveStalledStream(ServerSocket listener) throws IOException {
        try (var socket = listener.accept()) {
            socket.setSoTimeout(6000);
            var request = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
            String header = request.readLine();
            assertNotNull(header, "Expected an HTTP request");
            assertTrue(header.startsWith("GET /api/live/delivery/"));
            do {
                header = request.readLine();
                assertNotNull(header, "Expected complete HTTP request headers");
            } while (!header.isEmpty());

            String event = "event: event\ndata: [{\"type\":\"ehloStart\"}]\n\n";
            String response = "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\n"
                    + "Transfer-Encoding: chunked\r\n\r\n"
                    + Integer.toHexString(event.length()) + "\r\n" + event + "\r\n";
            var output = socket.getOutputStream();
            output.write(response.getBytes(StandardCharsets.US_ASCII));
            output.flush();

            // Leave the chunked body open. Read the peer's close without filling its receive buffer.
            try {
                assertEquals(-1, request.read(), "Expected the client to close the connection");
            } catch (SocketException failure) {
                if (!"Connection reset".equals(failure.getMessage())
                        && !"Connection reset by peer".equals(failure.getMessage())) throw failure;
            }
        }
    }
}
