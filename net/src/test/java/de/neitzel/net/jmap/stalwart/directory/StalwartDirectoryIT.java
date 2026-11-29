package de.neitzel.net.jmap.stalwart.directory;

import com.google.gson.JsonParser;
import de.neitzel.net.jmap.JmapClient;
import de.neitzel.net.jmap.core.JmapQuery;
import de.neitzel.net.jmap.core.JmapReadResult;
import de.neitzel.net.stalwart.http.StalwartAccess;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.*;

/** Read-only, explicitly selected qualification against the isolated Stalwart 1.2.1 fixture. */
@EnabledIfEnvironmentVariable(named = "STALWART_FX_FIXTURE", matches = ".+")
class StalwartDirectoryIT {
    /** Creates an isolated integration-test instance for JUnit. */
    StalwartDirectoryIT() {}

    /**
     * Reads the controlled Stalwart directory using the fixture's scoped credential.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test void readsDirectoryWithScopedCredential() throws Exception {
        Path path = Path.of(System.getenv("STALWART_FX_FIXTURE"));
        var config = JsonParser.parseString(Files.readString(path.resolve("profile.json"))).getAsJsonObject();
        var keys = JsonParser.parseString(Files.readString(path.resolve("desktop-keys.json"))).getAsJsonObject();
        var origin = URI.create(config.get("base_url").getAsString());
        assertEquals("https",origin.getScheme());
        assertEquals("127.0.0.1",origin.getHost());
        var trust = java.security.KeyStore.getInstance("PKCS12");
        try (var input = Files.newInputStream(Path.of(config.get("truststore_file").getAsString()))) {
            trust.load(input,config.get("truststore_password").getAsString().toCharArray());
        }
        var managers = javax.net.ssl.TrustManagerFactory.getInstance(javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm());
        managers.init(trust);
        var local = javax.net.ssl.SSLContext.getInstance("TLS");
        local.init(null,managers.getTrustManagers(),null);
        var original = javax.net.ssl.SSLContext.getDefault();
        javax.net.ssl.SSLContext.setDefault(local);
        Supplier<String> credential = () -> "Bearer " + keys.getAsJsonObject("directory").get("token").getAsString();
        try (var client = new JmapClient(origin,Duration.ofSeconds(8),Map.of(origin,credential));
             var access = new StalwartAccess(origin,Duration.ofSeconds(8),credential)) {
            var session = client.discover().join();
            var schema = access.schema().join();
            var directory = new StalwartDirectory(client,session,session.primaryAccounts().get("urn:stalwart:jmap"),schema);
            String validId = directory.domains().query(new JmapQuery(32)).result().toCompletableFuture().join().ids().getFirst();
            for (var collection : List.of(directory.domains(),directory.accounts(),directory.mailingLists(),directory.dkimSignatures())) {
                var ids = collection.query(new JmapQuery(32)).result().toCompletableFuture().join();
                assertEquals(JmapReadResult.Status.COMPLETE,ids.status());
                boolean empty = ids.ids().isEmpty();
                var items = collection.get(empty ? List.of(validId) : ids.ids()).result().toCompletableFuture().join();
                assertEquals(JmapReadResult.Status.COMPLETE,items.status());
                assertEquals(empty ? List.of(validId) : List.of(),items.notFound());
                assertEquals(ids.ids().size(),items.objects().size());
                if (collection == directory.accounts() || collection == directory.domains()) assertFalse(items.objects().isEmpty());
            }
        } finally {
            javax.net.ssl.SSLContext.setDefault(original);
        }
    }
}
