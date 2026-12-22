package de.neitzel.net.jmap.sieve;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import com.sun.net.httpserver.*;

import de.neitzel.net.jmap.*;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

/** Exercises standard Sieve validation, activation and post-write reconciliation. */
class SieveAccountTest {
    /** Creates an isolated test instance for JUnit. */
    SieveAccountTest() {}

    /**
     * Checks activation of the new script and reconciliation of the implicitly deactivated script.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void changesTheActiveScriptAndReconcilesThePreviousImplicitUpdate() throws Exception {
        try (var wire = new Server()) {
            var sieve = wire.account();
            var before = sieve.scripts().join();
            assertEquals("previous", before.active().orElseThrow().id());
            assertNull(before.active().orElseThrow().name());
            var blob = new JmapBlob("a", "newBlob", "application/sieve", 7);
            assertEquals(SieveValidation.Status.VALID, sieve.validate(blob).join().status());
            var created = sieve.create("Keep mail", blob, before.state()).join();
            assertEquals("candidate", created.created().get("script").get("id"));
            var result = sieve.activate("candidate", created.newState()).join();
            assertEquals(SieveActivation.Reply.ACKNOWLEDGED, result.reply());
            assertEquals(false, result.acknowledgement().updated().get("previous").get("isActive"));
            assertEquals(true, result.acknowledgement().updated().get("candidate").get("isActive"));
            assertEquals("candidate", result.readback().active().orElseThrow().id());
            assertEquals(List.of("get", "validate", "set", "set", "get"), wire.methods);
        }
    }

    /**
     * Distinguishes invalid script content from a rejected validation request and checks active state.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Tag("NETWORK-09")
    @Test
    void invalidContentIsDistinctFromRejectedValidationAndLeavesExistingScriptActive()
            throws Exception {
        try (var wire = new Server()) {
            var sieve = wire.account();
            var invalid = new JmapBlob("a", "invalidBlob", "application/sieve", 6);
            var checked = sieve.validate(invalid).join();
            assertEquals(SieveValidation.Status.INVALID, checked.status());
            assertEquals("invalidSieve", checked.type());
            assertEquals("line 1", checked.description());
            assertEquals("previous", sieve.scripts().join().active().orElseThrow().id());
            var denied =
                    sieve.validate(new JmapBlob("a", "forbiddenBlob", "application/sieve", 5))
                            .join();
            assertEquals(SieveValidation.Status.REJECTED, denied.status());
            assertEquals("forbidden", denied.type());
            var rejected = sieve.create(null, invalid, null).join();
            assertEquals("invalidSieve", rejected.notCreated().get("script").get("type"));
            var ignored = sieve.activate("nonexistent", null).join();
            assertEquals(SieveActivation.Reply.ACKNOWLEDGED, ignored.reply());
            assertEquals("previous", ignored.readback().active().orElseThrow().id());
            var refused = sieve.activate("candidate", "stale").join();
            assertEquals(SieveActivation.Reply.REJECTED, refused.reply());
            assertEquals("stateMismatch", refused.rejectionType());
            assertEquals("previous", refused.readback().active().orElseThrow().id());
        }
    }

    /**
     * Checks a confirmed empty active set after deactivation and prevents replay of uncertain writes.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void explicitDeactivationReadsActualEmptyStateAndUncertainWriteIsNeverRepeated()
            throws Exception {
        try (var wire = new Server()) {
            var sieve = wire.account();
            wire.loseReply = true;
            var result = sieve.deactivate(null).join();
            assertEquals(SieveActivation.Reply.UNKNOWN, result.reply());
            assertTrue(result.readback().active().isEmpty());
            assertEquals(List.of("set", "get"), wire.methods);
            wire.active = "previous";
            wire.loseReply = false;
            var known = sieve.deactivate(null).join();
            assertEquals(SieveActivation.Reply.ACKNOWLEDGED, known.reply());
            assertEquals(false, known.acknowledgement().updated().get("previous").get("isActive"));
            assertTrue(known.readback().active().isEmpty());
        }
    }

    /**
     * Rejects incompatible account scopes and blob references before submission.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void rejectsIncompatibleScopesAndBlobReferencesBeforeSending() throws Exception {
        try (var wire = new Server()) {
            var sieve = wire.account();
            var foreign = new JmapBlob("other", "same", "application/sieve", 7);
            assertThrows(IllegalArgumentException.class, () -> sieve.validate(foreign));
            assertThrows(
                    IllegalArgumentException.class, () -> sieve.create("Keep mail", foreign, null));
            assertThrows(
                    IllegalArgumentException.class,
                    () ->
                            sieve.create(
                                    "界".repeat(180),
                                    new JmapBlob("a", "largeName", "application/sieve", 7),
                                    null));
            var cap = SieveAccount.CAPABILITY;
            var session =
                    new JmapSession(
                            "reader",
                            "s",
                            wire.base.resolve("/api"),
                            "",
                            "",
                            "",
                            Map.of(JmapSession.CORE, Map.of(), cap, Map.of()),
                            Map.of(
                                    "b",
                                    new JmapSession.Account(
                                            "read only", true, true, Map.of(cap, Map.of()))),
                            Map.of());
            var readOnly = new SieveAccount(wire.client, session, "b");
            assertThrows(IllegalArgumentException.class, () -> readOnly.activate("previous", null));
            assertThrows(
                    IllegalArgumentException.class,
                    () -> new SieveAccount(wire.client, session, "absent"));
            assertTrue(wire.methods.isEmpty());
        }
    }

    /**
     * Separates malformed activation acknowledgement from subsequent readback failure.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void malformedActivationEvidenceKeepsTheWriteUnknownAndAFailedReadbackSeparate()
            throws Exception {
        try (var wire = new Server()) {
            wire.extraUpdate = true;
            var result = wire.account().deactivate(null).join();
            assertEquals(SieveActivation.Reply.UNKNOWN, result.reply());
            assertNotNull(result.readback());
            wire.failReads = true;
            var noRead = wire.account().deactivate(null).join();
            assertEquals(SieveActivation.Reply.UNKNOWN, noRead.reply());
            assertNull(noRead.readback());
            assertEquals(List.of("set", "get", "set", "get"), wire.methods);
        }
    }

    /**
     * Checks the readback requirement when the activation response lacks a positive target change.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test void activationWithoutAPositiveTargetChangeRequiresSeparateReadback() throws Exception {
        try(var wire=new Server()) {
            wire.missingTarget=true;
            var result=wire.account().activate("candidate",null).join();
            assertEquals(SieveActivation.Reply.UNKNOWN,result.reply());
            assertNotNull(result.readback());
            assertEquals(List.of("set","get"),wire.methods);
        }
    }

    /** A standard-only, account-scoped wire server, independent of the library's decoder. */
    private static final class Server implements AutoCloseable {
        /** Whether the selected activation target is absent from readback. */
        volatile boolean missingTarget;
        /** Loopback HTTP listener owned by this fixture. */
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        /** HTTP origin of the fixture listener. */
        final URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        /** JMAP transport used for this account binding. */
        final JmapClient client = new JmapClient(base, Duration.ofSeconds(3), Map.of());
        /** Method names observed by the loopback server in arrival order. */
        final List<String> methods = new CopyOnWriteArrayList<>();
        /** ID of the active script simulated by the fixture. */
        volatile String active = "previous";
        /** Whether the fixture has accepted the script creation. */
        boolean created;
        /** Whether to drop the next write acknowledgement. */
        volatile boolean loseReply;
        /** Whether the fixture adds an unexpected implicit update. */
        volatile boolean extraUpdate;
        /** Whether subsequent fixture reads should fail. */
        volatile boolean failReads;

        /**
         * Starts the Sieve fixture with stateful query, Get and Set responses.
         * @throws Exception if fixture setup, the exchange or teardown fails
         */
        Server() throws Exception {
            server.createContext(
                    "/api",
                    ex -> {
                        try (ex) {
                            var request =
                                    JsonParser.parseString(
                                                    new String(
                                                            ex.getRequestBody().readAllBytes(),
                                                            StandardCharsets.UTF_8))
                                            .getAsJsonObject();
                            var using =
                                    request.getAsJsonArray("using").asList().stream()
                                            .map(JsonElement::getAsString)
                                            .toList();
                            var call =
                                    request.getAsJsonArray("methodCalls").get(0).getAsJsonArray();
                            var method = call.get(0).getAsString();
                            var args = call.get(1).getAsJsonObject();
                            if (!Set.copyOf(using)
                                            .equals(
                                                    Set.of(
                                                            JmapSession.CORE,
                                                            "urn:ietf:params:jmap:sieve"))
                                    || !"a".equals(args.get("accountId").getAsString())) {
                                ex.sendResponseHeaders(400, -1);
                                return;
                            }
                            var suffix = method.substring("SieveScript/".length());
                            methods.add(suffix);
                            if (failReads && suffix.equals("get")) {
                                ex.sendResponseHeaders(503, -1);
                                return;
                            }
                            String body =
                                    switch (suffix) {
                                        case "get" ->
                                                "{'accountId':'a','state':'s1','notFound':[],'list':["
                                                    + "{'id':'previous','name':null,'blobId':'oldBlob','isActive':"
                                                        + "previous".equals(active)
                                                        + "}"
                                                        + (created
                                                                ? ",{'id':'candidate','name':'Keep"
                                                                      + " mail','blobId':'newBlob','isActive':"
                                                                        + "candidate".equals(active)
                                                                        + "}"
                                                                : "")
                                                        + "]}";
                                        case "validate" ->
                                                switch (args.get("blobId").getAsString()) {
                                                    case "invalidBlob" ->
                                                            "{'accountId':'a','error':{'type':'invalidSieve','description':'line"
                                                                + " 1'}}";
                                                    case "forbiddenBlob" -> "{'type':'forbidden'}";
                                                    default -> "{'accountId':'a','error':null}";
                                                };
                                        case "set" -> {
                                            if (args.has("create")) {
                                                var script =
                                                        args.getAsJsonObject("create")
                                                                .getAsJsonObject("script");
                                                if (script.get("blobId")
                                                        .getAsString()
                                                        .equals("invalidBlob"))
                                                    yield "{'accountId':'a','oldState':'s1','newState':'s1','notCreated':{'script':{'type':'invalidSieve'}}}";
                                                if (!script.get("blobId")
                                                                .getAsString()
                                                                .equals("newBlob")
                                                        || !script.get("name")
                                                                .getAsString()
                                                                .equals("Keep mail"))
                                                    throw new AssertionError();
                                                created = true;
                                                yield "{'accountId':'a','oldState':'s1','newState':'s2','created':{'script':{'id':'candidate'}}}";
                                            }
                                            if (args.has("onSuccessDeactivateScript")) {
                                                active = null;
                                                if (missingTarget) yield "{'accountId':'a','newState':'s2','updated':{'previous':{'isActive':false}}}";
                                            if (extraUpdate)
                                                    yield "{'accountId':'a','newState':'s2','updated':{'previous':{'isActive':false},'unrelated':{'name':'other'}}}";
                                                yield "{'accountId':'a','oldState':'s1','newState':'s2','updated':{'previous':{'isActive':false}}}";
                                            }
                                            if ("nonexistent"
                                                    .equals(
                                                            args.get("onSuccessActivateScript")
                                                                    .getAsString()))
                                                yield "{'accountId':'a','oldState':'s1','newState':'s1'}";
                                            if (args.has("ifInState")
                                                    && "stale"
                                                            .equals(
                                                                    args.get("ifInState")
                                                                            .getAsString()))
                                                yield "{'type':'stateMismatch'}";
                                            if (!args.get("onSuccessActivateScript")
                                                            .getAsString()
                                                            .equals("candidate")
                                                    || !args.get("ifInState")
                                                            .getAsString()
                                                            .equals("s2"))
                                                throw new AssertionError();
                                            active = "candidate";
                                            yield "{'accountId':'a','oldState':'s2','newState':'s3','updated':{'previous':{'isActive':false},'candidate':{'isActive':true}}}";
                                        }
                                        default -> throw new AssertionError();
                                    };
                            if (loseReply && suffix.equals("set")) {
                                ex.sendResponseHeaders(500, -1);
                                return;
                            }
                            String responseName =
                                    body.startsWith("{'type'")
                                            ? "\"error\""
                                            : call.get(0).toString();
                            var json =
                                    ("{\"sessionState\":\"S\",\"methodResponses\":[["
                                                    + responseName
                                                    + ","
                                                    + body.replace('\'', '"')
                                                    + ","
                                                    + call.get(2)
                                                    + "]]}")
                                            .getBytes(StandardCharsets.UTF_8);
                            ex.sendResponseHeaders(200, json.length);
                            ex.getResponseBody().write(json);
                        }
                    });
            server.start();
        }

        /**
         * Binds the Sieve client to the fixture's capability and account.
         * @return fixture Sieve account
         */
        SieveAccount account() {
            String cap = "urn:ietf:params:jmap:sieve";
            var session =
                    new JmapSession(
                            "reader",
                            "S",
                            base.resolve("/api"),
                            "",
                            "",
                            "",
                            Map.of(
                                    JmapSession.CORE,
                                    Map.of(),
                                    cap,
                                    Map.of("implementation", "SieveTest")),
                            Map.of(
                                    "a",
                                    new JmapSession.Account(
                                            "A",
                                            true,
                                            false,
                                            Map.of(
                                                    cap,
                                                    Map.of(
                                                            "maxSizeScriptName",
                                                            512,
                                                            "maxSizeScript",
                                                            65536,
                                                            "sieveExtensions",
                                                            List.of())))),
                            Map.of(cap, "a"));
            return new SieveAccount(client, session, "a");
        }

        /** Stops the Sieve listener and closes the client transport. */
        @Override
        public void close() {
            server.stop(0);
            client.close();
        }
    }
}
