package de.neitzel.net.jmap.core;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import de.neitzel.net.jmap.JmapClient;
import de.neitzel.net.jmap.JmapSession;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Exercises per-object write outcomes, creation references and ambiguous acknowledgements. */
class JmapSetTest {
    /** Creates an isolated test instance for JUnit. */
    JmapSetTest() {}

    /** Capability URI advertised by this fixture. */
    private static final String CAP = "urn:example:things";
    /** Loopback HTTP listener owned by this fixture. */
    private HttpServer server;
    /** JMAP transport used for this account binding. */
    private JmapClient client;
    /** Advertised endpoints, accounts and capabilities for the active binding. */
    private JmapSession session;
    /** Wire response configured for the next request. */
    private final AtomicReference<String> response = new AtomicReference<>("");
    /** Most recent raw request body captured by the fixture. */
    private final AtomicReference<String> request = new AtomicReference<>();
    /** Number of Set requests delivered to the loopback server. */
    private final AtomicInteger received = new AtomicInteger();

    /**
     * Starts a fresh loopback server for each test and binds the client to its endpoints.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @BeforeEach void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api", exchange -> {
            try (exchange) {
                received.incrementAndGet();
                request.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                String text = response.get();
                if (text == null) return;
                byte[] body = ("{\"sessionState\":\"S\",\"methodResponses\":[" + text + "]}").getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        URI origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        client = new JmapClient(origin, Duration.ofSeconds(5), Map.of());
        session = new JmapSession("user", "s", origin.resolve("/api"), "", "", "",
                Map.of(JmapSession.CORE, Map.of("maxObjectsInSet", 6)),
                Map.of("a", new JmapSession.Account("main", true, false, Map.of(CAP, Map.of()))), Map.of());
    }

    /** Closes the fixture client and stops its loopback listener. */
    @AfterEach void stop() { client.close(); server.stop(0); }

    /** Checks all six Set outcome maps, a null patch member and the state precondition. */
    @Test void keepsAllSixPerObjectResultsAndEncodesNullPatchAndPrecondition() {
        var patch = Collections.singletonMap(JmapSet.path("aliases", "a~/b"), null);
        var edit = new JmapSet(Map.of("n", Map.of("name","hit"), "m",Map.of()), Map.of("u",patch,"v",Map.of("name","x")),
                List.of("d","f"), "prior");
        response.set("""
                ["Thing/set",{"accountId":"a","oldState":"prior","newState":"next",
                  "created":{"n":{"id":"new","name":"hit"}},"updated":{"u":null},"destroyed":["d"],
                  "notCreated":{"m":{"type":"invalidProperties"}},"notUpdated":{"v":{"type":"notFound"}},
                  "notDestroyed":{"f":{"type":"objectIsLinked","relatedIds":["child"]}}},"set"]
                """);
        var result = edit.apply(client, session, "a", CAP, "Thing").join();
        var args = JsonParser.parseString(request.get()).getAsJsonObject().getAsJsonArray("methodCalls")
                .get(0).getAsJsonArray().get(1).getAsJsonObject();
        assertTrue(args.getAsJsonObject("update").getAsJsonObject("u").get("aliases/a~0~1b").isJsonNull());
        assertEquals("prior", args.get("ifInState").getAsString());
        assertEquals("new", result.created().get("n").get("id"));
        assertTrue(result.updated().containsKey("u"));
        assertNull(result.updated().get("u"));
        assertEquals(List.of("d"), result.destroyed());
        assertEquals("invalidProperties", result.notCreated().get("m").get("type"));
        assertEquals("notFound", result.notUpdated().get("v").get("type"));
        assertEquals(List.of("child"), result.notDestroyed().get("f").get("relatedIds"));
        assertEquals("next", result.newState());
    }

    /** Checks that incomplete replies remain indeterminate and oversized writes are refused locally. */
    @Test void incompleteRepliesRemainIndeterminateAndOversizeWritesStayLocal() {
        response.set("[\"Thing/set\",{\"accountId\":\"a\",\"destroyed\":[\"d\"]},\"set\"]");
        var edit = new JmapSet(Map.of(), Map.of(), List.of("d","other"), null);
        var missing = assertThrows(CompletionException.class, () -> edit.apply(client, session, "a", CAP, "Thing").join());
        assertInstanceOf(JmapSetOutcomeUnknownException.class, missing.getCause());
        var oversized = new JmapSet(Map.of(), Map.of(), List.of("1","2","3","4","5","6","7"), null);
        assertThrows(IllegalArgumentException.class, () -> oversized.apply(client, session, "a", CAP, "Thing"));
        assertEquals(1, received.get());
    }

    /** Checks resolution of a creation reference against another result of the same Set. */
    @Test void resolvesCreationReferencesInTheSameSetCall() {
        var edit = new JmapSet(Map.of("first",Map.of(),"second", Map.of()), Map.of("#first",Map.of("name","fresh")),
                List.of("#second"), null);
        response.set("""
                ["Thing/set",{"accountId":"a","newState":"next","created":{"first":{"id":"server1"},
                "second":{"id":"server2"}},"updated":{"server1":null},"destroyed":["server2"]},"set"]
                """);
        var result = edit.apply(client, session, "a", CAP, "Thing").join();
        assertTrue(result.updated().containsKey("server1"));
        assertEquals(List.of("server2"), result.destroyed());
    }

    /** Checks the readback requirement after partial failure or a missing new state. */
    @Test void partialFailureAndMissingNewStateRequireReadback() {
        var edit = new JmapSet(Map.of(), Map.of(), List.of("d"), null);
        for (String reply : List.of(
                "[\"error\",{\"type\":\"serverPartialFail\"},\"set\"]",
                "[\"Thing/set\",{\"accountId\":\"a\",\"destroyed\":[\"d\"]},\"set\"]")) {
            response.set(reply);
            var failure = assertThrows(CompletionException.class, () -> edit.apply(client, session, "a", CAP, "Thing").join());
            var unknown = assertInstanceOf(JmapSetOutcomeUnknownException.class, failure.getCause());
            assertEquals(reply.contains("serverPartialFail"), unknown.requiresFullResync());
        }
        assertEquals(2, received.get());
    }

    /** Distinguishes a confirmed conflict from an uncertain acknowledgement and checks for replay. */
    @Tag("NETWORK-03")
    @Test void distinguishesConflictFromIndeterminateWriteAndNeverReplays() {
        var edit = new JmapSet(Map.of(), Map.of(), List.of("d"), "prior");
        response.set("[\"error\",{\"type\":\"stateMismatch\"},\"set\"]");
        var denied = assertThrows(CompletionException.class, () -> edit.apply(client, session, "a", CAP, "Thing").join());
        assertTrue(assertInstanceOf(JmapSetMethodException.class, denied.getCause()).isStateMismatch());
        response.set(null);
        int before = received.get();
        var lost = assertThrows(CompletionException.class, () -> edit.apply(client, session, "a", CAP, "Thing").join());
        assertInstanceOf(JmapSetOutcomeUnknownException.class, lost.getCause());
        assertEquals(1, received.get() - before);
    }
}
