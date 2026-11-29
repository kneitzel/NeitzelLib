package de.neitzel.net.jmap.stalwart.management;

import de.neitzel.net.jmap.JmapClient;
import de.neitzel.net.jmap.core.JmapQuery;
import de.neitzel.net.jmap.core.JmapReadResult;
import de.neitzel.net.stalwart.http.StalwartAccess;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.time.Duration;
import java.util.Map;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Explicitly invoked test for a controlled Stalwart installation with two read-only profiles. */
class ControlledManagementIT {
    /** Creates an isolated integration-test instance for JUnit. */
    ControlledManagementIT() {}

    /**
     * Compares queue-only and directory permissions against the same controlled Stalwart server.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test void comparesQueueOnlyAndDirectoryProfilesOnTheSameServer() throws Exception {
        var original = SSLContext.getDefault();
        try {
            String ca = System.getenv("STALWART_TEST_CA");
            if (ca != null) {
                var keys = KeyStore.getInstance(KeyStore.getDefaultType());
                keys.load(null, null);
                try (var in = Files.newInputStream(Path.of(ca))) {
                    keys.setCertificateEntry("test-ca", CertificateFactory.getInstance("X.509").generateCertificate(in));
                }
                var managers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
                managers.init(keys);
                var trusted = SSLContext.getInstance("TLS");
                trusted.init(null, managers.getTrustManagers(), null);
                SSLContext.setDefault(trusted);
            }
            var origin = URI.create(System.getenv("STALWART_TEST_ORIGIN"));
            for (boolean directory : new boolean[]{false, true}) {
                String key = System.getenv(directory ? "STALWART_TEST_DIRECTORY_KEY" : "STALWART_TEST_QUEUE_KEY");
                assertTrue(key != null && !key.isBlank(), "Missing controlled profile credential");
                var timeout = Duration.ofSeconds(15);
                try (var client = new JmapClient(origin, timeout, Map.of(origin, () -> "Bearer " + key));
                     var access = new StalwartAccess(origin, timeout, () -> "Bearer " + key)) {
                    var session = client.discover().join();
                    var cap = "urn:stalwart:jmap";
                    var selected = new StalwartManagement(client, session, session.primaryAccounts().get(cap));
                    var schema = access.schema().join();
                    var account = access.account().join();
                    var queue = selected.queryQueue(new JmapQuery(16)).result().toCompletableFuture().join();
                    assertEquals(JmapReadResult.Status.COMPLETE, queue.status());
                    var queued = selected.queue(queue.values()).result().toCompletableFuture().join();
                    assertEquals(JmapReadResult.Status.COMPLETE, queued.status());
                    var settings = selected.settings().result().toCompletableFuture().join();
                    var tasks = selected.queryTasks(new JmapQuery(16)).result().toCompletableFuture().join();
                    if (directory) {
                        assertEquals(JmapReadResult.Status.COMPLETE, settings.status());
                        assertNotNull(settings.values().getFirst().defaultDomainId());
                        assertEquals(JmapReadResult.Status.COMPLETE, tasks.status());
                        assertEquals(JmapReadResult.Status.COMPLETE,
                                selected.tasks(tasks.values()).result().toCompletableFuture().join().status());
                    } else {
                        assertEquals("forbidden", settings.errorType());
                        assertEquals("forbidden", tasks.errorType());
                    }
                    System.out.printf("directory=%s edition=%s schema=%s queue=%d tasks=%d%n",
                            directory, account.edition(), schema.hash(), queue.values().size(), tasks.values().size());
                }
            }
        } finally { SSLContext.setDefault(original); }
    }
}
