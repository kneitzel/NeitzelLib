package de.neitzel.net.stalwart.http;

import static de.neitzel.net.jmap.stalwart.management.RegistryWriter.Kind.*;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import com.sun.net.httpserver.HttpServer;

import de.neitzel.net.jmap.*;
import de.neitzel.net.jmap.stalwart.directory.DirectoryReference;
import de.neitzel.net.jmap.stalwart.management.*;

import org.junit.jupiter.api.*;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.*;

class RegistryWriterTest {
    HttpServer server;
    JmapClient client;
    JmapSession session;
    final Set<String> permissions =
            Set.of(
                    "sysSystemSettingsUpdate",
                    "sysAccountUpdate",
                    "sysDomainCreate",
                    "sysDomainDestroy",
                    "sysMailingListUpdate");
    final AtomicReference<JsonObject> sent = new AtomicReference<>();
    final AtomicReference<String> reply = new AtomicReference<>();
    final AtomicInteger count = new AtomicInteger();
    final String hash = "kwT7MmoeiBb3I_igtxtQv6B4rBeqrYXNI0Eb40_edhM";

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/jmap",
                ex -> {
                    try (ex) {
                        count.incrementAndGet();
                        var call =
                                JsonParser.parseString(
                                                new String(
                                                        ex.getRequestBody().readAllBytes(),
                                                        StandardCharsets.UTF_8))
                                        .getAsJsonObject()
                                        .getAsJsonArray("methodCalls")
                                        .get(0)
                                        .getAsJsonArray();
                        sent.set(call.get(1).getAsJsonObject());
                        if (reply.get() == null) return;
                        var envelope =
                                "{\"sessionState\":\"s\",\"methodResponses\":[["
                                        + call.get(0)
                                        + ","
                                        + reply.get()
                                        + ","
                                        + call.get(2)
                                        + "]]}";
                        var bytes = envelope.getBytes(StandardCharsets.UTF_8);
                        ex.sendResponseHeaders(200, bytes.length);
                        ex.getResponseBody().write(bytes);
                    }
                });
        server.start();
        URI origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        client = new JmapClient(origin, Duration.ofSeconds(4), Map.of());
        session =
                new JmapSession(
                        "admin",
                        "s",
                        origin.resolve("/jmap"),
                        "",
                        "",
                        "",
                        Map.of(JmapSession.CORE, Map.of()),
                        Map.of(
                                "a",
                                new JmapSession.Account(
                                        "a",
                                        true,
                                        false,
                                        Map.of(StalwartAccessDecision.CAPABILITY, Map.of()))),
                        Map.of());
    }

    @AfterEach
    void stop() {
        client.close();
        server.stop(0);
    }

    RegistryWriter writer(String revision) {
        return new RegistryWriter(
                client,
                session,
                "a",
                Optional.empty(),
                new StalwartAccountInfo(permissions, "community", "en"),
                new StalwartSchema(revision, "{}"));
    }

    @Test
    void doesNotConfirmMalformedOrUnexpectedRegistryResults() {
        var w = writer(hash);
        for (String update :
                List.of(
                        "[\"singleton\"]",
                        "{\"singleton\":false}",
                        "{\"singleton\":null,\"extra\":null}")) {
            reply.set("{\"accountId\":\"a\",\"updated\":" + update + "}");
            assertEquals(RegistryWriteResult.Status.UNKNOWN, w.defaultDomain("d").join().status());
        }
        reply.set("{\"accountId\":\"a\",\"destroyed\":{\"d\":null}}");
        assertEquals(RegistryWriteResult.Status.UNKNOWN, w.destroy(DOMAIN, "d").join().status());
        reply.set("{\"accountId\":\"a\",\"created\":[\"new\"]}");
        assertEquals(RegistryWriteResult.Status.UNKNOWN, w.createDomain("test").join().status());
        reply.set("{\"accountId\":\"a\",\"notCreated\":{\"new\":{\"type\":\"forbidden\"}}}");
        var refusal = w.createDomain("test").join();
        assertNull(refusal.id());
        assertEquals(RegistryWriteResult.Status.REJECTED, refusal.status());
    }

    @Test
    void emitsOnlyTargetedPatchesAndAcceptsARegistryReplyWithoutStates() {
        var writer = writer(hash);
        reply.set("{\"accountId\":\"a\",\"updated\":{\"singleton\":null}}");
        assertEquals(
                RegistryWriteResult.Status.APPLIED, writer.defaultDomain("dom").join().status());
        assertEquals(
                "{\"defaultDomainId\":\"dom\"}",
                sent.get().getAsJsonObject("update").get("singleton").toString());
        reply.set("{\"accountId\":\"a\",\"updated\":{\"owner\":null}}");
        writer.removeAlias(ACCOUNT, "owner", "User", "9").join();
        assertEquals(
                "{\"aliases/9\":null}",
                sent.get().getAsJsonObject("update").get("owner").toString());
        writer.membership("owner", "group", true).join();
        assertEquals(
                "{\"memberGroupIds/group\":true}",
                sent.get().getAsJsonObject("update").get("owner").toString());
        assertEquals(
                RegistryWriteResult.Status.REFUSED,
                writer.updateScalar(ACCOUNT, "owner", "Future", "credentials", "new")
                        .join()
                        .status());
        assertEquals(
                RegistryWriteResult.Status.REFUSED,
                writer("unqualified").defaultDomain("d").join().status());
        assertEquals(3, count.get());
    }

    @Test
    void preservesLinkedObjectOrderAndServerAssignedIdAndReportsLostResponse() {
        var writer = writer(hash);
        reply.set(
                "{\"accountId\":\"a\",\"notDestroyed\":{\"domain\":{\"type\":\"objectIsLinked\",\"linkedObjects\":["
                    + "{\"object\":\"Account\",\"id\":\"hidden\"},{\"object\":\"MailingList\",\"id\":\"l\"}]}}}");
        var result = writer.destroy(DOMAIN, "domain").join();
        assertEquals("objectIsLinked", result.code());
        assertEquals(
                List.of(
                        new DirectoryReference("x:Account", "hidden"),
                        new DirectoryReference("x:MailingList", "l")),
                result.links());
        reply.set("{\"accountId\":\"a\",\"created\":{\"new\":{\"id\":\"allocated\"}}}");
        assertEquals("allocated", writer.createDomain("fixture.test").join().id());
        assertFalse(sent.get().getAsJsonObject("create").getAsJsonObject("new").has("id"));
        reply.set(null);
        assertEquals(
                RegistryWriteResult.Status.UNKNOWN,
                writer.destroy(DOMAIN, "domain").join().status());
        assertEquals(3, count.get());
    }
}
