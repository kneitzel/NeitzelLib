package de.neitzel.net.jmap;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class JmapBatchTest {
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

    private static JmapSession session(URI origin, int limit) {
        String endpoint = origin.toString();
        return new JmapSession("test", "S", origin.resolve("/api"), endpoint, endpoint, endpoint,
                Map.of(JmapSession.CORE, Map.of("maxCallsInRequest", limit)), Map.of(), Map.of());
    }
}
