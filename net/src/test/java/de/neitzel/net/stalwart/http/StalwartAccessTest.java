package de.neitzel.net.stalwart.http;

import de.neitzel.net.jmap.JmapSession;
import java.util.Optional;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Exercises Stalwart HTTP authentication, versioned schemas and metadata limits. */
class StalwartAccessTest {
    /** Creates an isolated test instance for JUnit. */
    StalwartAccessTest() {}

    /** Loopback HTTP listener owned by this fixture. */
    private HttpServer server;
    /** Server origin used for endpoint discovery. */
    private URI origin;

    /**
     * Starts a fresh loopback server for each test.
     * @throws IOException if the fixture cannot complete its I/O
     */
    @BeforeEach
    void openServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        server.start();
    }

    /** Stops the loopback HTTP listener after each test. */
    @AfterEach
    void closeServer() {
        server.stop(0);
    }

    /**
     * Checks edition and effective rights obtained using the configured API key.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void readsEditionAndEffectiveRightsWithTheConfiguredApiKey() throws Exception {
        var auth = new AtomicReference<String>();
        server.createContext("/api/account", exchange -> {
            auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            send(exchange, 200, bytes("""
                    {"permissions":["sysDomainQuery","sysDomainGet"],"edition":"community","locale":"de"}
                    """));
        });
        try (var access = new StalwartAccess(origin, Duration.ofSeconds(2), () -> "Bearer API_test")) {
            var account = access.account().join();
            assertEquals(Set.of("sysDomainQuery", "sysDomainGet"), account.permissions());
            assertEquals("community", account.edition());
            assertEquals("de", account.locale());
            assertEquals("Bearer API_test", auth.get());
        }
    }

    /**
     * Checks schema-cache reuse and refresh after the server advertises a different revision.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Tag("NETWORK-04")
    @Test
    void cachesOnlyTheAdvertisedSchemaAndFollowsANewRevision() throws Exception {
        var blobs = new java.util.HashMap<String, byte[]>();
        for (String revision : Set.of("one", "two")) {
            var out = new ByteArrayOutputStream();
            try (var gzip = new GZIPOutputStream(out)) {
                gzip.write(bytes("{\"objects\":{},\"test\":\"" + revision + "\"}"));
            }
            byte[] gz = out.toByteArray();
            String hash = Base64.getUrlEncoder().withoutPadding().encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(gz));
            blobs.put(hash, gz);
        }
        var revisions = blobs.keySet().iterator();
        var current = new AtomicReference<>(revisions.next());
        var reads = new AtomicInteger();
        server.createContext("/api/schema", exchange -> {
            String path = exchange.getRequestURI().getPath();
            if (path.equals("/api/schema")) {
                exchange.getResponseHeaders().add("Location", "/api/schema/" + current.get());
                send(exchange, 302, new byte[0]);
            } else {
                reads.incrementAndGet();
                exchange.getResponseHeaders().add("Content-Encoding", "gzip");
                send(exchange, 200, blobs.get(current.get()));
            }
        });
        try (var access = new StalwartAccess(origin, Duration.ofSeconds(5), () -> "Bearer API_test")) {
            var first = access.schema().join();
            assertEquals(current.get(), first.hash());
            assertTrue(first.json().contains("objects"));
            assertFalse(first.qualifiedForWrites());
            assertEquals(first, access.schema().join());
            assertEquals(1, reads.get());
            current.set(revisions.next());
            assertEquals(current.get(), access.schema().join().hash());
            assertEquals(2, reads.get());
        }
    }

    /**
     * Exercises the PKCE exchange and sanitized classification of a refresh-token rejection.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void exchangesCodeWithPkceAndClassifiesRefreshRejectionWithoutLeakingSecrets() throws Exception {
        var count = new AtomicInteger();
        var form = new AtomicReference<String>();
        server.createContext("/auth/token", exchange -> {
            form.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            if (count.incrementAndGet() == 1) {
                send(exchange, 200, bytes("""
                        {"access_token":"secret-access","refresh_token":"secret-refresh","expires_in":3600,
                        "token_type":"bearer","scope":"urn:stalwart:oauth:scope:full","username":"admin"}
                        """));
            } else {
                send(exchange, 400, bytes("{\"error\":\"invalid_grant\",\"error_description\":\"secret-refresh\"}"));
            }
        });
        try (var access = new StalwartAccess(origin, Duration.ofSeconds(5), () -> null)) {
            var tokens = access.exchangeCode("desktop", URI.create("http://127.0.0.1:52000/callback"),
                    "code+value", "test-verifier").join();
            assertTrue(form.get().contains("code=code%2Bvalue"));
            assertTrue(form.get().contains("code_verifier=test-verifier"));
            assertEquals("secret-access", tokens.accessToken());
            assertFalse(tokens.toString().contains("secret"));
            var failure = assertThrows(java.util.concurrent.CompletionException.class,
                    () -> access.refresh("desktop", tokens.refreshToken()).join());
            var rejected = assertInstanceOf(StalwartHttpException.class, failure.getCause());
            assertTrue(rejected.requiresSignIn());
            assertFalse(rejected.toString().contains("secret-refresh"));
        }
    }

    /**
     * Checks administration eligibility across independent capability, scope, permission and schema gates.
     */
    @Test
    void separatesCapabilityScopeRightsAndSchemaForAdministration() {
        String permission = "sysDomainGet";
        var account = new JmapSession.Account("admin", true, false, Map.of("urn:stalwart:jmap", Map.of()));
        var introspection = new StalwartAccountInfo(Set.of(permission), "community", "de");
        var full = Optional.of(Set.of(StalwartAccess.FULL_SCOPE));
        assertEquals(StalwartAccessDecision.MISSING_CAPABILITY, StalwartAccessDecision.forRead(
                new JmapSession.Account("user", true, false, Map.of()), full, introspection, permission));
        assertEquals(StalwartAccessDecision.INSUFFICIENT_SCOPE, StalwartAccessDecision.forRead(
                account, Optional.of(Set.of("urn:ietf:params:oauth:scope:mail")), introspection, permission));
        assertEquals(StalwartAccessDecision.INSUFFICIENT_SCOPE, StalwartAccessDecision.forRead(
                new JmapSession.Account("mail", true, false, Map.of()),
                Optional.of(Set.of("urn:ietf:params:oauth:scope:mail")), introspection, permission));
        assertEquals(StalwartAccessDecision.MISSING_PERMISSION, StalwartAccessDecision.forRead(
                account, full, introspection, "sysDomainDelete"));
        assertEquals(StalwartAccessDecision.AVAILABLE, StalwartAccessDecision.forRead(
                account, Optional.empty(), introspection, permission));
        assertEquals(StalwartAccessDecision.READ_ONLY_ACCOUNT, StalwartAccessDecision.forWrite(
                new JmapSession.Account("shared", false, true, account.capabilities()), full, introspection,
                permission, new StalwartSchema("kwT7MmoeiBb3I_igtxtQv6B4rBeqrYXNI0Eb40_edhM", "{}")));
        assertEquals(StalwartAccessDecision.UNKNOWN_SCHEMA, StalwartAccessDecision.forWrite(
                account, full, introspection, permission, new StalwartSchema("future", "{}")));
    }

    /**
     * Checks that oversized metadata responses are bounded before JSON parsing.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void limitsWireSizeBeforeParsingAnOversizedAccountResponse() throws Exception {
        server.createContext("/api/account", exchange -> send(exchange, 200, new byte[1024 * 1024 + 1]));
        try (var access = new StalwartAccess(origin, Duration.ofSeconds(5), () -> null)) {
            var failure = assertThrows(java.util.concurrent.CompletionException.class, () -> access.account().join());
            assertInstanceOf(IOException.class, failure.getCause());
            assertFalse(failure.getCause().getMessage().contains("Malformed Stalwart"));
        }
    }

    /**
     * Encodes a fixture payload for HTTP delivery.
     * @param text serialized response text
     * @return UTF-8 response bytes
     */
    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Writes the supplied fixture bytes and closes the HTTP exchange.
     * @param exchange loopback HTTP exchange
     * @param status fixture HTTP response code
     * @param body HTTP payload
     * @throws IOException if the fixture cannot complete its I/O
     */
    private static void send(HttpExchange exchange, int status, byte[] body) throws IOException {
        try (exchange) {
            exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
            if (body.length > 0) exchange.getResponseBody().write(body);
        }
    }
}
