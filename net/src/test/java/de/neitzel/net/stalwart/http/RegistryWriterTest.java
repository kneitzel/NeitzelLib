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

/** Checks Stalwart registry write qualification and acknowledgement handling. */
class RegistryWriterTest {
    /** Creates an isolated test instance for JUnit. */
    RegistryWriterTest() {}

    /** Loopback HTTP listener owned by this fixture. */
    HttpServer server;
    /** JMAP transport used for this account binding. */
    JmapClient client;
    /** Advertised endpoints, accounts and capabilities for the active binding. */
    JmapSession session;
    /** Effective administrative permissions advertised by the fixture. */
    final Set<String> permissions =
            Set.of(
                    "sysSystemSettingsUpdate",
                    "sysAccountUpdate",
                    "sysDomainCreate",
                    "sysDomainDestroy",
                    "sysMailingListUpdate");
    /** Most recent registry request captured by the test server. */
    final AtomicReference<JsonObject> sent = new AtomicReference<>();
    /** Configurable method reply supplied by the test. */
    final AtomicReference<String> reply = new AtomicReference<>();
    /** Number of requests observed by the fixture. */
    final AtomicInteger count = new AtomicInteger();
    /** Schema revision advertised by the fixture. */
    final String hash = "kwT7MmoeiBb3I_igtxtQv6B4rBeqrYXNI0Eb40_edhM";

    /**
     * Starts a fresh loopback server for each test and binds the client to its endpoints.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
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

    /** Closes the fixture client and stops its loopback listener. */
    @AfterEach
    void stop() {
        client.close();
        server.stop(0);
    }

    /**
     * Qualifies the writer against the requested fixture schema revision.
     * @param revision schema version expected by the fixture
     * @return registry writer under test
     */
    RegistryWriter writer(String revision) {
        return new RegistryWriter(
                client,
                session,
                "a",
                Optional.empty(),
                new StalwartAccountInfo(permissions, "community", "en"),
                new StalwartSchema(revision, "{}"));
    }

    /** Checks that malformed or unrelated registry results cannot confirm a submitted write. */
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

    /** Checks targeted patch paths and acceptance of a registry reply with no state tokens. */
    @Tag("NETWORK-05")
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

    /** Checks relationship ordering, creation IDs returned by the server and lost acknowledgements. */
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
