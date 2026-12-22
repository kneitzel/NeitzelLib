package de.neitzel.net.jmap.quota;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import com.sun.net.httpserver.HttpServer;

import de.neitzel.net.jmap.*;
import de.neitzel.net.jmap.core.JmapQuery;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

/** Checks standard Quota reads and queries for an account. */
class QuotaAccountTest {
    /** Creates an isolated test instance for JUnit. */
    QuotaAccountTest() {}

    /**
     * Exercises read-all and type-filtered quota queries using only standard capabilities.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Tag("NETWORK-11")
    @Test
    void readsAllAndQueriesMultipleVisibleQuotaTypesWithoutAnyVendorCapability() throws Exception {
        String mail = "urn:ietf:params:jmap:mail", quota = "urn:ietf:params:jmap:quota";
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var calls = new CopyOnWriteArrayList<JsonObject>();
        server.createContext(
                "/api",
                ex -> {
                    try (ex) {
                        var body =
                                JsonParser.parseString(
                                                new String(
                                                        ex.getRequestBody().readAllBytes(),
                                                        StandardCharsets.UTF_8))
                                        .getAsJsonObject();
                        calls.add(body);
                        var call = body.getAsJsonArray("methodCalls").get(0).getAsJsonArray();
                        var name = call.get(0).getAsString();
                        String result =
                                switch (name) {
                                    case "Quota/get" ->
                                            "{'accountId':'a','state':'q','list':[{'id':'q1','scope':'domain','types':['Email'],'resourceType':'octets','name':'storage','used':1125899906842624,'hardLimit':9007199254740991,'softLimit':0},{'id':'q2','scope':'account','types':['Mailbox'],'resourceType':'count','name':'boxes','used':3,'hardLimit':16,'warnLimit':8}],'notFound':[]}";
                                    case "Quota/queryChanges" -> "{'accountId':'a','oldQueryState':'s','newQueryState':'s2','removed':['q1'],'added':[{'id':'q2','index':0}]}";
                                    case "Core/echo" -> "{}";
                                    default ->
                                            "{'accountId':'a','position':0,'ids':['q1'],'total':1,'queryState':'s'}";
                                };
                        var bytes =
                                ("{'sessionState':'S','methodResponses':[['"
                                                + name
                                                + "',"
                                                + result
                                                + ","
                                                + call.get(2)
                                                + "]]}")
                                        .replace((char) 39, (char) 34)
                                        .getBytes(StandardCharsets.UTF_8);
                        ex.sendResponseHeaders(200, bytes.length);
                        ex.getResponseBody().write(bytes);
                    }
                });
        server.start();
        var origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        try (var client = new JmapClient(origin, Duration.ofSeconds(4), Map.of())) {
            var session =
                    new JmapSession(
                            "test",
                            "S",
                            origin.resolve("/api"),
                            "",
                            "",
                            "",
                            Map.of(JmapSession.CORE, Map.of(), mail, Map.of(), quota, Map.of()),
                            Map.of(
                                    "a",
                                            new JmapSession.Account(
                                                    "A",
                                                    true,
                                                    false,
                                                    Map.of(quota, Map.of(), mail, Map.of())),
                                    "b",
                                            new JmapSession.Account(
                                                    "B", true, false, Map.of(mail, Map.of()))),
                            Map.of());
            var incomplete = new JmapSession(session.username(), session.state(), session.apiUrl(),
                    "", "", "", Map.of(JmapSession.CORE, Map.of()), session.accounts(), Map.of());
            assertThrows(IllegalArgumentException.class,() -> new QuotaAccount(client,incomplete,"a",List.of(mail)));
            assertTrue(calls.isEmpty());
            var account = new QuotaAccount(client, session, "a", List.of(mail));
            var result = account.get(null).join();
            assertEquals("q", result.state());
            var storage = result.quotas().get("q1");
            assertEquals("domain", storage.scope());
            assertEquals(List.of("Email"), storage.types());
            assertEquals("octets", storage.resourceType());
            assertEquals(1125899906842624L, storage.used());
            assertEquals(9007199254740991L, storage.hardLimit());
            assertEquals(0L, storage.softLimit());
            assertNull(storage.warnLimit());
            assertEquals(8L, result.quotas().get("q2").warnLimit());
            assertNull(result.quotas().get("q2").softLimit());
            assertEquals(
                    List.of("q1"),
                    account.query(
                                    new JmapQuery(20)
                                            .filter(Map.of("type", "Email"))
                                            .sortBy("name", true, null))
                            .result()
                            .toCompletableFuture()
                            .join()
                            .ids());
            for (var envelope : calls)
                assertTrue(envelope.getAsJsonArray("using").contains(new JsonPrimitive(mail)));
            var ordered = new JmapQuery(20);
            var baseline = account.synchronization().query(ordered, null, ignored -> {}).join();
            var delta = account.synchronization().query(ordered, baseline, ignored -> {}).join();
            assertEquals(List.of("q2"), delta.ids());
            assertFalse(delta.fullRefresh());
            var legacyAccount = new QuotaAccount(client, session, "a", List.of());
            var stored = legacyAccount.synchronization().query(ordered,null,ignored -> {}).join();
            var gson = new Gson();
            var historical = gson.toJsonTree(stored).getAsJsonObject();
            historical.remove("recognizedCapabilities");
            var restored = gson.fromJson(historical, de.neitzel.net.jmap.core.JmapDeltaCheckpoint.class);
            assertFalse(legacyAccount.synchronization().query(ordered, restored, ignored -> {}).join().fullRefresh());
            var scopeChanged = new QuotaAccount(client, session, "a", List.of()).synchronization()
                    .query(ordered, delta, ignored -> {}).join();
            assertTrue(scopeChanged.fullRefresh());
            assertEquals(List.of("q1"), scopeChanged.ids());
            assertThrows(
                    IllegalArgumentException.class,
                    () -> new QuotaAccount(client, session, "b", List.of(mail)));
            assertEquals(
                    "Core/echo",
                    client.execute(
                                    session,
                                    new JmapRequest(
                                            List.of(),
                                            List.of(new JmapInvocation("Core/echo", Map.of(), "e")),
                                            null))
                            .join()
                            .methodResponses()
                            .getFirst()
                            .name());
        } finally {
            server.stop(0);
        }
    }
}
