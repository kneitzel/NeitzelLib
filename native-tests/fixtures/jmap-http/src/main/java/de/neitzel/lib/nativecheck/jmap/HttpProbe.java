package de.neitzel.lib.nativecheck.jmap;

import de.neitzel.net.jmap.JmapClient;
import de.neitzel.net.jmap.JmapHttpException;
import de.neitzel.net.jmap.JmapInvocation;
import de.neitzel.net.jmap.JmapRequest;
import de.neitzel.net.jmap.JmapRequestException;
import de.neitzel.net.jmap.JmapSession;
import de.neitzel.net.jmap.core.JmapReadResult;
import de.neitzel.net.jmap.stalwart.directory.StalwartDirectory;
import de.neitzel.net.jmap.stalwart.management.StalwartManagement;
import de.neitzel.net.stalwart.http.StalwartAccess;
import de.neitzel.net.stalwart.http.StalwartHttpException;
import de.neitzel.net.stalwart.http.StalwartSchema;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.cert.CertPathBuilderException;
import java.security.cert.CertificateException;
import java.time.Duration;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.net.ssl.SSLHandshakeException;

/** Checks the real net client against a separate HTTP(S) process. */
public final class HttpProbe {
    /** Timeout shared by the test consumers. */
    private static final Duration TIMEOUT = Duration.ofSeconds(8);
    /** Test management account advertised by the fixture Session. */
    private static final String ACCOUNT = "fixture-account";
    /** Stalwart's JMAP extensions capability. */
    private static final String STALWART = "urn:stalwart:jmap";
    /** Credential accepted only by the primary loopback listener. */
    private static final String MAIN_AUTH = "Bearer primary-fixture";
    /** Credential accepted only by the secondary loopback listener. */
    private static final String PEER_AUTH = "Bearer peer-fixture";

    /** Prevents construction of the command-line entry point. */
    private HttpProbe() {}

    /**
     * Runs the positive HTTP contract or the negative certificate case.
     *
     * @param args action, primary and peer origins, and PKCS12 truststore path or a dash for HTTP
     * @throws IOException if a test file or the fixture control channel cannot be used
     */
    public static void main(String[] args) throws IOException {
        var origin = URI.create(args[1]);
        var peer = URI.create(args[2]);
        if (!"-".equals(args[3])) {
            System.setProperty("javax.net.ssl.trustStore", args[3]);
            System.setProperty("javax.net.ssl.trustStoreType", "PKCS12");
            System.setProperty("javax.net.ssl.trustStorePassword", "fixture-store");
        }
        try (var client = new JmapClient(origin, TIMEOUT, Map.of(origin, () -> MAIN_AUTH));
                var access = new StalwartAccess(origin, TIMEOUT, () -> MAIN_AUTH)) {
            switch (args[0]) {
                case "reject" -> {
                    certificateFailure(client::discover, CertPathBuilderException.class::isInstance);
                    certificateFailure(access::account, CertPathBuilderException.class::isInstance);
                    System.out.println("TLS_REJECTED");
                }
                case "reject-identity" -> {
                    certificateFailure(client::discover, HttpProbe::identityMismatch);
                    certificateFailure(access::account, HttpProbe::identityMismatch);
                    System.out.println("TLS_IDENTITY_REJECTED");
                }
                case "check" -> {
                    var session = checkJmap(origin, peer, client);
                    checkBlob(client, session);
                    checkRegistry(client, session, access);
                    System.out.println("HTTP_CONTRACT_OK");
                }
                default -> throw new IllegalArgumentException("Unknown action: " + args[0]);
            }
        }
    }

    /**
     * Checks session discovery, authentication across origins and method/request errors.
     *
     * @param origin primary loopback origin
     * @param peer separate origin on a different loopback port
     * @param client client with a credential only for the primary origin
     * @return the discovered Session for the primary origin
     */
    private static JmapSession checkJmap(URI origin, URI peer, JmapClient client) {
        var session = client.discover().join();
        require("fixture-user".equals(session.username())
                && origin.resolve("/jmap").equals(session.apiUrl())
                && ACCOUNT.equals(session.primaryAccounts().get(STALWART)), "Invalid discovery result");

        var unauthorized = failure(JmapHttpException.class,
                () -> client.openSession(origin.resolve("/cross-session")));
        require(unauthorized.status() == 401 && "JMAP HTTP status 401".equals(unauthorized.getMessage()),
                "Cross-origin Session did not require the recipient's credential");
        try (var scoped = new JmapClient(origin, TIMEOUT, Map.of(origin, () -> MAIN_AUTH, peer, () -> PEER_AUTH))) {
            require("peer-user".equals(scoped.openSession(origin.resolve("/cross-session")).join().username()),
                    "Recipient did not accept its own scoped credential");
        }
        var invalid = failure(IOException.class, () -> client.openSession(origin.resolve("/bad-session")));
        require("Invalid JMAP Session document".equals(invalid.getMessage()), "Malformed discovery was not classified");
        var loop = failure(IOException.class, () -> client.openSession(origin.resolve("/redirect-loop")));
        require("Too many Session redirects".equals(loop.getMessage()), "Unbounded Session redirects");

        var request = new JmapRequest(List.of(JmapSession.CORE), List.of(
                new JmapInvocation("Core/echo", Map.of("message", "Grüße", "count", 7), "ok"),
                new JmapInvocation("Fixture/unknown", Map.of(), "missing")), null);
        var response = client.execute(session, request).join();
        var calls = response.methodResponses();
        require(calls.size() == 2 && "Core/echo".equals(calls.getFirst().name())
                && "ok".equals(calls.getFirst().callId())
                && "Grüße".equals(calls.getFirst().arguments().get("message"))
                && calls.getFirst().arguments().get("count") instanceof Number count && count.intValue() == 7,
                "Invalid JMAP success result");
        require("error".equals(calls.getLast().name()) && "missing".equals(calls.getLast().callId())
                && "unknownMethod".equals(calls.getLast().arguments().get("type")), "Invalid method error result");

        var reject = new JmapRequest(List.of(JmapSession.CORE),
                List.of(new JmapInvocation("Core/echo", Map.of("reject", true), "request-rejected")), null);
        var problem = failure(JmapRequestException.class, () -> client.execute(session, reject));
        require(problem.status() == 400 && "urn:ietf:params:jmap:error:limit".equals(problem.type())
                && "maxCallsInRequest".equals(problem.properties().get("limit"))
                && "JMAP request rejected with HTTP status 400".equals(problem.getMessage()),
                "Invalid request-level problem");
        return session;
    }

    /**
     * Uploads and downloads binary bytes through the discovered endpoint templates.
     *
     * @param client client authenticated to the Session origin
     * @param session discovered upload and download URLs
     * @throws IOException if the local blob files cannot be written or read
     */
    private static void checkBlob(JmapClient client, JmapSession session) throws IOException {
        var input = Path.of("upload.bin");
        var output = Path.of("download.bin");
        byte[] expected = HexFormat.of().parseHex("00ff0d0a6a6d6170");
        Files.write(input, expected);
        Files.writeString(output, "previous destination");
        String type = "application/octet-stream";
        var blob = client.upload(session, ACCOUNT, type, input).join();
        require(ACCOUNT.equals(blob.accountId()) && "fixture-blob".equals(blob.blobId())
                && type.equals(blob.type()) && blob.size() == expected.length, "Invalid blob metadata");
        var downloaded = client.download(session, ACCOUNT, blob.blobId(), type, "Dok ö/?.bin", output).join();
        require(blob.equals(downloaded) && Arrays.equals(expected, Files.readAllBytes(output)),
                "Invalid downloaded bytes or metadata");
    }

    /**
     * Checks management metadata and reads that depend on the fetched schema.
     *
     * @param client authenticated JMAP client
     * @param session discovered management account Session
     * @param access administrative HTTP adapter for the same origin
     * @throws IOException if the fixture does not signal a requested server state change
     */
    private static void checkRegistry(JmapClient client, JmapSession session, StalwartAccess access)
            throws IOException {
        var account = access.account().join();
        require(Set.of("sysDomainGet", "sysSystemSettingsGet").equals(account.permissions())
                && "community".equals(account.edition()) && "de".equals(account.locale()),
                "Invalid Stalwart account metadata");
        var settings = new StalwartManagement(client, session, ACCOUNT).settings().result().toCompletableFuture().join();
        require(settings.status() == JmapReadResult.Status.COMPLETE
                && "domain-a".equals(settings.values().getFirst().defaultDomainId()), "Invalid settings singleton");

        var current = access.schema().join();
        require(!current.qualifiedForWrites() && current == access.schema().join(), "Invalid schema cache behavior");
        checkDomain(client, session, current, true, "modern");
        advance("SCHEMA_ONE_CHECKED");
        var legacy = access.schema().join();
        require(!legacy.qualifiedForWrites() && !current.hash().equals(legacy.hash()), "Stale schema cache");
        checkDomain(client, session, legacy, false, "legacy");

        advance("SCHEMA_TWO_CHECKED");
        var digest = failure(IOException.class, access::schema);
        require("Unexpected schema digest".equals(digest.getMessage()), "Unverified schema was accepted");
        advance("BAD_DIGEST_CHECKED");
        var redirect = failure(IOException.class, access::schema);
        require("Untrusted schema location".equals(redirect.getMessage()), "Foreign schema redirect was accepted");
        advance("BAD_REDIRECT_CHECKED");
        var denied = failure(StalwartHttpException.class, access::account);
        require(denied.status() == 401 && denied.requiresSignIn() && "Stalwart HTTP 401".equals(denied.getMessage()),
                "Invalid Stalwart authentication failure");
    }

    /**
     * Verifies an actual registry Get using the server-selected activation field.
     *
     * @param client JMAP client for the selected origin
     * @param session discovered Session advertising the registry capability
     * @param schema downloaded registry field definitions
     * @param enabled expected decoded activation state
     * @param name expected name for the selected runtime schema
     */
    private static void checkDomain(JmapClient client, JmapSession session, StalwartSchema schema,
                                    boolean enabled, String name) {
        var directory = new StalwartDirectory(client, session, ACCOUNT, schema);
        var read = directory.domains().get(List.of("domain-a")).result().toCompletableFuture().join();
        var domain = read.objects().get("domain-a");
        require(read.status() == JmapReadResult.Status.COMPLETE && domain != null
                && Boolean.valueOf(enabled).equals(domain.enabled()) && name.equals(domain.name()),
                "Schema-driven projection did not match the live directory");
    }

    /**
     * Lets the driver replace the server's runtime schema or response policy.
     *
     * @param marker label for the completed consumer phase
     * @throws IOException if the parent did not confirm the runtime change
     */
    private static void advance(String marker) throws IOException {
        System.out.println(marker);
        if (System.in.read() != '\n') throw new IOException("Missing schema update signal");
    }

    /**
     * Checks that an HTTP operation reports the expected TLS verification failure.
     *
     * @param operation asynchronous JMAP or Stalwart request
     * @param matches expected certificate-verification cause
     */
    private static void certificateFailure(Supplier<? extends CompletableFuture<?>> operation,
                                           Predicate<Throwable> matches) {
        var handshake = failure(SSLHandshakeException.class, operation);
        for (Throwable cause = handshake; cause != null; cause = cause.getCause()) {
            if (matches.test(cause)) return;
        }
        throw new IllegalStateException("Unexpected certificate verification failure", handshake);
    }

    /**
     * Recognizes HTTPS endpoint identification rejecting the IP address absent from the certificate.
     *
     * @param failure cause of the TLS handshake failure
     * @return whether the failure reports the missing IP subject alternative name
     */
    private static boolean identityMismatch(Throwable failure) {
        return failure instanceof CertificateException
                && failure.getMessage() != null
                && failure.getMessage().contains("No subject alternative names matching IP address 127.0.0.1");
    }

    /**
     * Requires an asynchronous operation to fail with the specified type.
     *
     * @param expected expected immediate cause
     * @param operation asynchronous operation to check
     * @param <T> expected failure type
     * @return captured error for further assertions
     */
    private static <T extends Throwable> T failure(Class<T> expected,
                                                    Supplier<? extends CompletableFuture<?>> operation) {
        try {
            operation.get().join();
        } catch (CompletionException failure) {
            if (expected.isInstance(failure.getCause())) return expected.cast(failure.getCause());
            throw failure;
        }
        throw new IllegalStateException("Expected " + expected.getSimpleName());
    }

    /**
     * Fails the probe when a public contract differs from the fixture.
     *
     * @param condition expected contract result
     * @param failure value-free diagnostic for a contract failure
     */
    private static void require(boolean condition, String failure) {
        if (!condition) throw new IllegalStateException(failure);
    }
}
