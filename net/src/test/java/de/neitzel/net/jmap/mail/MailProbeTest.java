package de.neitzel.net.jmap.mail;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;

import de.neitzel.net.jmap.JmapClient;
import de.neitzel.net.jmap.JmapSession;
import de.neitzel.net.jmap.submission.SubmissionAccount;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/** Exercises Mail and Submission correlation across draft, sending and receipt. */
class MailProbeTest {
    /** Creates an isolated test instance for JUnit. */
    MailProbeTest() {}

    /** Standard JMAP Mail capability used by the fixture. */
    static final String MAIL = "urn:ietf:params:jmap:mail";
    /** Standard JMAP Submission capability used by the fixture. */
    static final String SUB = "urn:ietf:params:jmap:submission";

    /** Loopback mail-method fixture retaining the submitted invocation tuples. */
    static class Wire implements AutoCloseable {
        /** Loopback HTTP server simulating mail methods. */
        final HttpServer http;
        /** JMAP transport used for this account binding. */
        final JmapClient client;
        /** Advertised endpoints, accounts and capabilities for the active binding. */
        final JmapSession session;
        /** Account ID advertised by the fixture mail server. */
        final String account;
        /** Method invocations in request order. */
        final List<JsonArray> calls = new CopyOnWriteArrayList<>();
        /** Configurable method reply supplied by the test. */
        volatile Function<JsonArray, String> reply;

        /**
         * Starts a loopback mail server advertising the capabilities selected for this test.
         * @param account selected account binding
         * @param capabilities capability declarations advertised by the fixture
         * @throws Exception if fixture setup, the exchange or teardown fails
         */
        Wire(String account, String... capabilities) throws Exception {
            this.account = account;
            http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            http.createContext(
                    "/api",
                    exchange -> {
                        try (exchange) {
                            var envelope =
                                    JsonParser.parseString(
                                                    new String(
                                                            exchange.getRequestBody()
                                                                    .readAllBytes(),
                                                            StandardCharsets.UTF_8))
                                            .getAsJsonObject();
                            var call =
                                    envelope.getAsJsonArray("methodCalls").get(0).getAsJsonArray();
                            calls.add(call);
                            String result = reply.apply(call);
                            if (result == null)
                                return; // Server committed the write but lost its response.
                            byte[] body =
                                    ("{\"sessionState\":\"S\",\"methodResponses\":["
                                                    + result
                                                    + "]}")
                                            .getBytes(StandardCharsets.UTF_8);
                            exchange.sendResponseHeaders(200, body.length);
                            exchange.getResponseBody().write(body);
                        }
                    });
            http.start();
            var origin = URI.create("http://127.0.0.1:" + http.getAddress().getPort());
            client = new JmapClient(origin, Duration.ofSeconds(4), Map.of());
            Map<String, Map<String, Object>> caps = new HashMap<>();
            for (var c : capabilities) caps.put(c, Map.of());
            session =
                    new JmapSession(
                            "user",
                            "S",
                            origin.resolve("/api"),
                            "",
                            "",
                            "",
                            Map.of(JmapSession.CORE, Map.of()),
                            Map.of(account, new JmapSession.Account("Account", true, false, caps)),
                            Map.of());
        }

        /**
         * Encodes a response correlated with the request's call ID.
         * @param call initiating method invocation
         * @param name method response name
         * @param args wire method arguments
         * @return wire response tuple
         */
        String answer(JsonArray call, String name, String args) {
            return "[\"" + name + "\"," + args + "," + call.get(2) + "]";
        }

        /**
         * Builds a successful mail method response for this account.
         * @param call initiating method invocation
         * @param fields serialized account-specific response members
         * @return correlated response tuple
         */
        String result(JsonArray call, String fields) {
            return answer(
                    call,
                    call.get(0).getAsString(),
                    "{\"accountId\":\"" + account + "\"," + fields + "}");
        }

        /** Closes the mail client and its fixture server. */
        public void close() {
            client.close();
            http.stop(0);
        }
    }

    /**
     * Checks that only the exact generated SMTP marker matches in the selected JMAP mailbox.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test void findsOnlyTheExactGeneratedSmtpMarkerInTheSelectedJmapMailbox() throws Exception {
        try(var wire=new Wire("target",MAIL)){
            var marker=ProbeMarker.create();
            var account=new MailAccount(wire.client,wire.session,"target");
            wire.reply=c->c.get(0).getAsString().endsWith("/query") ? wire.result(c,
                    "\"queryState\":\"s\",\"position\":0,\"total\":2,\"ids\":[\"mail\",\"other\"]")
                    :wire.result(c,"\"state\":\"s\",\"list\":[{\"id\":\"mail\",\"mailboxIds\":{\"inbox\":true},\"messageId\":[\""
                    +marker.messageId()+"\"]},{\"id\":\"other\",\"mailboxIds\":{\"inbox\":true},\"messageId\":[\"unrelated@example.test\"]}],\"notFound\":[]");
            var matches=account.findReceived("inbox",marker).join();
            assertEquals(List.of("mail"),matches.stream().map(ProbeEmail::id).toList());
            assertEquals(marker.subject(),matches.getFirst().subject());
        }
    }
    /**
     * Checks that mailbox role resolution stays within the requested account.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void selectsTheMailboxRoleInTheRequestedMailAccount() throws Exception {
        try (var wire = new Wire("sender", MAIL)) {
            wire.reply =
                    call ->
                            wire.result(
                                    call,
                                    "\"queryState\":\"v\",\"position\":0,\"ids\":[\"m2\"],\"total\":1");
            var account = new MailAccount(wire.client, wire.session, "sender");
            assertEquals(Optional.of("m2"), account.mailboxByRole("drafts").join());
            var call = wire.calls.getFirst();
            assertEquals("Mailbox/query", call.get(0).getAsString());
            assertEquals(
                    "drafts",
                    call.get(1)
                            .getAsJsonObject()
                            .getAsJsonObject("filter")
                            .get("role")
                            .getAsString());
            assertEquals("sender", call.get(1).getAsJsonObject().get("accountId").getAsString());
        }
        try (var wire = new Wire("sender", SUB)) {
            var error =
                    assertThrows(
                            UnsupportedOperationException.class,
                            () -> new MailAccount(wire.client, wire.session, "sender"));
            assertTrue(error.getMessage().contains(MAIL));
            assertTrue(wire.calls.isEmpty());
        }
    }

    /**
     * Checks that submission requires the configured identity and the Submission capability.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void selectsOnlyTheConfiguredIdentityAndRequiresSubmissionCapability() throws Exception {
        try (var wire = new Wire("s", MAIL, SUB)) {
            var account = new SubmissionAccount(new MailAccount(wire.client, wire.session, "s"));
            wire.reply =
                    call ->
                            wire.result(
                                    call,
                                    "\"state\":\"s\",\"list\":[{\"id\":\"bad\",\"email\":\"other@example.org\"},{\"id\":\"right\",\"email\":\"sender@example.org\"}]");
            var identity = account.identityByEmail("sender@example.org").join().orElseThrow();
            assertEquals("right", identity.id());
            assertEquals("sender@example.org", identity.email());
            assertTrue(account.identityByEmail("absent@example.org").join().isEmpty());
            assertEquals("Identity/get", wire.calls.getFirst().get(0).getAsString());
        }
        try (var wire = new Wire("s", MAIL)) {
            var error =
                    assertThrows(
                            UnsupportedOperationException.class,
                            () ->
                                    new SubmissionAccount(
                                            new MailAccount(wire.client, wire.session, "s")));
            assertTrue(error.getMessage().contains(SUB));
        }
    }

    /**
     * Checks that cleanup is confined to the one correlated draft returned by creation.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void createsOneCorrelatedDraftAndCanOnlyRemoveItsReturnedId() throws Exception {
        try (var wire = new Wire("source", MAIL)) {
            var account = new MailAccount(wire.client, wire.session, "source");
            wire.reply =
                    call ->
                            wire.result(
                                    call,
                                    "\"newState\":\"1\",\"created\":{\"probe\":{\"id\":\"own123\"}}");
            var draft =
                    account.createProbe("drafts", "sender@example.org", "recipient@example.org")
                            .join();
            var create =
                    wire.calls
                            .getFirst()
                            .get(1)
                            .getAsJsonObject()
                            .getAsJsonObject("create")
                            .getAsJsonObject("probe");
            assertEquals("own123", draft.id());
            assertEquals(
                    draft.messageId(), create.getAsJsonArray("messageId").get(0).getAsString());
            assertTrue(create.getAsJsonObject("mailboxIds").get("drafts").getAsBoolean());
            assertEquals(
                    "recipient@example.org",
                    create.getAsJsonArray("to")
                            .get(0)
                            .getAsJsonObject()
                            .get("email")
                            .getAsString());
            wire.reply = call -> wire.result(call, "\"newState\":\"2\",\"destroyed\":[\"own123\"]");
            assertEquals(List.of("own123"), draft.destroy().join().destroyed());
            assertEquals(
                    "[\"own123\"]",
                    wire.calls.getLast().get(1).getAsJsonObject().get("destroy").toString());
            wire.reply =
                    call ->
                            wire.result(
                                    call,
                                    "\"newState\":\"2\",\"notCreated\":{\"probe\":{\"type\":\"overQuota\"}}");
            var failure =
                    assertThrows(
                            java.util.concurrent.CompletionException.class,
                            () ->
                                    account.createProbe(
                                                    "drafts",
                                                    "sender@example.org",
                                                    "recipient@example.org")
                                            .join());
            assertEquals(
                    "overQuota",
                    assertInstanceOf(ProbeCreationException.class, failure.getCause()).type());
        }
    }

    /**
     * Recovers the committed draft by marker after the server drops its creation acknowledgement.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Tag("NETWORK-12")
    @Test
    void recoversOnlyTheCommittedDraftWhenItsCreateResponseIsLost() throws Exception {
        try (var wire = new Wire("source", MAIL)) {
            var sender = new MailAccount(wire.client, wire.session, "source");
            var stored = new java.util.concurrent.atomic.AtomicReference<String>();
            wire.reply =
                    call -> {
                        stored.set(
                                call.get(1)
                                        .getAsJsonObject()
                                        .getAsJsonObject("create")
                                        .getAsJsonObject("probe")
                                        .getAsJsonArray("messageId")
                                        .get(0)
                                        .getAsString());
                        return null;
                    };
            var failed =
                    assertThrows(
                            java.util.concurrent.CompletionException.class,
                            () ->
                                    sender.createProbe(
                                                    "drafts", "from@example.org", "to@example.org")
                                            .join());
            var unknown =
                    assertInstanceOf(ProbeDraftOutcomeUnknownException.class, failed.getCause());
            assertEquals(stored.get(), unknown.messageId());
            assertEquals("drafts", unknown.draftsMailboxId());
            assertEquals(1, wire.calls.size());

            wire.reply =
                    call ->
                            switch (call.get(0).getAsString()) {
                                case "Email/query" ->
                                        wire.result(
                                                call,
                                                "\"queryState\":\"s\",\"position\":0,\"total\":2,\"ids\":[\"other\",\"owned\"]");
                                case "Email/get" ->
                                        wire.result(
                                                call,
                                                "\"state\":\"s\",\"list\":[{\"id\":\"other\",\"mailboxIds\":{\"drafts\":true},"
                                                    + "\"messageId\":[\"unrelated@example.org\"]},{\"id\":\"owned\",\"mailboxIds\":{\"drafts\":true},"
                                                    + "\"messageId\":[\""
                                                        + stored.get()
                                                        + "\"]}]");
                                default ->
                                        throw new AssertionError(
                                                "Unexpected write during reconciliation");
                            };
            var found = unknown.findDraft().join().orElseThrow();
            assertTrue(found.isDraftOf(sender));
            assertEquals(stored.get(), found.messageId());
            assertEquals("owned", found.id());
            var query = wire.calls.get(1).get(1).getAsJsonObject();
            assertEquals("source", query.get("accountId").getAsString());
            assertEquals("drafts", query.getAsJsonObject("filter").get("inMailbox").getAsString());
            assertEquals(
                    found.subject(), query.getAsJsonObject("filter").get("subject").getAsString());
            wire.reply = call -> wire.result(call, "\"newState\":\"t\",\"destroyed\":[\"owned\"]");
            assertEquals(List.of("owned"), found.destroy().join().destroyed());
            assertEquals(
                    "[\"owned\"]",
                    wire.calls.getLast().get(1).getAsJsonObject().get("destroy").toString());
            assertEquals(
                    List.of("Email/set", "Email/query", "Email/get", "Email/set"),
                    wire.calls.stream().map(c -> c.get(0).getAsString()).toList());
        }
    }

    /**
     * Checks that missing or ambiguous reconciliation evidence triggers no further write.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void emptyAndAmbiguousReconciliationNeverIssueAnotherWrite() throws Exception {
        try (var wire = new Wire("source", MAIL)) {
            var account = new MailAccount(wire.client, wire.session, "source");
            wire.reply = call -> null;
            var failed =
                    assertThrows(
                            java.util.concurrent.CompletionException.class,
                            () ->
                                    account.createProbe(
                                                    "drafts", "from@example.org", "to@example.org")
                                            .join());
            var unknown =
                    assertInstanceOf(ProbeDraftOutcomeUnknownException.class, failed.getCause());

            wire.reply =
                    call ->
                            wire.result(
                                    call,
                                    "\"queryState\":\"s\",\"position\":0,\"total\":0,\"ids\":[]");
            assertTrue(unknown.findDraft().join().isEmpty());

            wire.reply =
                    call -> {
                        if (call.get(0).getAsString().equals("Email/query")) {
                            return wire.result(
                                    call,
                                    "\"queryState\":\"s\",\"position\":0,\"total\":2,\"ids\":[\"1\",\"2\"]");
                        }
                        String membership =
                                "\",\"mailboxIds\":{\"drafts\":true},\"messageId\":[\""
                                        + unknown.messageId()
                                        + "\"]}";
                        return wire.result(
                                call,
                                "\"state\":\"s\",\"list\":[{\"id\":\"1"
                                        + membership
                                        + ",{\"id\":\"2"
                                        + membership
                                        + "]");
                    };
            var multiple =
                    assertThrows(
                            java.util.concurrent.CompletionException.class,
                            () -> unknown.findDraft().join());
            assertEquals("Ambiguous probe draft", multiple.getCause().getMessage());
            assertEquals(
                    List.of("Email/set", "Email/query", "Email/query", "Email/get"),
                    wire.calls.stream().map(c -> c.get(0).getAsString()).toList());
        }
    }

    /**
     * Checks exact recipient-header evidence without changing the message's seen state.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void checksTheImmutableHeaderInTheRecipientsMailboxWithoutMarkingAnythingSeen()
            throws Exception {
        try (var source = new Wire("a", MAIL);
                var target = new Wire("a", MAIL)) {
            var sender = new MailAccount(source.client, source.session, "a");
            var receiver = new MailAccount(target.client, target.session, "a");
            source.reply =
                    call ->
                            source.result(
                                    call,
                                    "\"newState\":\"s\",\"created\":{\"probe\":{\"id\":\"local\"}}");
            var draft = sender.createProbe("drafts", "from@example.test", "to@example.test").join();
            target.reply =
                    call ->
                            switch (call.get(0).getAsString()) {
                                case "Email/query" ->
                                        target.result(
                                                call,
                                                "\"queryState\":\"s\",\"position\":0,\"total\":3,\"ids\":[\"local\",\"moved\",\"match\"]");
                                case "Email/get" ->
                                        target.result(
                                                call,
                                                "\"state\":\"s\",\"list\":["
                                                        + "{\"id\":\"local\",\"subject\":\""
                                                        + draft.subject()
                                                        + "\",\"messageId\":[\"unrelated@example.test\"],\"mailboxIds\":{\"inbox\":true}},"
                                                        + "{\"id\":\"moved\",\"messageId\":[\""
                                                        + draft.messageId()
                                                        + "\"],\"mailboxIds\":{\"other\":true}},"
                                                        + "{\"id\":\"match\",\"messageId\":[\""
                                                        + draft.messageId()
                                                        + "\"],\"mailboxIds\":{\"inbox\":true}}]");
                                default ->
                                        target.result(
                                                call,
                                                "\"newState\":\"s\",\"destroyed\":[\"match\"]");
                            };
            var matches = receiver.findReceived("inbox", draft).join();
            assertEquals(List.of("match"), matches.stream().map(ProbeEmail::id).toList());
            assertFalse(matches.getFirst().isDraftOf(receiver));
            assertEquals(
                    List.of("Email/query", "Email/get"),
                    target.calls.stream().map(c -> c.get(0).getAsString()).toList());
            var filter = target.calls.getFirst().get(1).getAsJsonObject().getAsJsonObject("filter");
            assertEquals("inbox", filter.get("inMailbox").getAsString());
            assertEquals(draft.subject(), filter.get("subject").getAsString());
            assertTrue(draft.subject().contains(draft.messageId().split("@")[0]));
            var fields =
                    target.calls.getLast().get(1).getAsJsonObject().getAsJsonArray("properties");
            assertFalse(fields.toString().contains("body"));
            assertEquals(List.of("match"), matches.getFirst().destroy().join().destroyed());
            assertEquals(1, source.calls.size());
        }
    }

    /**
     * Checks submission outcomes independently of receipt and retains implicit method responses.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void submissionReportsAcceptedOrRejectedIndependentlyFromReceiptAndKeepsImplicitCalls()
            throws Exception {
        try (var wire = new Wire("send", MAIL, SUB);
                var other = new Wire("send", MAIL, SUB)) {
            var sender = new MailAccount(wire.client, wire.session, "send");
            var submission = new SubmissionAccount(sender);
            var otherSubmission =
                    new SubmissionAccount(new MailAccount(other.client, other.session, "send"));
            Function<JsonArray, String> identities =
                    c ->
                            wire.result(
                                    c,
                                    "\"state\":\"s\",\"list\":[{\"id\":\"i\",\"email\":\"sender@example.org\"},{\"id\":\"j\",\"email\":\"wrong@example.org\"}]");
            wire.reply = identities;
            other.reply = identities;
            var identity = submission.identityByEmail("sender@example.org").join().orElseThrow();
            var wrong = submission.identityByEmail("wrong@example.org").join().orElseThrow();
            var foreign =
                    otherSubmission.identityByEmail("sender@example.org").join().orElseThrow();
            wire.reply =
                    c ->
                            wire.result(
                                    c,
                                    "\"newState\":\"s\",\"created\":{\"probe\":{\"id\":\"sent-draft\"}}");
            var draft = sender.createProbe("drafts", "sender@example.org", "to@example.org").join();
            int before = wire.calls.size();
            assertThrows(IllegalArgumentException.class, () -> submission.submit(wrong, draft));
            assertThrows(IllegalArgumentException.class, () -> submission.submit(foreign, draft));
            assertEquals(before, wire.calls.size());
            wire.reply =
                    c ->
                            wire.result(
                                            c,
                                            "\"newState\":\"s\",\"created\":{\"probe\":{\"id\":\"submitted\"}}")
                                    + ","
                                    + wire.answer(
                                            c,
                                            "Email/set",
                                            "{\"accountId\":\"send\",\"newState\":\"E\",\"notUpdated\":{\"sent-draft\":{\"type\":\"forbidden\"}}}");
            var accepted = submission.submit(identity, draft).join();
            var result = accepted.result();
            assertEquals(Optional.of("submitted"), accepted.id());
            assertEquals(
                    List.of("EmailSubmission/set", "Email/set"),
                    result.methodResponses().stream().map(r -> r.name()).toList());
            assertTrue(result.methodResponses().getLast().arguments().containsKey("notUpdated"));
            var sent = wire.calls.getLast().get(1).getAsJsonObject();
            assertEquals(
                    "i",
                    sent.getAsJsonObject("create")
                            .getAsJsonObject("probe")
                            .get("identityId")
                            .getAsString());
            assertEquals(
                    "sent-draft",
                    sent.getAsJsonObject("create")
                            .getAsJsonObject("probe")
                            .get("emailId")
                            .getAsString());
            assertTrue(
                    sent.getAsJsonObject("onSuccessUpdateEmail")
                            .getAsJsonObject("#probe")
                            .get("keywords/$draft")
                            .isJsonNull());
            wire.reply = c -> wire.result(c,"\"state\":\"s\",\"list\":[{\"id\":\"submitted\",\"deliveryStatus\":{\"to@example.test\":{\"delivered\":\"no\"}},\"dsnBlobIds\":[]}],\"notFound\":[]");
            var report=accepted.deliveryReport().join().objects().get("submitted");
            assertEquals(Map.of("to@example.test",Map.of("delivered","no")), report.get("deliveryStatus"));
            wire.reply =
                    c ->
                            wire.result(
                                    c,
                                    "\"newState\":\"s\",\"notCreated\":{\"probe\":{\"type\":\"forbiddenToSend\"}}");
            var declined = submission.submit(identity, draft).join();
            assertTrue(declined.id().isEmpty());
            assertEquals(
                    "forbiddenToSend", declined.result().notCreated().get("probe").get("type"));
            assertThrows(IllegalStateException.class, declined::destroy);
            wire.reply = c -> wire.result(c, "\"newState\":\"E2\",\"destroyed\":[\"submitted\"]");
            assertEquals(List.of("submitted"), accepted.destroy().join().destroyed());
            assertEquals("EmailSubmission/set", wire.calls.getLast().get(0).getAsString());
        }
    }

    /**
     * Checks a domain identity against the domain part of the selected sender address.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void authorizesDomainIdentityOnlyForTheSelectedMailboxDomain() throws Exception {
        try (var wire = new Wire("send", MAIL, SUB)) {
            var sender = new MailAccount(wire.client, wire.session, "send");
            var submissions = new SubmissionAccount(sender);
            wire.reply =
                    c ->
                            wire.result(
                                    c,
                                    "\"state\":\"s\",\"list\":[{\"id\":\"wild\",\"email\":\"*@example.org\"}]");
            var wildcard = submissions.identityByEmail("desk@EXAMPLE.ORG").join().orElseThrow();
            assertEquals("wild", wildcard.id());
            assertTrue(submissions.identityByEmail("desk@otherexample.org").join().isEmpty());
            assertTrue(submissions.identityByEmail("desk@sub.example.org").join().isEmpty());
            wire.reply =
                    c ->
                            wire.result(
                                    c, "\"newState\":\"s\",\"created\":{\"probe\":{\"id\":\"x\"}}");
            var inDomain =
                    sender.createProbe("drafts", "desk@EXAMPLE.ORG", "to@example.org").join();
            var otherDomain =
                    sender.createProbe("drafts", "desk@sub.example.org", "to@example.org").join();
            assertThrows(
                    IllegalArgumentException.class,
                    () -> submissions.submit(wildcard, otherDomain));
            assertTrue(submissions.submit(wildcard, inDomain).join().id().isPresent());
        }
    }
}
