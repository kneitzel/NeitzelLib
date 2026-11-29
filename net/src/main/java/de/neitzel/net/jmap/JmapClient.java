package de.neitzel.net.jmap;

import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * Standard JMAP client for authenticated Session discovery and HTTP method calls.
 * Implements <a href="https://www.rfc-editor.org/rfc/rfc8620.html">RFC 8620 §§2–3</a>
 * for {@code urn:ietf:params:jmap:core}. A client owns its HTTP connections and
 * can serve concurrent calls. Returned futures may be cancelled. A deadline
 * completes them exceptionally with {@link TimeoutException}, unsuccessful HTTP
 * status with {@link JmapHttpException}, and I/O failure with {@link IOException}.
 * Cancelling a submitted operation cannot undo a server-side change.
 */
public final class JmapClient implements AutoCloseable {
    private final URI origin;
    private final long timeoutNanos;
    private final Map<URI, Supplier<String>> credentials;
    private final HttpClient http;

    /**
     * Configures the Java transport for one profile. Credential sources are
     * looked up by exact normalized origin, including the effective port. The
     * transport requests fresh Authorization header values when building each
     * request. An origin without a source is contacted anonymously. HTTPS is
     * required apart from numeric loopback HTTP endpoints for local use.
     *
     * @param serverOrigin scheme and authority used for well-known discovery
     * @param timeout positive deadline for each complete operation including redirects
     * @param credentialsByOrigin origin to thread-safe Authorization header supplier;
     *                            a null header value omits credentials for that request
     * @throws IllegalArgumentException for an invalid origin or deadline
     */
    public JmapClient(URI serverOrigin, Duration timeout, Map<URI, Supplier<String>> credentialsByOrigin) {
        this.origin = originKey(serverOrigin);
        if (!timeout.isPositive()) {
            throw new IllegalArgumentException("The request timeout must be positive");
        }
        try {
            this.timeoutNanos = timeout.toNanos();
        } catch (ArithmeticException overflow) {
            throw new IllegalArgumentException("Timeout exceeds supported range", overflow);
        }
        var sources = new LinkedHashMap<URI, Supplier<String>>();
        credentialsByOrigin.forEach((uri, supplier) -> {
            if (sources.putIfAbsent(originKey(uri), Objects.requireNonNull(supplier)) != null) {
                throw new IllegalArgumentException("Duplicate credential origin");
            }
        });
        this.credentials = Map.copyOf(sources);
        this.http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
    }

    /**
     * Obtains the Standard JMAP Session via {@code GET /.well-known/jmap}
     * (RFC 8620 §2.2). Redirected GET requests use the destination origin's credentials.
     * @return cancellable future for the authenticated Session resource
     */
    public CompletableFuture<JmapSession> discover() {
        return openSession(origin.resolve("/.well-known/jmap"));
    }

    /**
     * Opens a configured Standard JMAP Session URL (RFC 8620 §2).
     * @param url absolute Session URL, which can differ from the profile origin
     * @return cancellable future for the parsed resource, with malformed documents
     *         reported as an {@link IOException}
     * @throws IllegalArgumentException immediately if the URL is not a supported endpoint
     * @throws NullPointerException immediately if the URL is null
     */
    public CompletableFuture<JmapSession> openSession(URI url) {
        originOf(url);
        return async(() -> {
            URI target = url;
            for (int redirects = 0; redirects <= 5; redirects++) {
                var response = send(target, null);
                switch (response.statusCode()) {
                    case 301, 302, 303, 307, 308 -> {
                        var location = response.headers().firstValue("Location")
                                .orElseThrow(() -> new IOException("Missing Session redirect location"));
                        target = target.resolve(location);
                    }
                    default -> {
                        String body = body(response);
                        try {
                            return JmapSession.parse(body);
                        } catch (RuntimeException invalid) {
                            throw new IOException("Invalid JMAP Session document");
                        }
                    }
                }
            }
            throw new IOException("Too many Session redirects");
        });
    }

    /**
     * Calls one account-scoped Standard JMAP or extension method at the Session's
     * published {@code apiUrl} (RFC 8620 §§2–3). Adds {@code accountId} and
     * declares Core and the supplied capability in {@code using}. The selected
     * account must advertise this method capability in {@code accountCapabilities}.
     * Some servers omit it from the server-wide list. The response
     * is the complete wire envelope, including any method-level errors.
     *
     * @param session the Session whose endpoint and account capabilities apply
     * @param accountId ID from {@code accounts}
     * @param capability method's account capability URI
     * @param method wire method name such as {@code Mailbox/get}
     * @param arguments method arguments as JSON-compatible Java values, excluding {@code accountId}
     * @return cancellable future for the UTF-8 response envelope as JSON
     * @throws IllegalArgumentException if the capability or account is unavailable,
     *                                  or the arguments supply a second account ID
     */
    public CompletableFuture<String> callAccount(JmapSession session, String accountId, String capability,
                                                 String method, Map<String, ?> arguments) {
        var account = session.accounts().get(accountId);
        if (account == null || !account.capabilities().containsKey(capability)) {
            throw new IllegalArgumentException("Account or capability unavailable");
        }
        if (arguments.containsKey("accountId")) {
            throw new IllegalArgumentException("accountId must be supplied separately");
        }
        var args = new LinkedHashMap<String, Object>(arguments);
        args.put("accountId", accountId);
        var envelope = new LinkedHashMap<String, Object>();
        envelope.put("using", capability.equals(JmapSession.CORE)
                ? List.of(JmapSession.CORE) : List.of(JmapSession.CORE, capability));
        envelope.put("methodCalls", List.of(List.of(method, args, "0")));
        String json = new GsonBuilder().serializeNulls().create().toJson(envelope);
        return post(session.apiUrl(), json);
    }

    CompletableFuture<String> post(URI endpoint, String json) {
        return async(() -> body(send(endpoint, json)));
    }

    private HttpResponse<String> send(URI target, String body) throws IOException, InterruptedException {
        var builder = HttpRequest.newBuilder(target).header("Accept", "application/json");
        var supplier = credentials.get(originOf(target));
        if (supplier != null) {
            var header = supplier.get();
            if (header != null) builder.header("Authorization", header);
        }
        if (body != null) {
            builder.header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        }
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static String body(HttpResponse<String> response) throws IOException {
        if (response.statusCode() != 200) throw new JmapHttpException(response.statusCode());
        return response.body();
    }

    private <T> CompletableFuture<T> async(Callable<T> task) {
        var result = new CompletableFuture<T>();
        var worker = Thread.ofVirtual().unstarted(() -> {
            try {
                if (!result.isDone()) result.complete(task.call());
            } catch (Exception ex) {
                result.completeExceptionally(ex);
            }
        });
        result.whenComplete((value, failure) -> {
            if (failure != null && Thread.currentThread() != worker) worker.interrupt();
        });
        result.orTimeout(timeoutNanos, TimeUnit.NANOSECONDS);
        worker.start();
        return result;
    }

    private static URI originKey(URI uri) {
        URI origin = originOf(uri);
        if (!(uri.getPath().isEmpty() || "/".equals(uri.getPath())) || uri.getRawQuery() != null) {
            throw new IllegalArgumentException("Expected a server origin");
        }
        return origin;
    }

    static URI originOf(URI uri) {
        String host = uri.getHost();
        String scheme = uri.getScheme();
        if (host == null || uri.getPort() > 65535 || uri.getUserInfo() != null || uri.getFragment() != null
                || !("https".equalsIgnoreCase(scheme) || ("http".equalsIgnoreCase(scheme)
                && ("127.0.0.1".equals(host) || "[::1]".equals(host))))) {
            throw new IllegalArgumentException("Expected an HTTPS or loopback HTTP endpoint");
        }
        int port = uri.getPort();
        if (port == ("https".equalsIgnoreCase(scheme) ? 443 : 80)) port = -1;
        try {
            return new URI(scheme.toLowerCase(Locale.ROOT), null, host.toLowerCase(Locale.ROOT),
                    port, null, null, null);
        } catch (URISyntaxException invalid) {
            throw new IllegalArgumentException("Invalid endpoint authority");
        }
    }

    /** Closes this client's Java HTTP transport and interrupts outstanding HTTP exchanges. */
    @Override
    public void close() {
        http.shutdownNow();
        http.close();
    }
}
