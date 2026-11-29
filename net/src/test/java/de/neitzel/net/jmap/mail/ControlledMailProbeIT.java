package de.neitzel.net.jmap.mail;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import de.neitzel.net.jmap.JmapClient;
import de.neitzel.net.jmap.submission.SubmissionAccount;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

/** Explicit application integration test against the private Stalwart 1.2.1 loopback fixture. */
class ControlledMailProbeIT {
    /** Creates an isolated integration-test instance for JUnit. */
    ControlledMailProbeIT() {}

    /**
     * Verifies submission by the sender and independent mailbox receipt in a controlled recipient account.
     * @throws Exception if fixture setup, the exchange or teardown fails
     */
    @Test
    void verifySubmissionAndReceiptInSeparateInternalAccounts() throws Exception {
        Path dir = Path.of(System.getenv("STALWART_FX_FIXTURE"));
        JsonObject p =
                JsonParser.parseString(Files.readString(dir.resolve("profile.json")))
                        .getAsJsonObject();
        URI origin = URI.create(p.get("base_url").getAsString());
        assertEquals("https", origin.getScheme());
        assertEquals("127.0.0.1", origin.getHost());
        String from = p.get("sender").getAsString();
        String to = p.get("receiver").getAsString();
        assertNotEquals(from, to);
        assertTrue(from.endsWith("@" + p.get("domain").getAsString()));
        assertTrue(to.endsWith("@" + p.get("domain").getAsString()));
        var original = SSLContext.getDefault();
        var store = KeyStore.getInstance("PKCS12");
        try (var input = Files.newInputStream(Path.of(p.get("truststore_file").getAsString()))) {
            store.load(input, p.get("truststore_password").getAsString().toCharArray());
        }
        var trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trust.init(store);
        var ssl = SSLContext.getInstance("TLS");
        ssl.init(null, trust.getTrustManagers(), null);
        SSLContext.setDefault(ssl);
        try (var sending = client(origin, from, p.get("sender_password").getAsString());
                var receiving = client(origin, to, p.get("receiver_password").getAsString())) {
            var source = sending.discover().join();
            var target = receiving.discover().join();
            var sender =
                    new MailAccount(
                            sending, source, source.primaryAccounts().get(MailAccount.CAPABILITY));
            var receiver =
                    new MailAccount(
                            receiving,
                            target,
                            target.primaryAccounts().get(MailAccount.CAPABILITY));
            var submissions = new SubmissionAccount(sender);
            var identity = submissions.identityByEmail(from).join().orElseThrow();
            var drafts = sender.mailboxByRole("drafts").join().orElseThrow();
            var inbox = receiver.mailboxByRole("inbox").join().orElseThrow();
            var probe = sender.createProbe(drafts, from, to).join();
            try {
                var accepted = submissions.submit(identity, probe).join();
                assertTrue(accepted.id().isPresent(), "Submission was declined");
                try {
                    var deadline = Instant.now().plusSeconds(30);
                    List<ProbeEmail> receipts;
                    do {
                        receipts = receiver.findReceived(inbox, probe).join();
                        if (!receipts.isEmpty() || !Instant.now().isBefore(deadline)) break;
                        Thread.sleep(300);
                    } while (true);
                    try {
                        assertEquals(1, receipts.size(), "Expected one verified internal receipt");
                        assertEquals(probe.messageId(), receipts.getFirst().messageId());
                    } finally {
                        for (var receipt : receipts)
                            assertEquals(
                                    List.of(receipt.id()), receipt.destroy().join().destroyed());
                    }
                } finally {
                    var removed = accepted.destroy().join();
                    var ownId = accepted.id().orElseThrow();
                    assertTrue(
                            removed.destroyed().contains(ownId)
                                    || removed.notDestroyed().containsKey(ownId));
                }
            } finally {
                assertEquals(List.of(probe.id()), probe.destroy().join().destroyed());
            }
        } finally {
            SSLContext.setDefault(original);
        }
    }

    /**
     * Creates a client authorized for the specified fixture account.
     * @param origin origin of the fixture or remote endpoint
     * @param user fixture account username
     * @param password fixture account password
     * @return origin-scoped JMAP client
     */
    private static JmapClient client(URI origin, String user, String password) {
        String basic =
                Base64.getEncoder()
                        .encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
        return new JmapClient(
                origin, Duration.ofSeconds(10), Map.of(origin, () -> "Basic " + basic));
    }
}
