package de.neitzel.net.jmap.core;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import com.sun.net.httpserver.HttpServer;

import de.neitzel.net.jmap.*;

import org.junit.jupiter.api.*;

import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Exercises checkpoint persistence, reconciliation and event invalidation. */
class JmapDeltaTest {
    /** Creates an isolated test instance for JUnit. */
    JmapDeltaTest() {}

    /** Loopback HTTP listener owned by this fixture. */
    HttpServer server;
    /** JMAP transport used for this account binding. */
    JmapClient client;
    /** Advertised endpoints, accounts and capabilities for the active binding. */
    JmapSession session;
    /** Method names observed by the loopback server in arrival order. */
    final List<String> methods = new CopyOnWriteArrayList<>();
    /** Current fixture callback for synchronization method arguments. */
    final AtomicReference<java.util.function.BiFunction<String, JsonObject, String>> answers =
            new AtomicReference<>();

    /**
     * Starts a fresh loopback server for each test and binds the client to its endpoints.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
        var origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        client = new JmapClient(origin, Duration.ofSeconds(4), Map.of());
        var account = new JmapSession.Account("test", true, false, Map.of("cap", Map.of()));
        session =
                new JmapSession(
                        "test",
                        "s",
                        origin.resolve("/api"),
                        "",
                        "",
                        origin + "/events?types={types}&closeafter={closeafter}&ping={ping}",
                        Map.of(JmapSession.CORE, Map.of()),
                        Map.of("a", account, "b", account),
                        Map.of());
        server.createContext(
                "/api",
                ex -> {
                    try (ex) {
                        var call =
                                JsonParser.parseString(
                                                new String(
                                                        ex.getRequestBody().readAllBytes(),
                                                        StandardCharsets.UTF_8))
                                        .getAsJsonObject()
                                        .getAsJsonArray("methodCalls")
                                        .get(0)
                                        .getAsJsonArray();
                        var method = call.get(0).getAsString();
                        methods.add(method);
                        String answer = answers.get().apply(method, call.get(1).getAsJsonObject());
                        if (answer.startsWith("!")) {
                            ex.close();
                            return;
                        }
                        if (answer.startsWith("error")) {
                            method = "error";
                            answer = answer.substring(5);
                        }
                        var text =
                                ("{'sessionState':'S','methodResponses':[['"
                                                + method
                                                + "',"
                                                + answer
                                                + ","
                                                + call.get(2)
                                                + "]]}")
                                        .replace((char) 39, (char) 34);
                        var bytes = text.getBytes(StandardCharsets.UTF_8);
                        ex.sendResponseHeaders(200, bytes.length);
                        ex.getResponseBody().write(bytes);
                    }
                });
    }

    /** Closes the fixture client and stops its loopback listener. */
    @AfterEach
    void stop() {
        client.close();
        server.stop(0);
    }

    /**
     * Binds synchronization to one fixture account.
     * @param account selected account binding
     * @return delta reader under test
     */
    JmapDeltaSync sync(String account) {
        return new JmapDeltaSync(client, session, account, "cap", "Thing");
    }

    /**
     * Answers a full reload with a consistent query or Get page.
     * @param method expected JMAP method
     * @param args wire method arguments
     * @return fixture response arguments
     */
    String full(String method, JsonObject args) {
        String account = args.get("accountId").getAsString();
        if (method.endsWith("/query"))
            return "{'accountId':'"
                    + account
                    + "','queryState':'q1','position':0,'ids':['x'],'total':1}";
        return "{'accountId':'" + account + "','state':'s1','list':[{'id':'x'}],'notFound':[]}";
    }

    /** Checks that synchronization resumes from the last acknowledged page after an interruption. */
    @Tag("NETWORK-02")
    @Test
    void checkpointsEachCompletedChangePageAndResumesAfterAnInterruptedSecondPage() {
        answers.set(this::full);
        var sync = sync("a");
        var baseline = sync.objects(null, ignored -> {}).join();
        var accepted = new AtomicReference<>(baseline);
        answers.set(
                (method, args) -> {
                    if (args.get("sinceState").getAsString().equals("s1"))
                        return "{'accountId':'a','oldState':'s1','newState':'s2','hasMoreChanges':true,'created':['y'],'updated':[],'destroyed':[]}";
                    return "!";
                });
        assertThrows(CompletionException.class, () -> sync.objects(baseline, accepted::set).join());
        assertEquals("s2", accepted.get().state());
        assertEquals(List.of("x", "y"), accepted.get().ids());
        answers.set(
                (m, a) ->
                        "{'accountId':'a','oldState':'s2','newState':'s3','hasMoreChanges':false,'created':[],'updated':['y'],'destroyed':['x']}");
        var end = sync.objects(accepted.get(), ignored -> {}).join();
        assertEquals(List.of("y"), end.ids());
        assertEquals(List.of("y"), end.updated());
    }

    /** Checks full refresh on account or query changes and on an unusable changes cursor. */
    @Test
    void accountAndQueryBoundaryAndUncalculableChangesTriggerFullRefresh() {
        answers.set(this::full);
        var sync = sync("a");
        var query = new JmapQuery(20).calculateTotal(true);
        var first = sync.query(query, null, ignored -> {}).join();
        answers.set(
                (method, args) ->
                        method.endsWith("/queryChanges")
                                ? "error{'type':'cannotCalculateChanges'}"
                                : full(method, args));
        methods.clear();
        assertTrue(sync.query(query, first, ignored -> {}).join().fullRefresh());
        assertEquals(List.of("Thing/queryChanges", "Thing/query"), methods);
        methods.clear();
        var different = sync("b").query(query, first, ignored -> {}).join();
        assertEquals(List.of("Thing/query"), methods);
        assertEquals("b", different.accountId());
        methods.clear();
        sync.query(query.filter(Map.of("text", "different")), first, ignored -> {}).join();
        assertEquals(List.of("Thing/query"), methods);
        methods.clear();
        answers.set(
                (m, a) ->
                        "{'accountId':'a','oldQueryState':'q1','newQueryState':'q2','removed':['x'],'added':[{'id':'z','index':0}]}");
        assertEquals(List.of("z"), sync.query(query, first, ignored -> {}).join().ids());
    }

    /** Checks reconciliation of IDs present in more than one permitted changes list. */
    @Test
    void coalescesUpdatesAndRemovalsAcrossPermittedOverlappingChangeLists() {
        answers.set(this::full);
        var sync = sync("a");
        var first = sync.objects(null, ignored -> {}).join();
        answers.set(
                (m, a) ->
                        "{'accountId':'a','oldState':'s1','newState':'s2','hasMoreChanges':false,"
                            + "'created':['both','gone'],'updated':['both','x'],'destroyed':['gone','x']}");
        var changed = sync.objects(first, ignored -> {}).join();
        assertEquals(List.of("both"), changed.updated());
        assertEquals(List.of("both"), changed.ids());
    }

    /** Checks that an invalid ordering update leaves the stored checkpoint intact. */
    @Test
    void rejectsMalformedOrderedAdditionsBeforeCheckpointing() {
        answers.set(this::full);
        var sync = sync("a");
        var query = new JmapQuery(10);
        var first = sync.query(query, null, ignored -> {}).join();
        answers.set(
                (m, a) ->
                        "{'accountId':'a','oldQueryState':'q1','newQueryState':'q2','removed':[],"
                                + "'added':[{'id':'b','index':0},{'id':'c','index':0}]}");
        var saved = new AtomicBoolean();
        assertThrows(
                CompletionException.class,
                () -> sync.query(query, first, value -> saved.set(true)).join());
        assertFalse(saved.get());
    }

    /** Checks full-collection recovery through Get when the server rejects Query. */
    @Test
    void unfilteredCollectionCanRecoverThroughGetIfQueryIsUnsupported() {
        var sync = sync("a");
        answers.set((m, a) -> m.endsWith("/query") ? "error{'type':'unknownMethod'}" : full(m, a));
        var full = sync.objects(null, ignored -> {}).join();
        assertEquals("s1", full.state());
        assertEquals(List.of("x"), full.ids());
        assertTrue(full.fullRefresh());
        assertThrows(
                CompletionException.class,
                () -> sync.query(new JmapQuery(10), null, ignored -> {}).join());
    }

    /** Exercises full registry reload on a server without a changes method. */
    @Test
    void reloadsRegistryIdsWithoutAssumingAChangesMethod() {
        answers.set(this::full);
        var registry = new JmapDeltaSync(client, session, "a", "cap", "x:Domain");
        var first = registry.objects(null, ignored -> {}).join();
        methods.clear();
        assertTrue(registry.objects(first, ignored -> {}).join().fullRefresh());
        assertEquals(List.of("x:Domain/get", "x:Domain/query", "x:Domain/get"), methods);
    }

    /**
     * Checks account-scoped invalidation and reconciliation after a disconnected state feed.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void stateEventsInvalidateOnlyTheWatchedAccountAndReconnectReconcilesMissedChanges()
            throws Exception {
        var connections = new AtomicInteger();
        var observed = new CountDownLatch(1);
        var hold = new CountDownLatch(1);
        server.createContext(
                "/events",
                ex -> {
                    try (ex) {
                        ex.getResponseHeaders().add("Content-Type", "text/event-stream");
                        ex.sendResponseHeaders(200, 0);
                        if (connections.incrementAndGet() == 1) {
                            String event =
                                    "event: state\n"
                                        + "data:"
                                        + " {\"@type\":\"StateChange\",\"changed\":{\"b\":{\"Thing\":\"wrong\"},\"a\":{\"Thing\":\"s2\"}}}\n\n";
                            ex.getResponseBody().write(event.getBytes(StandardCharsets.UTF_8));
                            ex.getResponseBody().flush();
                        } else {
                            ex.getResponseBody()
                                    .write(": ready\n\n".getBytes(StandardCharsets.UTF_8));
                            ex.getResponseBody().flush();
                            try {
                                hold.await(3, TimeUnit.SECONDS);
                            } catch (InterruptedException ignored) {
                                Thread.currentThread().interrupt();
                            }
                        }
                    }
                });
        answers.set(
                (m, a) -> {
                    if (!m.endsWith("/changes")) return full(m, a);
                    var old = a.get("sinceState").getAsString();
                    var next = connections.get() == 1 ? "s2" : "s3";
                    return "{'accountId':'a','oldState':'"
                            + old
                            + "','newState':'"
                            + next
                            + "','hasMoreChanges':false,'created':[],'updated':[],'destroyed':[]}";
                });
        var stream =
                sync("a")
                        .watch(
                                null,
                                Duration.ofMillis(20),
                                snapshot -> {
                                    if ("s3".equals(snapshot.state())) observed.countDown();
                                });
        try {
            assertTrue(observed.await(3, TimeUnit.SECONDS));
            assertTrue(stream.cancel(true));
        } finally {
            hold.countDown();
        }
    }
}
