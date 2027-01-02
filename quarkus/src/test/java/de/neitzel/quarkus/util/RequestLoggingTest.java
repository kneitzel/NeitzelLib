package de.neitzel.quarkus.util;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.vertx.core.MultiMap;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.ext.web.RoutingContext;
import jakarta.ws.rs.client.ClientRequestContext;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.UriInfo;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

/** Checks what the route and REST request filters publish to the test logger. */
@Isolated
final class RequestLoggingTest {

    /** Creates the test suite. */
    RequestLoggingTest() {
    }

    /** Logs names and paths while omitting request values and continuing the route. */
    @Tag("HTTP-01")
    @Tag("HTTP-02")
    @Tag("HTTP-03")
    @Test
    void logsOnlyRequestMetadataAndContinuesTheRoute() {
        var server = mock(ContainerRequestContext.class);
        var uriInfo = mock(UriInfo.class);
        when(server.getMethod()).thenReturn("GET");
        when(server.getUriInfo()).thenReturn(uriInfo);
        when(uriInfo.getRequestUri()).thenReturn(
                URI.create("https://example.invalid/in%20bound?hidden-inbound-key=hidden-inbound-query"));
        var inbound = new MultivaluedHashMap<String, String>();
        inbound.add("X-Inbound", "hidden-inbound");
        when(server.getHeaders()).thenReturn(inbound);

        var client = mock(ClientRequestContext.class);
        when(client.getMethod()).thenReturn("POST");
        when(client.getUri()).thenReturn(
                URI.create("https://example.invalid/out%20bound?hidden-outbound-key=hidden-outbound-query"));
        var outbound = new MultivaluedHashMap<String, Object>();
        outbound.add("X-Outbound", "hidden-outbound");
        when(client.getHeaders()).thenReturn(outbound);

        var route = mock(RoutingContext.class);
        var request = mock(HttpServerRequest.class);
        when(route.request()).thenReturn(request);
        when(request.method()).thenReturn(HttpMethod.PUT);
        when(request.path()).thenReturn("/route");
        when(request.uri()).thenReturn("/route?hidden-route-key=hidden-route-query");
        when(request.query()).thenReturn("hidden-route-key=hidden-route-query");
        when(request.headers()).thenReturn(MultiMap.caseInsensitiveMultiMap().add("X-Route", "hidden-route"));
        var emptyRoute = mock(RoutingContext.class);
        var emptyRequest = mock(HttpServerRequest.class);
        when(emptyRoute.request()).thenReturn(emptyRequest);
        when(emptyRequest.method()).thenReturn(HttpMethod.DELETE);
        when(emptyRequest.path()).thenReturn("/empty");
        when(emptyRequest.headers()).thenReturn(MultiMap.caseInsensitiveMultiMap());

        var previous = System.err;
        var captured = new ByteArrayOutputStream();
        try (var destination = new PrintStream(captured, true, StandardCharsets.UTF_8)) {
            System.setErr(destination);
            new IncomingRequestFilter().filter(server);
            new LoggingRequestFilter().filter(client);
            new GlobalRouteLogging().logAll(route);
            new GlobalRouteLogging().logAll(emptyRoute);
        } finally {
            System.setErr(previous);
        }
        String log = captured.toString(StandardCharsets.UTF_8);
        for (String expected : new String[] {"GET /in%20bound", "POST /out%20bound", "PUT /route",
                "DELETE /empty", "X-Inbound", "X-Outbound", "X-Route"}) {
            assertTrue(log.contains(expected), log);
        }
        assertFalse(log.contains("hidden-"), log);
        verify(route).next();
        verify(emptyRoute).next();
    }
}
