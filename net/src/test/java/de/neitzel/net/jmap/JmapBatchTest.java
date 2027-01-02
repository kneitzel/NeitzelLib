package de.neitzel.net.jmap;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** Checks Core batching limits, wire ordering and creation dependencies. */
class JmapBatchTest {
    /** Creates an isolated test instance for JUnit. */
    JmapBatchTest() {}

    /**
     * Checks that implicit responses and method errors survive batching at the advertised limit.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void preservesImplicitResponsesAndMethodErrorsAtTheAdvertisedLimit() throws Exception {
        var received = new AtomicReference<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api", exchange -> {
            try (exchange) {
                received.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                byte[] body = """
                        {"methodResponses":[["A/set",{"created":{}},"1"],["B/set",{},"1"],
                        ["error",{"type":"forbidden"},"2"]],"sessionState":"new","createdIds":{"tmp":"serverId"}}
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        URI origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        try (var client = new JmapClient(origin, Duration.ofSeconds(2), Map.of())) {
            var request = new JmapRequest(List.of("urn:test:example"), List.of(
                    new JmapInvocation("A/set", Map.of(), "1"),
                    new JmapInvocation("C/get", Map.of(), "2")), Map.of());
            var response = client.execute(session(origin, 2), request).join();
            assertEquals(List.of("A/set", "B/set", "error"), response.methodResponses().stream()
                    .map(JmapInvocation::name).toList());
            assertEquals(List.of("1", "1", "2"), response.methodResponses().stream()
                    .map(JmapInvocation::callId).toList());
            assertEquals("forbidden", response.methodResponses().get(2).arguments().get("type"));
            assertEquals("new", response.sessionState());
            assertEquals("serverId", response.createdIds().get("tmp"));
            assertEquals(JsonParser.parseString("""
                    {"using":["urn:ietf:params:jmap:core","urn:test:example"],"createdIds":{},
                    "methodCalls":[["A/set",{},"1"],["C/get",{},"2"]]}
                    """), JsonParser.parseString(received.get()));
        } finally {
            server.stop(0);
        }
    }

    /** Preserves the byte-counted wire envelope and the distinction between absent and empty creation IDs. */
    @Test
    void preservesExactWireEncodingForNestedValues() {
        var arguments = new LinkedHashMap<String, Object>();
        arguments.put("text", "<Grüße&>\u2028\u2029");
        arguments.put("missing", null);
        arguments.put("nested", Arrays.asList(true, new BigDecimal("1.2300"), new BigDecimal("1E+4"), null, Map.of("name", "v")));
        var calls = List.of(new JmapInvocation("Core/echo", arguments, "1"));
        String envelope = "{\"using\":[\"urn:ietf:params:jmap:core\"],\"methodCalls\":[[\"Core/echo\","
                + "{\"text\":\"\\u003cGrüße\\u0026\\u003e\\u2028\\u2029\",\"missing\":null,"
                + "\"nested\":[true,1.2300,1E+4,null,{\"name\":\"v\"}]},\"1\"]]";
        assertEquals(envelope + "}", new JmapRequest(List.of(), calls, null).json());
        assertEquals(envelope + ",\"createdIds\":{}}", new JmapRequest(List.of(), calls, Map.of()).json());
        assertEquals(envelope + ",\"createdIds\":{\"temp\":\"server\"}}",
                new JmapRequest(List.of(), calls, Map.of("temp", "server")).json());
    }

    /** Checks that independent calls split while result and creation references stay with their producers. */
    @Test
    void plansIndependentRequestsAndPreservesResultAndCreationDependencies() {
        var session = session(URI.create("https://example.org"), 2);
        var independent = new JmapInvocation("Core/echo", Map.of(), "0");
        var query = new JmapInvocation("Thing/query", Map.of(), "q");
        var get = new JmapInvocation("Thing/get", Map.of("#ids",
                JmapInvocation.resultReference("q", "Thing/query", "/ids")), "g");
        var create = new JmapInvocation("Thing/set", Map.of("create", Map.of("new", Map.of())), "c");
        var link = new JmapInvocation("Box/set", Map.of("create", Map.of("b",
                Map.of("thingIds", Map.of(JmapInvocation.creationReference("new"), true)))), "l");
        var request = new JmapRequest(List.of(), List.of(independent, query, get, create, link), null);
        assertEquals(List.of(List.of(independent), List.of(query, get), List.of(create, link)),
                request.partition(session).stream().map(JmapRequest::methodCalls).toList());
    }

    /** Checks that an oversized reference chain is rejected before the first request is sent. */
    @Tag("NETWORK-01")
    @Test
    void excessiveReferenceChainIsRejectedBeforeSendingAnyRequest() {
        URI origin = URI.create("http://127.0.0.1:1");
        var first = new JmapInvocation("Thing/query", Map.of(), "1");
        var middle = new JmapInvocation("Core/echo", Map.of(), "2");
        var last = new JmapInvocation("Thing/get", Map.of("#ids",
                JmapInvocation.resultReference("1", "Thing/query", "/ids")), "3");
        var request = new JmapRequest(List.of(), List.of(first, middle, last), null);
        var session = session(origin, 2);
        var failure = assertThrows(IllegalArgumentException.class, () -> request.partition(session));
        assertTrue(failure.getMessage().contains("maxCallsInRequest"));
        try (var client = new JmapClient(origin, Duration.ofSeconds(1), Map.of())) {
            assertThrows(IllegalArgumentException.class, () -> client.execute(session, request));
        }
    }

    /**
     * Distinguishes a structured JMAP problem document from an unstructured HTTP failure.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void distinguishesRequestProblemFromBareHttpFailure() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var body = new AtomicReference<>("{\"type\":\"urn:ietf:params:jmap:error:limit\",\"limit\":\"maxCallsInRequest\"}");
        server.createContext("/api", exchange -> {
            try (exchange) {
                byte[] bytes = body.get().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/problem+json; charset=utf-8");
                exchange.sendResponseHeaders(400, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        URI origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        var request = new JmapRequest(List.of(), List.of(), null);
        var session = session(origin, 2);
        try (var client = new JmapClient(origin, Duration.ofSeconds(2), Map.of())) {
            var failure = assertThrows(java.util.concurrent.CompletionException.class,
                    () -> client.execute(session, request).join()).getCause();
            var problem = assertInstanceOf(JmapRequestException.class, failure);
            assertEquals("urn:ietf:params:jmap:error:limit", problem.type());
            assertEquals("maxCallsInRequest", problem.properties().get("limit"));
            assertEquals(400, problem.status());
            body.set("non-JSON gateway response");
            var gateway = assertThrows(java.util.concurrent.CompletionException.class,
                    () -> client.execute(session, request).join()).getCause();
            assertInstanceOf(JmapHttpException.class, gateway);
        } finally {
            server.stop(0);
        }
    }

    /** Checks that a seeded creation ID stays in the batch containing every possible local producer. */
    @Test
    void seededCreationReferenceStaysWithAllPossibleInRequestProducers() {
        var first = new JmapInvocation("Thing/set", Map.of("create", Map.of("tmp", Map.of())), "1");
        var second = new JmapInvocation("Thing/set", Map.of("create", Map.of("tmp", Map.of())), "2");
        var use = new JmapInvocation("Another/get", Map.of("ids", List.of("#tmp")), "3");
        var preceding = new JmapInvocation("Core/echo", Map.of(), "0");
        var request = new JmapRequest(List.of(), List.of(preceding, first, second, use), Map.of("tmp", "old"));
        assertEquals(List.of(List.of(preceding), List.of(first, second, use)), request.partition(
                session(URI.create("https://example.org"), 3)).stream().map(JmapRequest::methodCalls).toList());
        assertThrows(IllegalArgumentException.class, () -> request.partition(session(URI.create("https://example.org"), 2)));
    }

    /** Exercises a result-referenced creation map that replaces an initially supplied ID. */
    @Test
    void dynamicallyResolvedCreationMapsCanOverrideASeed() {
        var echo = new JmapInvocation("Core/echo", Map.of("obj", Map.of("m", Map.of("name", "New"))), "1");
        var reference = JmapInvocation.resultReference("1", "Core/echo", "/obj");
        var child = new JmapInvocation("Mailbox/set", Map.of("create", Map.of("child", Map.of("parentId", "#m"))), "3");
        var unrelated = new JmapInvocation("Core/echo", Map.of(), "0");
        URI origin = URI.create("https://example.org");
        for (var entry : Map.of("Mailbox/set", "#create", "Email/import", "#emails").entrySet()) {
            var dynamic = new JmapInvocation(entry.getKey(), Map.of(entry.getValue(), reference), "2");
            var request = new JmapRequest(List.of(), List.of(unrelated, echo, dynamic, child), Map.of("m", "old"));
            assertThrows(IllegalArgumentException.class, () -> request.partition(session(origin, 2)));
            assertEquals(List.of(List.of(unrelated), List.of(echo, dynamic, child)),
                    request.partition(session(origin, 3)).stream().map(JmapRequest::methodCalls).toList());
        }
    }

    /** Checks that a dynamic creation map can overlap producer IDs on either side of the call. */
    @Test
    void dynamicallyResolvedCreationMapsMayRepeatEarlierAndLaterCreationIds() {
        var first = new JmapInvocation("Mailbox/set", Map.of("create", Map.of("m", Map.of("name", "First"))), "0");
        var echo = new JmapInvocation("Core/echo", Map.of("obj", Map.of("m", Map.of("name", "New"))), "1");
        var dynamic = new JmapInvocation("Mailbox/set", Map.of("#create",
                JmapInvocation.resultReference("1", "Core/echo", "/obj")), "2");
        var last = new JmapInvocation("Mailbox/set", Map.of("create", Map.of("m", Map.of("name", "Last"))), "3");
        var limit = session(URI.create("https://example.org"), 2);
        assertThrows(IllegalArgumentException.class,
                () -> new JmapRequest(List.of(), List.of(first, echo, dynamic), null).partition(limit));
        assertThrows(IllegalArgumentException.class,
                () -> new JmapRequest(List.of(), List.of(echo, dynamic, last), null).partition(limit));
    }

    /** Checks that a result-referenced argument can consume an earlier creation. */
    @Test
    void dynamicallySuppliedIdArgumentsCanConsumeAnEarlierCreation() {
        var create = new JmapInvocation("Mailbox/set", Map.of("create", Map.of("m", Map.of("name", "New"))), "0");
        var echo = new JmapInvocation("Core/echo", Map.of("ids", List.of("#m")), "1");
        var use = new JmapInvocation("Mailbox/get", Map.of("#ids",
                JmapInvocation.resultReference("1", "Core/echo", "/ids")), "2");
        var request = new JmapRequest(List.of(), List.of(create, echo, use), Map.of("m", "old"));
        assertThrows(IllegalArgumentException.class,
                () -> request.partition(session(URI.create("https://example.org"), 2)));
    }

    /**
     * Checks that Core/echo payloads containing hash strings or create keys leave batch planning unchanged.
     */
    @Test
    void echoTreatsNestedHashStringsAndCreateMembersAsPayload() {
        var first = new JmapInvocation("Core/echo", Map.of("create", Map.of("tmp", 42)), "1");
        var second = new JmapInvocation("Core/echo", Map.of("color", "#ff00ff"), "2");
        var last = new JmapInvocation("Core/echo", Map.of("any", Map.of("#tmp", "#ff00ff")), "3");
        var request = new JmapRequest(List.of(), List.of(first, second, last), null);
        var session = session(URI.create("https://example.org"), 2);
        assertEquals(List.of(List.of(first, second), List.of(last)),
                request.partition(session).stream().map(JmapRequest::methodCalls).toList());

        var consumer = new JmapInvocation("Thing/get", Map.of("ids", List.of("#tmp")), "4");
        var seeded = new JmapRequest(List.of(), List.of(first, second, consumer), Map.of("tmp", "old"));
        assertEquals(List.of(List.of(first, second), List.of(consumer)),
                seeded.partition(session).stream().map(JmapRequest::methodCalls).toList());
    }

    /** Checks request-size boundaries using actual UTF-8 octets. */
    @Test
    void exactUtf8SizeIsAcceptedAndOneByteLessIsRejected() {
        String wire = "{\"using\":[\"urn:ietf:params:jmap:core\"],\"methodCalls\":[[\"Core/echo\",{\"text\":\"雪\"},\"x\"]]}";
        int size = wire.getBytes(StandardCharsets.UTF_8).length;
        var request = new JmapRequest(List.of(), List.of(new JmapInvocation("Core/echo", Map.of("text", "雪"), "x")), null);
        URI origin = URI.create("https://example.org");
        assertEquals(List.of(request), request.partition(session(origin, Map.of("maxSizeRequest", size))));
        var failure = assertThrows(IllegalArgumentException.class,
                () -> request.partition(session(origin, Map.of("maxSizeRequest", size - 1))));
        assertTrue(failure.getMessage().contains("maxSizeRequest"));
    }

    /** Keeps nested and overlapping reference ranges in each contiguous envelope. */
    @Tag("NETWORK-13")
    @Test
    void preservesNestedAndOverlappingDependencyRanges() {
        assertEquals(1, BatchIntervals.groupStart(new int[] {0, 1, 2, 2, 1}, 5));

        var preceding = new JmapInvocation("Core/echo", Map.of(), "0");
        var firstProducer = new JmapInvocation("Thing/query", Map.of(), "a");
        var secondProducer = new JmapInvocation("Thing/query", Map.of(), "b");
        var firstConsumer = new JmapInvocation("Thing/get", Map.of("#ids",
                JmapInvocation.resultReference("a", "Thing/query", "/ids")), "c");
        var secondConsumer = new JmapInvocation("Thing/get", Map.of("#ids",
                JmapInvocation.resultReference("b", "Thing/query", "/ids")), "d");
        var last = new JmapInvocation("Core/echo", Map.of(), "5");
        var request = new JmapRequest(List.of(),
                List.of(preceding, firstProducer, secondProducer, firstConsumer, secondConsumer, last), null);
        URI origin = URI.create("https://example.org");
        assertEquals(List.of(List.of(preceding), List.of(firstProducer, secondProducer, firstConsumer, secondConsumer),
                List.of(last)), request.partition(session(origin, 4)).stream().map(JmapRequest::methodCalls).toList());
        assertThrows(IllegalArgumentException.class, () -> request.partition(session(origin, 3)));
    }

    /**
     * Creates a session advertising the batch limits under test.
     * @param origin origin of the fixture or remote endpoint
     * @param limit advertised limit under test
     * @return session bound to the loopback API
     */
    private static JmapSession session(URI origin, int limit) {
        return session(origin, Map.of("maxCallsInRequest", limit));
    }

    /**
     * Creates a session advertising the batch limits under test.
     * @param origin origin of the fixture or remote endpoint
     * @param limits capability limits to enforce
     * @return session bound to the loopback API
     */
    private static JmapSession session(URI origin, Map<String, Object> limits) {
        String endpoint = origin.toString();
        return new JmapSession("test", "S", origin.resolve("/api"), endpoint, endpoint, endpoint,
                Map.of(JmapSession.CORE, limits), Map.of(), Map.of());
    }
}
