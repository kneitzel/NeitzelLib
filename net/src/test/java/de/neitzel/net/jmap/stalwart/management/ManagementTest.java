package de.neitzel.net.jmap.stalwart.management;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import de.neitzel.net.jmap.JmapClient;
import de.neitzel.net.jmap.JmapSession;
import de.neitzel.net.jmap.core.JmapQuery;
import de.neitzel.net.jmap.core.JmapReadResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.*;

/** Checks Stalwart settings, task and queue projections over JMAP. */
class ManagementTest {
    /** Creates an isolated test instance for JUnit. */
    ManagementTest() {}

    /** Loopback HTTP listener owned by this fixture. */
    private HttpServer server;
    /** JMAP transport used for this account binding. */
    private JmapClient client;
    /** Administrative reader under test. */
    private StalwartManagement management;
    /** Ordered wire requests recorded by the test server. */
    private final List<JsonObject> requests = new CopyOnWriteArrayList<>();
    /** Configurable method reply supplied by the test. */
    private BiFunction<String, JsonObject, String> reply;

    /**
     * Starts a fresh loopback server for each test and binds the client to its endpoints.
     * @throws IOException if the fixture cannot complete its I/O
     */
    @BeforeEach void open() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api", exchange -> {
            try (exchange) {
                var request = JsonParser.parseString(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
                requests.add(request);
                var call = request.getAsJsonArray("methodCalls").get(0).getAsJsonArray();
                var json = "{\"methodResponses\":[[" + reply.apply(call.get(0).getAsString(), call.get(1).getAsJsonObject())
                        + "," + call.get(2) + "]],\"sessionState\":\"s\"}";
                var bytes = json.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        var origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        client = new JmapClient(origin, Duration.ofSeconds(5), Map.of());
        String cap = "urn:stalwart:jmap";
        var session = new JmapSession("reader", "s", origin.resolve("/api"), "", "", "",
                Map.of(JmapSession.CORE, Map.of(), cap, Map.of()),
                Map.of("A", new JmapSession.Account("reader", true, true, Map.of(cap, Map.of()))), Map.of());
        management = new StalwartManagement(client, session, "A");
    }

    /** Closes the fixture client and stops its loopback listener. */
    @AfterEach void close() {
        server.stop(0);
        client.close();
    }

    /**
     * Encodes the method name and arguments for a management fixture reply.
     * @param method expected JMAP method
     * @param args arguments of the simulated response
     * @return wire response fragment
     */
    private static String response(String method, Object args) {
        var gson = new Gson();
        return gson.toJson(method) + "," + gson.toJson(args);
    }

    /** Reads the settings singleton with a minimal projection from a registry that omits state. */
    @Test void readsQualifiedSingletonWithMinimalProjectionAndNoState() {
        reply = (method, args) -> response(method, Map.of("accountId", "A", "list",
                List.of(Map.of("id", "singleton", "defaultDomainId", "domain-a"))));
        var result = management.settings().result().toCompletableFuture().join();
        assertEquals("domain-a", result.values().getFirst().defaultDomainId());
        assertNull(result.state());
        var request = requests.getFirst();
        assertTrue(request.getAsJsonArray("using").toString().contains("urn:stalwart:jmap"));
        var call = request.getAsJsonArray("methodCalls").get(0).getAsJsonArray();
        assertEquals("x:SystemSettings/get", call.get(0).getAsString());
        assertEquals("[\"singleton\"]", call.get(1).getAsJsonObject().get("ids").toString());
        assertTrue(call.get(1).getAsJsonObject().get("properties").toString().contains("defaultDomainId"));
        assertFalse(call.get(1).getAsJsonObject().get("properties").toString().contains("includeSecrets"));
    }

    /** Checks domain-specific task references and distinct registry status variants. */
    @Test void associatesEachDomainTaskUsingItsOwnRegistryFieldAndPreservesStatusVariants() {
        for (var kind : List.of("AcmeRenewal", "DkimManagement", "DnsManagement", "DestroyAccount")) {
            reply = (method, args) -> response(method, Map.of("accountId", "A", "position", 0, "total", 1, "ids", List.of("task")));
            var ids = management.queryTasks(new JmapQuery(2).filter(Map.of("@type", kind))).result().toCompletableFuture().join();
            assertEquals(List.of("task"), ids.values());
            boolean destroyed = kind.equals("DestroyAccount");
            reply = (method, args) -> response(method, Map.of("accountId", "A", "list", List.of(Map.of(
                    "id", "task", "@type", kind, destroyed ? "accountDomainId" : "domainId", "domain-a",
                    "status", Map.of("@type", destroyed ? "Failed" : "Retry", destroyed ? "failedAttemptNumber" : "attemptNumber", 4,
                            "failureReason", "fixture failure", destroyed ? "failedAt" : "due", "2026-03-01T00:00:00Z")))));
            var task = management.tasks(ids.values()).result().toCompletableFuture().join().values().getFirst();
            assertEquals(kind, task.type());
            assertEquals("domain-a", task.domainId());
            assertEquals("fixture failure", task.status().failureReason());
            assertEquals(4L, destroyed ? task.status().failedAttemptNumber() : task.status().attemptNumber());
            assertEquals(Instant.parse("2026-03-01T00:00:00Z"), destroyed ? task.status().failedAt() : task.status().due());
        }
    }

    /** Checks per-recipient queue evidence when optional management methods are denied. */
    @Test void readsQueueWhenOptionalMethodsAreDeniedAndKeepsDistinctRecipientEvidence() {
        reply = (method, args) -> switch (method) {
            case "x:QueuedMessage/query" -> response(method, Map.of("accountId", "A", "position", 0,
                    "total", 1, "ids", List.of("mail")));
            case "x:QueuedMessage/get" -> response(method, Map.of("accountId", "A", "list", List.of(Map.of(
                    "id", "mail", "returnPath", "", "recipients", Map.of(
                            "first@example.test", Map.of("retryDue", "2026-11-29T14:00:00Z", "retryCount", 2,
                                    "status", Map.of("@type", "TemporaryFailure", "errorType", "dns", "errorMessage", "dns error")),
                            "second@example.test", Map.of("status", Map.of("@type", "Completed", "responseCode", 250,
                                    "responseMessage", "ok")))))));
            default -> response("error", Map.of("type", "forbidden", "description", "private details"));
        };
        assertEquals("forbidden", management.settings().result().toCompletableFuture().join().errorType());
        assertEquals(JmapReadResult.Status.METHOD_ERROR, management.queryTasks(new JmapQuery(2))
                .result().toCompletableFuture().join().status());
        var ids = management.queryQueue(new JmapQuery(2)).result().toCompletableFuture().join().values();
        var mail = management.queue(ids).result().toCompletableFuture().join().values().getFirst();
        var first = mail.recipients().get("first@example.test");
        assertEquals("TemporaryFailure", first.status().type());
        assertEquals("dns error", first.status().errorMessage());
        assertEquals(Instant.parse("2026-11-29T14:00:00Z"), first.retryDue());
        var second = mail.recipients().get("second@example.test");
        assertEquals("Completed", second.status().type());
        assertEquals(250L, second.status().responseCode());
        assertNull(second.retryDue());
    }
}
