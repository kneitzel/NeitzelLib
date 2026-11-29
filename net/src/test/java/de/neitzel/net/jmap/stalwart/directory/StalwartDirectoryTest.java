package de.neitzel.net.jmap.stalwart.directory;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import de.neitzel.net.jmap.JmapClient;
import de.neitzel.net.jmap.JmapSession;
import de.neitzel.net.jmap.core.JmapQuery;
import de.neitzel.net.jmap.core.JmapReadResult;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Checks schema-qualified Stalwart directory reads and typed relationships. */
class StalwartDirectoryTest {
    /** Creates an isolated test instance for JUnit. */
    StalwartDirectoryTest() {}

    /** Method names observed by the loopback server in arrival order. */
    private final List<String> methods = new CopyOnWriteArrayList<>();
    /** Property lists actually requested by the directory reader. */
    private final List<JsonArray> projections = new CopyOnWriteArrayList<>();
    /** JMAP transport used for this account binding. */
    private JmapClient client;
    /** Directory reader bound to the fixture. */
    private StalwartDirectory directory;
    /** Loopback HTTP listener owned by this fixture. */
    private HttpServer server;
    /** Recorded registry dataset served by the loopback listener. */
    private JsonObject fixture;
    /** Whether the fixture rejects Query with a method error. */
    private boolean rejectQuery;
    /** Advertised endpoints, accounts and capabilities for the active binding. */
    private JmapSession session;

    /**
     * Starts a fresh loopback server for each test and binds the client to its endpoints.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @BeforeEach void start() throws Exception {
        try (var input = getClass().getResourceAsStream("/stalwart/directory-1.2.1.json")) {
            fixture = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api", ex -> {
            try (ex) {
                var call = JsonParser.parseReader(new InputStreamReader(ex.getRequestBody(), StandardCharsets.UTF_8))
                        .getAsJsonObject().getAsJsonArray("methodCalls").get(0).getAsJsonArray();
                String method = call.get(0).getAsString();
                methods.add(method);
                var args = call.get(1).getAsJsonObject();
                var rows = fixture.getAsJsonArray(method.substring(0,method.indexOf('/')));
                var data = new JsonObject();
                data.addProperty("accountId","a");
                if (method.endsWith("/query")) {
                    var ids = new JsonArray();
                    if (args.get("position").getAsInt() == 0) rows.forEach(r -> ids.add(r.getAsJsonObject().get("id")));
                    data.add("ids",ids);
                    data.add("position",args.get("position"));
                } else {
                    projections.add(args.getAsJsonArray("properties"));
                    var list = new JsonArray();
                    var missing = args.getAsJsonArray("ids").deepCopy();
                    for (var row : rows) {
                        if (missing.remove(row.getAsJsonObject().get("id"))) list.add(row);
                    }
                    data.add("list",list);
                    data.add("notFound",missing);
                }
                if (rejectQuery && method.endsWith("/query")) {
                    call.set(0, new com.google.gson.JsonPrimitive("error"));
                    data = new JsonObject();
                    data.addProperty("type","forbidden");
                    data.addProperty("description","LEAK-SENTINEL");
                    data.addProperty("x:diagnostics","LEAK-SENTINEL");
                }
                byte[] body = ("{\"sessionState\":\"s\",\"methodResponses\":[[" + call.get(0) + "," + data + "," + call.get(2) + "]]}")
                        .getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(200,body.length);
                ex.getResponseBody().write(body);
            }
        });
        server.start();
        var origin = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        client = new JmapClient(origin, Duration.ofSeconds(3), Map.of());
        session = new JmapSession("u","s",origin.resolve("/api"),"","","",Map.of(JmapSession.CORE,Map.of()),
                Map.of("a",new JmapSession.Account("read",true,false,Map.of("urn:stalwart:jmap",Map.of()))),Map.of());
        directory = new StalwartDirectory(client,session,"a");
    }

    /** Closes the fixture client and stops its loopback listener. */
    @AfterEach void stop() { server.stop(0); client.close(); }

    /** Checks that legacy activation spellings are selected only when published by the server schema. */
    @Test void selectsLegacyActivationFieldsOnlyWhenPublishedInSchema() {
        String legacy = """
                {"schemas":{"x:Domain":{"type":"single","schemaName":"x:Domain"},
                "x:Account":{"type":"multiple","variants":[{"name":"FutureMarker"},{"schemaName":"x:UserAccount"}]},
                "x:EmailAlias":{"type":"single","schemaName":"x:EmailAlias"}},
                "fields":{"x:Domain":{"properties":{"isEnabled":{},"name":{}}},
                "x:UserAccount":{"properties":{"aliases":{}}},"x:EmailAlias":{"properties":{"enabled":{}}}}}
                """;
        var domain = fixture.getAsJsonArray("x:Domain").get(0).getAsJsonObject();
        domain.add("isEnabled",domain.remove("enable"));
        var aliases = fixture.getAsJsonArray("x:Account").get(0).getAsJsonObject().getAsJsonObject("aliases");
        aliases.entrySet().forEach(entry -> {
            var alias = entry.getValue().getAsJsonObject();
            alias.add("enabled",alias.remove("enable"));
        });
        var old = new StalwartDirectory(client,session,"a",new RegistryProjection(legacy));
        assertFalse(old.domains().get(List.of("home")).result().toCompletableFuture().join().objects().get("home").enabled());
        assertEquals(List.of("id","name","isEnabled"),projections.getFirst().asList().stream()
                .map(e -> e.getAsString()).toList());
        assertFalse(old.accounts().get(List.of("user")).result().toCompletableFuture().join().objects().get("user")
                .aliases().get("7").enabled());
        assertNull(directory.domains().get(List.of("home")).result().toCompletableFuture().join().objects().get("home").enabled());
    }

    /** Checks that a directory query exposes only the safe classification of a method error. */
    @Test void queryExposesOnlySafeMethodErrorEvidence() {
        rejectQuery = true;
        DirectoryRead<String> query = directory.accounts().query(new JmapQuery(12));
        DirectoryResult<String> result = query.result().toCompletableFuture().join();
        assertEquals(JmapReadResult.Status.METHOD_ERROR,result.status());
        assertEquals("forbidden",result.errorType());
        assertTrue(result.objects().isEmpty());
        assertTrue(result.ids().isEmpty());
        assertFalse(result.toString().contains("LEAK-SENTINEL"));
    }

    /** Distinguishes an omitted collection from an explicitly empty one. */
    @Test void omittedCollectionFieldsRemainUnknownAndExplicitEmptiesRemainEmpty() {
        String unknown = """
                {"fields":{},"schemas":{}}
                """;
        var unknownFields = new StalwartDirectory(client,session,"a",new RegistryProjection(unknown));
        assertNull(unknownFields.domains().get(List.of("remote")).result().toCompletableFuture().join().objects().get("remote").aliases());
        assertNull(unknownFields.mailingLists().get(List.of("news")).result().toCompletableFuture().join().objects().get("news").recipients());
        var room = unknownFields.accounts().get(List.of("room")).result().toCompletableFuture().join().objects().get("room");
        assertNull(room.aliases());
        assertNull(room.delegates());
        assertNull(room.groups());
        assertEquals(Set.of(),directory.domains().get(List.of("remote")).result().toCompletableFuture().join().objects().get("remote").aliases());
        var receivedRoom = directory.accounts().get(List.of("room")).result().toCompletableFuture().join().objects().get("room");
        assertEquals(Map.of(),receivedRoom.aliases());
        assertNull(receivedRoom.groups());
    }

    /** Checks that a malformed timestamp diagnostic omits the supplied value. */
    @Test void invalidServerTimestampsProduceValueFreeDiagnostics() {
        var record = fixture.getAsJsonArray("x:DkimSignature").get(0).getAsJsonObject();
        record.addProperty("createdAt","LEAK-SENTINEL");
        var failure = assertThrows(java.util.concurrent.CompletionException.class,
                () -> directory.dkimSignatures().get(List.of("sig")).result().toCompletableFuture().join());
        assertEquals("Invalid directory field: createdAt",failure.getCause().getMessage());
        assertNull(failure.getCause().getCause());
    }

    /** Checks domain-specific DNS suggestions and distinguishes omitted from empty zone data. */
    @Test void readsOnlyTheSelectedPublicZoneAndPreservesAbsentOrEmptySuggestions() {
        var row = fixture.getAsJsonArray("x:Domain").get(0).getAsJsonObject();
        var id = row.get("id").getAsString();
        var zone = "example.test. IN MX 10 mx.example.test.";
        row.addProperty("dnsZoneFile", zone);
        assertEquals(zone, directory.domainZone(id).result().toCompletableFuture().join().objects().get(id).zoneFile());
        assertEquals(List.of("id", "name", "dnsZoneFile"), projections.getLast().asList().stream().map(com.google.gson.JsonElement::getAsString).toList());
        row.addProperty("dnsZoneFile", "");
        assertEquals("", directory.domainZone(id).result().toCompletableFuture().join().objects().get(id).zoneFile());
        row.remove("dnsZoneFile");
        assertNull(directory.domainZone(id).result().toCompletableFuture().join().objects().get(id).zoneFile());
        assertEquals(List.of("absent"), directory.domainZone("absent").result().toCompletableFuture().join().notFound());
    }

    /** Checks preservation of typed references when the directory includes multiple domains. */
    @Test void readsDirectoryAndPreservesTypedLinksAcrossDomains() {
        var domainIds = directory.domains().query(new JmapQuery(10)).result().toCompletableFuture().join().ids();
        var domains = directory.domains().get(domainIds).result().toCompletableFuture().join().objects();
        assertFalse(domains.get("home").enabled());
        assertTrue(domains.get("remote").enabled());
        assertEquals(Set.of("other.example"),domains.get("home").aliases());
        var fetched = directory.accounts().get(List.of("future","room","team","user","missing")).result().toCompletableFuture().join();
        assertEquals(JmapReadResult.Status.COMPLETE,fetched.status());
        assertEquals(List.of("missing"),fetched.notFound());
        var users = fetched.objects();
        assertEquals("FutureKind",users.get("future").variant());
        assertEquals("Resource",users.get("room").variant());
        assertEquals("room",users.get("room").kind());
        assertEquals(Set.of(new DirectoryReference("x:Account","user")),users.get("room").delegates());
        assertEquals("Group",users.get("team").variant());
        var user = users.get("user");
        assertEquals("alex@home.example",user.emailAddress());
        assertEquals(Set.of(new DirectoryReference("x:Account","team")),user.groups());
        var alias = user.aliases().get("7");
        assertEquals("7",alias.key());
        assertEquals(new DirectoryReference("x:Account","user"),alias.owner());
        assertEquals(new DirectoryReference("x:Domain","remote"),alias.domain());
        assertFalse(alias.enabled());
        var list = directory.mailingLists().get(List.of("news")).result().toCompletableFuture().join().objects().get("news");
        assertEquals(Set.of("outside@example.net"),list.recipients());
        assertEquals(new DirectoryReference("x:MailingList","news"),list.aliases().get("5").owner());
        var sig = directory.dkimSignatures().get(List.of("sig")).result().toCompletableFuture().join().objects().get("sig");
        assertEquals("Dkim2MlDsa44",sig.algorithm());
        assertEquals("s1",sig.selector());
        assertEquals("active",sig.stage());
        assertEquals(Instant.parse("2025-05-03T10:00:00Z"),sig.createdAt());
        assertEquals(Instant.parse("2026-12-01T12:00:00Z"),sig.nextTransitionAt());
        assertEquals(new DirectoryReference("x:Domain","home"),sig.domain());
        assertFalse(projections.toString().contains("credentials"));
        assertFalse(projections.toString().contains("privateKey"));
        assertFalse(List.of(users,sig,fetched).toString().contains("LEAK-SENTINEL"));
        assertFalse(methods.stream().anyMatch(m -> m.startsWith("x:EmailAlias")));
    }
}
