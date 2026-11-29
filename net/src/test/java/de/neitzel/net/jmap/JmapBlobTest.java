package de.neitzel.net.jmap;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

/** Exercises Core upload, download and cancellation against loopback endpoints. */
class JmapBlobTest {
    /** Creates an isolated test instance for JUnit. */
    JmapBlobTest() {}

    /** Temporary directory for transfer sources and destinations. */
    @TempDir Path storage;
    /** Loopback HTTP listener owned by this fixture. */
    private HttpServer server;
    /** Server origin used for endpoint discovery. */
    private URI origin;

    /**
     * Starts a fresh loopback server for each test.
     * @throws IOException if the fixture cannot complete its I/O
     */
    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
    }

    /** Stops the loopback HTTP listener after each test. */
    @AfterEach
    void stop() {
        server.stop(0);
    }

    /**
     * Publishes fixture URL templates and upload limits.
     * @param limit advertised limit under test
     * @return session for the blob transfer fixture
     */
    private JmapSession session(int limit) {
        return new JmapSession("test", "s", origin.resolve("/api"),
                origin + "/files/{accountId}/{blobId}/{name}?type={type}",
                origin + "/uploads/{accountId}", "", Map.of(JmapSession.CORE, Map.of(
                "maxSizeUpload", limit, "maxConcurrentUpload", 1)),
                Map.of("A", new JmapSession.Account("test", true, false, Map.of())), Map.of());
    }

    /**
     * Checks file contents and origin-scoped credentials across published upload and download templates.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void streamsBinaryFileThroughPublishedTemplatesWithoutSharingAnotherOriginsCredential() throws Exception {
        Path source = storage.resolve("source");
        Path stored = storage.resolve("uploaded");
        Path target = storage.resolve("download");
        byte[] block = new byte[8192];
        new java.util.Random(123).nextBytes(block);
        try (var out = Files.newOutputStream(source)) {
            for (int n = 0; n < 512; n++) out.write(block);
        }
        var header = new AtomicReference<String>("unvisited");
        server.createContext("/uploads/A", exchange -> {
            try (exchange) {
                header.set(exchange.getRequestHeaders().getFirst("Authorization"));
                Files.copy(exchange.getRequestBody(), stored);
                byte[] json = ("{\"accountId\":\"A\",\"blobId\":\"B\",\"type\":\"application/octet-stream\","
                        + "\"size\":" + Files.size(stored) + "}").getBytes(java.nio.charset.StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(201, json.length);
                exchange.getResponseBody().write(json);
            }
        });
        var download = new AtomicReference<String>();
        server.createContext("/files/A/B/", exchange -> {
            try (exchange) {
                download.set(exchange.getRequestURI().toASCIIString());
                exchange.getResponseHeaders().set("Content-Type", "application/octet-stream");
                exchange.sendResponseHeaders(200, Files.size(stored));
                Files.copy(stored, exchange.getResponseBody());
            }
        });
        URI other = URI.create("https://example.test");
        try (var client = new JmapClient(other, Duration.ofSeconds(5), Map.of(other, () -> "Bearer example"))) {
            var session = session(4 * 1024 * 1024);
            var blob = client.upload(session, "A", "application/octet-stream", source).join();
            assertNull(header.get());
            assertEquals(Files.size(source), blob.size());
            assertEquals("B", blob.blobId());
            assertEquals(blob, client.download(session, "A", blob.blobId(), blob.type(), "Dok ö/?", target).join());
            assertEquals(-1, Files.mismatch(source, target));
            assertEquals("/files/A/B/Dok%20%C3%B6%2F%3F?type=application%2Foctet-stream", download.get());
            assertInstanceOf(IllegalArgumentException.class, assertThrows(CompletionException.class,
                    () -> client.upload(session(10), "A", blob.type(), source).join()).getCause());
        }
    }

    /**
     * Checks rejection of malformed upload metadata and preservation of a large proxy error's HTTP status.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void rejectsMalformedMetadataAndKeepsTheStatusOfLargeProxyErrors() throws Exception {
        var body = new AtomicReference<>("");
        var status = new java.util.concurrent.atomic.AtomicInteger(201);
        server.createContext("/uploads", exchange -> {
            try (exchange) {
                exchange.getRequestBody().transferTo(java.io.OutputStream.nullOutputStream());
                byte[] payload = body.get().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(status.get(), payload.length);
                exchange.getResponseBody().write(payload);
            }
        });
        Path source = Files.writeString(storage.resolve("upload"), "a");
        try (var client = new JmapClient(origin, Duration.ofSeconds(5), Map.of())) {
            for (String invalid : java.util.List.of(
                    "{'accountId':'A','blobId':1,'type':'text/plain','size':1}",
                    "{'accountId':'A','blobId':'B','type':true,'size':1}",
                    "{'accountId':'A','blobId':'B','type':'text/plain','size':'1'}",
                    "{'accountId':'A','blobId':'B','type':'image/png','size':1}")) {
                body.set(invalid.replace((char) 39, (char) 34));
                assertInstanceOf(IOException.class, assertThrows(CompletionException.class,
                        () -> client.upload(session(1), "A", "text/plain", source).join()).getCause());
            }
            body.set("{'accountId':'A','blobId':'B','type':'text/plain; charset=UTF-8','size':1}"
                    .replace((char) 39, (char) 34));
            assertEquals("text/plain; charset=UTF-8", client.upload(session(1), "A",
                    "Text/Plain; Charset=\"utf-8\"", source).join().type());
            status.set(413);
            body.set("x".repeat(100000));
            assertEquals(413, assertInstanceOf(JmapHttpException.class, assertThrows(CompletionException.class,
                    () -> client.upload(session(1), "A", "text/plain", source).join()).getCause()).status());
        }
    }

    /**
     * Checks that a failed upload releases its account's concurrency slot.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void appliesAccountLimitAndReleasesASlotOnARejectedUpload() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        server.createContext("/uploads/A", exchange -> {
            try (exchange) {
                entered.countDown();
                release.await(4, TimeUnit.SECONDS);
                exchange.sendResponseHeaders(403, -1);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        });
        var base = session(4096);
        var account = new JmapSession.Account("personal", true, false,
                Map.of(JmapSession.CORE, Map.of("maxSizeUpload", 4, "maxConcurrentUpload", 1)));
        var session = new JmapSession(base.username(), base.state(), base.apiUrl(), base.downloadUrl(),
                base.uploadUrl(), "", base.capabilities(), Map.of("A", account), Map.of());
        var file = Files.writeString(storage.resolve("content"), "short");
        try (var client = new JmapClient(origin, Duration.ofSeconds(6), Map.of())) {
            assertInstanceOf(IllegalArgumentException.class, assertThrows(CompletionException.class,
                    () -> client.upload(session, "A", "text/plain", file).join()).getCause());
            Files.writeString(file, "four");
            var pending = client.upload(session, "A", "text/plain", file);
            assertTrue(entered.await(3, TimeUnit.SECONDS));
            assertInstanceOf(IllegalStateException.class, assertThrows(CompletionException.class,
                    () -> client.upload(session, "A", "text/plain", file).join()).getCause());
            release.countDown();
            assertEquals(403, assertInstanceOf(JmapHttpException.class, assertThrows(CompletionException.class,
                    pending::join).getCause()).status());
            assertEquals(403, assertInstanceOf(JmapHttpException.class, assertThrows(CompletionException.class,
                    () -> client.upload(session, "A", "text/plain", file).join()).getCause()).status());
        } finally {
            release.countDown();
        }
    }

    /**
     * Checks that cancellation cannot interrupt an already claimed destination replacement.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void publicationOwnsCompletionOnceDestinationReplacementStarts() throws Exception {
        var result = new BlobPublication();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var metadata = new JmapBlob("A", "B", "text/plain", 0);
        Thread publisher = Thread.ofVirtual().start(() -> result.publish(metadata, () -> {
            entered.countDown();
            try {
                release.await();
            } catch (InterruptedException interrupted) {
                throw new IOException(interrupted);
            }
        }));
        try {
            assertTrue(entered.await(3, TimeUnit.SECONDS));
            assertFalse(result.cancel(true));
            assertFalse(result.completeExceptionally(new java.util.concurrent.TimeoutException()));
        } finally {
            release.countDown();
            publisher.join();
        }
        assertEquals(metadata, result.join());

        var cancelled = new BlobPublication();
        assertTrue(cancelled.cancel(true));
        cancelled.publish(metadata, () -> fail("Cancelled download replaced its destination"));
    }

    /**
     * Checks that cancellation releases a stalled download and preserves the existing file.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void cancellationClosesAStalledDownloadAndPreservesExistingTarget() throws Exception {
        var started = new CountDownLatch(1);
        var disconnected = new CountDownLatch(1);
        server.createContext("/files", exchange -> {
            try (exchange) {
                exchange.sendResponseHeaders(200, 0);
                byte[] block = new byte[8192];
                do {
                    exchange.getResponseBody().write(block);
                    exchange.getResponseBody().flush();
                    started.countDown();
                } while (true);
            } catch (IOException done) {
                disconnected.countDown();
            }
        });
        var target = Files.writeString(storage.resolve("destination"), "original");
        try (var client = new JmapClient(origin, Duration.ofSeconds(10), Map.of())) {
            var task = client.download(session(1), "A", "id", "text/plain", "probe", target);
            assertTrue(started.await(4, TimeUnit.SECONDS));
            assertTrue(task.cancel(true));
            assertTrue(disconnected.await(4, TimeUnit.SECONDS));
        }
        assertEquals("original", Files.readString(target));
    }
}
