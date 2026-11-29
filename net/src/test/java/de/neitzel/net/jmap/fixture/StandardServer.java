package de.neitzel.net.jmap.fixture;

import com.google.gson.*;
import com.sun.net.httpserver.*;

import de.neitzel.net.jmap.*;

import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;

/** Local standard-only test transport. Replies use real JMAP invocations and JSON serialization. */
public final class StandardServer implements AutoCloseable {
    /** Loopback HTTP listener owned by this fixture. */
    private final HttpServer server;
    /** Advertised endpoints, accounts and capabilities for the active binding. */
    public final JmapSession session;
    /** JMAP transport used for this account binding. */
    public final JmapClient client;
    /** Ordered wire requests recorded by the test server. */
    public final List<JsonObject> requests = new CopyOnWriteArrayList<>();
    /** Configurable method reply supplied by the test. */
    public volatile BiFunction<String, JsonObject, Map<String, ?>> reply;
    /** JSON codec for this wire format. */
    private static final Gson JSON = new GsonBuilder().serializeNulls().create();

    /**
     * Starts a loopback JMAP server with the supplied capabilities and a request recorder.
     * @param capabilities capability declarations advertised by the fixture
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    public StandardServer(Map<String, Map<String, Object>> capabilities) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        var global = new HashMap<String, Map<String, Object>>();
        capabilities.keySet().forEach(k -> global.put(k, Map.of()));
        global.put(JmapSession.CORE, Map.of());
        session =
                new JmapSession(
                        "user",
                        "s",
                        origin.resolve("/api"),
                        origin + "/download/{accountId}/{blobId}/{name}?type={type}",
                        origin + "/upload/{accountId}",
                        "",
                        global,
                        Map.of(
                                "a",
                                new JmapSession.Account("A", true, false, capabilities),
                                "b",
                                new JmapSession.Account("B", true, true, Map.of())),
                        Map.of());
        client = new JmapClient(origin, Duration.ofSeconds(4), Map.of());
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
                        requests.add(request);
                        var replies = new ArrayList<List<?>>();
                        for (var item : request.getAsJsonArray("methodCalls")) {
                            var call = item.getAsJsonArray();
                            var name = call.get(0).getAsString();
                            var result = reply.apply(name, call.get(1).getAsJsonObject());
                            replies.add(
                                    List.of(
                                            result.containsKey("type") ? "error" : name,
                                            result,
                                            call.get(2).getAsString()));
                        }
                        var body =
                                JSON.toJson(Map.of("sessionState", "s", "methodResponses", replies))
                                        .getBytes(StandardCharsets.UTF_8);
                        ex.sendResponseHeaders(200, body.length);
                        ex.getResponseBody().write(body);
                    }
                });
        server.start();
    }

    /**
     * Adds an HTTP upload/download endpoint to the same allowed origin.
     * @param path context path on the fixture server
     * @param handler callback serving transfers at this path
     */
    public void endpoint(String path, HttpHandler handler) {
        server.createContext(path, handler);
    }

    /** Closes the client and stops the fixture HTTP listener. */
    @Override
    public void close() {
        client.close();
        server.stop(0);
    }
}
