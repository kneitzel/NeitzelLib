package de.neitzel.net.jmap;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.io.TempDir;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** Exercises discovery, authorization boundaries and public client usage. */
class JmapClientTest {
    /** Creates an isolated test instance for JUnit. */
    JmapClientTest() {}

    /** Capability URI used by the selected test account. */
    private static final String CAPABILITY = "urn:example:test";
    /** Standard JMAP Core capability identifier. */
    private static final String CORE = "urn:ietf:params:jmap:core";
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
     * Discovers two accounts and verifies that calls reach the endpoint published for the selected session.
     */
    @Test
    void discoversAccountsAndCallsThePublishedEndpointForTheSelectedAccount() {
        var request = new AtomicReference<String>();
        var auth = new AtomicReference<String>();
        server.createContext("/.well-known/jmap", exchange -> {
            exchange.getResponseHeaders().add("Location", "/session");
            respond(exchange, 302, "");
        });
        server.createContext("/session", exchange -> respond(exchange, 200, sessionJson()));
        server.createContext("/tenant/api", exchange -> {
            auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            request.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            respond(exchange, 200, "{\"methodResponses\":[[\"Thing/get\",{},\"0\"]],\"sessionState\":\"S\"}");
        });
        try (var client = new JmapClient(origin, Duration.ofSeconds(5), Map.of(origin, () -> "Bearer test"))) {
            var session = client.discover().join();
            assertEquals("A", session.primaryAccounts().get(CAPABILITY));
            assertEquals(2, session.accounts().size());
            assertTrue(session.accounts().get("B").readOnly());
            assertFalse(session.capabilities().containsKey(CAPABILITY));
            assertFalse(session.accounts().get("B").capabilities().containsKey("urn:example:other"));
            assertEquals(3, ((Number) session.capabilities().get(CORE).get("maxCallsInRequest")).intValue());
            assertEquals(origin + "/upload/{accountId}", session.uploadUrl());
            assertEquals("S", session.state());
            client.callAccount(session, "B", CAPABILITY, "Thing/get", Map.of()).join();
            assertEquals("Bearer test", auth.get());
            assertEquals(com.google.gson.JsonParser.parseString("{\"using\":[\"urn:ietf:params:jmap:core\",\"urn:example:test\"],"
                    + "\"methodCalls\":[[\"Thing/get\",{\"accountId\":\"B\"},\"0\"]]}"), com.google.gson.JsonParser.parseString(request.get()));
        }
    }

    /**
     * Checks that a cross-origin session redirect receives only its own credential.
     * @throws IOException if the fixture cannot complete its I/O
     */
    @Test
    void redirectedSessionUsesOnlyCredentialsForTheReceivingOrigin() throws IOException {
        var destination = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var received = new AtomicReference<String>("unvisited");
        destination.createContext("/session", exchange -> {
            received.set(exchange.getRequestHeaders().getFirst("Authorization"));
            respond(exchange, 401, "diagnostic with confidential data");
        });
        destination.start();
        try (var client = new JmapClient(origin, Duration.ofSeconds(2), Map.of(origin, () -> "Bearer local"))) {
            server.createContext("/custom", exchange -> {
                exchange.getResponseHeaders().add("Location",
                        "http://127.0.0.1:" + destination.getAddress().getPort() + "/session");
                respond(exchange, 307, "");
            });
            var failure = assertThrows(CompletionException.class, () -> client.openSession(origin.resolve("/custom")).join());
            var rejected = assertInstanceOf(JmapHttpException.class, failure.getCause());
            assertEquals(401, rejected.status());
            assertFalse(rejected.getMessage().contains("confidential"));
            assertNull(received.get());
        } finally {
            destination.stop(0);
        }
    }

    /**
     * Distinguishes caller cancellation from an expired session deadline.
     * @throws InterruptedException if interrupted while awaiting the fixture
     */
    @Test
    void explicitlyCancelledSessionAndExpiredDeadlineAreDistinct() throws InterruptedException {
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        server.createContext("/slow", exchange -> {
            try (exchange) {
                started.countDown();
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        });
        try (var interactive = new JmapClient(origin, Duration.ofSeconds(10), Map.of());
             var impatient = new JmapClient(origin, Duration.ofMillis(200), Map.of())) {
            var cancelled = interactive.openSession(origin.resolve("/slow"));
            assertTrue(started.await(3, TimeUnit.SECONDS));
            assertTrue(cancelled.cancel(true));
            assertThrows(CancellationException.class, cancelled::join);
            var expired = impatient.openSession(origin.resolve("/slow"));
            var failure = assertThrows(CompletionException.class, expired::join);
            assertInstanceOf(TimeoutException.class, failure.getCause());
        } finally {
            release.countDown();
        }
    }

    /**
     * Compiles a standalone standard-JMAP consumer with the net artifact as its only library.
     * @param directory temporary compilation directory
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void compilesStandardConsumerWithOnlyTheNetArtifact(@TempDir Path directory) throws Exception {
        var source = directory.resolve("Consumer.java");
        Files.writeString(source, """
                import java.net.URI;
                import java.time.Duration;
                import java.util.Map;
                import de.neitzel.net.jmap.JmapClient;
                class Consumer {
                    String read(URI origin) {
                        try (var client = new JmapClient(origin, Duration.ofSeconds(10), Map.of())) {
                            return client.discover().join().accounts().get("A").name();
                        }
                    }
                }
                """);
        String onlyNet = Path.of(JmapClient.class.getProtectionDomain().getCodeSource()
                .getLocation().toURI()).toString();
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, "-proc:none",
                "-classpath", onlyNet, "-d", directory.toString(), source.toString()));
    }

    /**
     * Describes the two fixture accounts and their different capabilities.
     * @return session discovery response body
     */
    private String sessionJson() {
        return """
                {"capabilities":{"urn:ietf:params:jmap:core":{"maxCallsInRequest":3},
                "urn:example:other":{}},"username":"someone","state":"S",
                "accounts":{"A":{"name":"First","isPersonal":true,"isReadOnly":false,
                "accountCapabilities":{"urn:example:test":{},"urn:example:other":{}}},
                "B":{"name":"Shared","isPersonal":false,"isReadOnly":true,"accountCapabilities":{"urn:example:test":{}}}},
                "primaryAccounts":{"urn:example:test":"A"},"apiUrl":"%1$s/tenant/api",
                "downloadUrl":"%1$s/blob/{accountId}/{blobId}/{name}?type={type}","uploadUrl":"%1$s/upload/{accountId}",
                "eventSourceUrl":"%1$s/events?types={types}&ping={ping}&closeafter={closeafter}"}
                """.formatted(origin);
    }

    /**
     * Writes the fixture's UTF-8 response and closes the exchange.
     * @param exchange loopback HTTP exchange
     * @param status fixture HTTP response code
     * @param value response body written by the fixture
     * @throws IOException if the fixture cannot complete its I/O
     */
    private static void respond(HttpExchange exchange, int status, String value) throws IOException {
        try (exchange) {
            byte[] body = value.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
        }
    }
}
