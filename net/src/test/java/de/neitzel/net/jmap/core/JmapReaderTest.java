package de.neitzel.net.jmap.core;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import de.neitzel.net.jmap.JmapClient;
import de.neitzel.net.jmap.JmapSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/** Checks paged Core reads against partial and inconsistent server responses. */
class JmapReaderTest {
    /** Creates an isolated test instance for JUnit. */
    JmapReaderTest() {}

    /** Requests observed by the fixture. */
    private final List<JsonObject> received = new CopyOnWriteArrayList<>();
    /** Configurable method reply supplied by the test. */
    private Function<JsonArray, String> reply;
    /** Loopback HTTP listener owned by this fixture. */
    private HttpServer server;
    /** JMAP transport used for this account binding. */
    private JmapClient client;
    /** Core reader bound to this account and type. */
    private JmapReader reader;

    /**
     * Starts a fresh loopback server for each test and binds the client to its endpoints.
     * @throws IOException if the fixture cannot complete its I/O
     */
    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api", exchange -> {
            try (exchange) {
                var envelope = JsonParser.parseString(new String(exchange.getRequestBody().readAllBytes(),
                        StandardCharsets.UTF_8)).getAsJsonObject();
                var call = envelope.getAsJsonArray("methodCalls").get(0).getAsJsonArray();
                received.add(call.get(1).getAsJsonObject());
                byte[] bytes = ("{\"methodResponses\":[[" + reply.apply(call) + "," + call.get(2)
                        + "]],\"sessionState\":\"s\"}").getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        var origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        client = new JmapClient(origin, Duration.ofSeconds(5), Map.of());
        reader = readerFor(Map.of("maxObjectsInGet", 2));
    }

    /**
     * Creates a reader with the requested Core limits.
     * @param limits capability limits to enforce
     * @return reader for the fixture type
     */
    private JmapReader readerFor(Map<String, Object> limits) {
        var origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        String capability = "urn:test:things";
        var session = new JmapSession("u", "s", origin.resolve("/api"), "", "", "",
                Map.of(JmapSession.CORE, limits),
                Map.of("a", new JmapSession.Account("A", true, false, Map.of(capability, Map.of()))), Map.of());
        return new JmapReader(client, session, "a", capability, "Thing");
    }

    /** Closes the fixture client and stops its loopback listener. */
    @AfterEach
    void stop() {
        server.stop(0);
        client.close();
    }

    /**
     * Formats a query response with the given position and IDs.
     * @param position absolute result offset
     * @param ids ordered object identifiers
     * @return serialized query response fragment
     */
    private String page(int position, String... ids) {
        return "\"Thing/query\"," + new Gson().toJson(Map.of("accountId", "a", "queryState", "q",
                "canCalculateChanges", false, "position", position, "ids", ids));
    }

    /** Checks pagination without total and continuation by absolute position after an anchor. */
    @Test
    void followsShortPagesWithoutTotalAndContinuesAtAbsolutePositionAfterAnchor() {
        var pages = List.of(page(8, "a", "b"), page(10, "c"), page(11, "d"), page(12));
        reply = call -> pages.get(received.size() - 1);
        var query = new JmapQuery(10).filter(Map.of("enabled", false)).sortBy("name", false, null).fromAnchor("z", -1);
        var result = reader.query(query).result().toCompletableFuture().join();
        assertEquals(JmapReadResult.Status.COMPLETE, result.status());
        assertEquals(List.of("a", "b", "c", "d"), result.ids());
        assertEquals("q", result.state());
        var first = received.getFirst();
        assertEquals("z", first.get("anchor").getAsString());
        assertEquals(-1, first.get("anchorOffset").getAsInt());
        assertEquals(10, first.get("limit").getAsInt());
        assertFalse(first.getAsJsonObject("filter").get("enabled").getAsBoolean());
        assertFalse(first.getAsJsonArray("sort").get(0).getAsJsonObject().get("isAscending").getAsBoolean());
        assertEquals(List.of(10, 11, 12), received.subList(1, 4).stream()
                .peek(args -> assertFalse(args.has("anchor"))).map(args -> args.get("position").getAsInt()).toList());
    }

    /** Checks that an empty page inconsistent with a reported total yields a partial result. */
    @Tag("NETWORK-07")
    @Test
    void stopsWithPartialResultsWhenAnEmptyPageContradictsTheKnownTotal() {
        reply = call -> {
            int position = call.get(1).getAsJsonObject().get("position").getAsInt();
            String ids = position == 0 ? "[\"a\"]" : "[]";
            return "\"Thing/query\",{\"accountId\":\"a\",\"queryState\":\"v\",\"total\":3,\"position\":"
                    + position + ",\"ids\":" + ids + "}";
        };
        var result = reader.query(new JmapQuery(2).calculateTotal(true)).result().toCompletableFuture().join();
        assertEquals(JmapReadResult.Status.NO_PROGRESS, result.status());
        assertEquals(List.of("a"), result.ids());
    }

    /** Distinguishes repeated pages and unsupported filters from a successfully empty query. */
    @Test
    void repeatedPageAndUnsupportedFilterAreDistinguishableFromEmptyResult() {
        reply = call -> page(0, "a");
        var repeated = reader.query(new JmapQuery(2)).result().toCompletableFuture().join();
        assertEquals(JmapReadResult.Status.NO_PROGRESS, repeated.status());
        assertEquals(List.of("a"), repeated.ids());
        reply = call -> "\"error\",{\"type\":\"unsupportedFilter\"}";
        var rejected = reader.query(new JmapQuery(2).filter(Map.of("experimental", true)))
                .result().toCompletableFuture().join();
        assertEquals(JmapReadResult.Status.METHOD_ERROR, rejected.status());
        assertEquals("unsupportedFilter", rejected.methodError().arguments().get("type"));
    }

    /** Checks Get chunking at the advertised object limit and correlation of missing IDs. */
    @Test
    void projectsGetInServerSizedChunksAndCorrelatesMissingRecordsByRequestedId() {
        reply = call -> {
            var args = call.get(1).getAsJsonObject();
            assertEquals(List.of("name"), args.getAsJsonArray("properties").asList().stream()
                    .map(e -> e.getAsString()).toList());
            var ids = args.getAsJsonArray("ids");
            return "\"Thing/get\"," + switch (ids.get(0).getAsString()) {
                case "b" -> "{\"accountId\":\"a\",\"state\":\"v\",\"list\":[{\"id\":\"b\",\"name\":\"Bee\"}],\"notFound\":[\"x\"]}";
                default -> "{\"accountId\":\"a\",\"state\":\"v\",\"list\":[{\"id\":\"c\"},{\"id\":\"a\"}],\"notFound\":[]}";
            };
        };
        var result = reader.get(List.of("b","x","a","c","x"), List.of("name")).result().toCompletableFuture().join();
        assertEquals(JmapReadResult.Status.COMPLETE, result.status());
        assertEquals(List.of("b","x","a","c"), result.ids());
        assertEquals(List.of("b","a","c"), List.copyOf(result.objects().keySet()));
        assertEquals(List.of("x"), result.notFound());
        assertEquals("Bee", result.objects().get("b").get("name"));
        assertEquals(2, received.size());
    }

    /** Rejects incomplete Get accounting and responses for the wrong account. */
    @Test
    void rejectsGetResponseThatSilentlyLosesAnIdOrUsesAnotherAccount() {
        reply = call -> "\"Thing/get\",{\"accountId\":\"a\",\"list\":[],\"notFound\":[]}";
        var failed = assertThrows(CompletionException.class,
                () -> reader.get(List.of("x"), List.of()).result().toCompletableFuture().join());
        assertInstanceOf(IOException.class, failed.getCause());
        reply = call -> "\"Thing/get\",{\"accountId\":\"other\",\"list\":[],\"notFound\":[\"x\"]}";
        failed = assertThrows(CompletionException.class,
                () -> reader.get(List.of("x"), List.of()).result().toCompletableFuture().join());
        assertInstanceOf(IOException.class, failed.getCause());
    }

    /** Checks composition of type-specific filters and termination on page-state changes. */
    @Test
    void combinesTypeSpecificFiltersAndStopsOnStateChange() {
        var flag = JmapFilter.condition(Map.of("enabled", true));
        var domain = JmapFilter.condition(Map.of("domain", "example.org"));
        var conjunction = JmapFilter.allOf(flag, JmapFilter.noneOf(domain));
        reply = call -> received.size() == 1 ? page(7, "one") : page(8, "two").replace("\"q\"", "\"new\"");
        var result = reader.query(new JmapQuery(1).where(conjunction).fromPosition(7))
                .result().toCompletableFuture().join();
        assertEquals(JmapReadResult.Status.STATE_CHANGED, result.status());
        assertEquals(List.of("one"), result.ids());
        assertEquals("q", result.state());
        var filter = received.getFirst().getAsJsonObject("filter");
        assertEquals("AND", filter.get("operator").getAsString());
        assertEquals("NOT", filter.getAsJsonArray("conditions").get(1).getAsJsonObject().get("operator").getAsString());
    }

    /** Checks that projections drop extra server fields and preserve absent state. */
    @Test
    void getDropsUnrequestedServerPropertiesAndMakesMissingStateVisible() {
        reply = call -> "\"Thing/get\",{\"accountId\":\"a\",\"list\":[{\"id\":\"a\",\"name\":\"one\",\"secret\":\"hidden\"}]}";
        var result = reader.get(List.of("a"), List.of("name")).result().toCompletableFuture().join();
        assertEquals(Map.of("id", "a", "name", "one"), result.objects().get("a"));
        assertNull(result.state());
    }

    /** Rejects a successful-scan classification when the server changes the requested starting position. */
    @Test
    void differentStartingPositionCannotProduceASuccessfulScan() {
        reply = call -> received.size() == 1 ? page(0, "one") : page(1);
        var result = reader.query(new JmapQuery(1).fromPosition(7)).result().toCompletableFuture().join();
        assertEquals(JmapReadResult.Status.NO_PROGRESS, result.status());
        assertTrue(result.ids().isEmpty());
    }

    /** Checks that Get batches shrink to fit the serialized request-size limit. */
    @Test
    void getShrinksChunksToRespectTheSerializedRequestSize() {
        reader = readerFor(Map.of("maxObjectsInGet", 100, "maxSizeRequest", 215));
        var ids = List.of("a".repeat(60), "b".repeat(60), "c".repeat(60));
        reply = call -> "\"Thing/get\",{\"accountId\":\"a\",\"list\":[],\"notFound\":"
                + call.get(1).getAsJsonObject().get("ids") + "}";
        var result = reader.get(ids, List.of("name")).result().toCompletableFuture().join();
        assertEquals(ids, result.notFound());
        assertEquals(3, received.size());
    }

    /**
     * Checks that previously confirmed pages survive cancellation of a later exchange.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void cancellationDuringNextExchangePreservesConfirmedPage() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        reply = call -> {
            if (received.size() == 1) return page(0,"a");
            entered.countDown();
            try { release.await(4, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            return page(1,"b");
        };
        var load = reader.query(new JmapQuery(2));
        try {
            assertTrue(entered.await(3, TimeUnit.SECONDS));
            load.cancel();
            var result = load.result().toCompletableFuture().get(2, TimeUnit.SECONDS);
            assertEquals(JmapReadResult.Status.CANCELLED, result.status());
            assertEquals(List.of("a"), result.ids());
        } finally { release.countDown(); }
    }
}
