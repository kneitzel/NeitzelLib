package de.neitzel.net.jmap;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.nio.file.Path;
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
 * status with {@link JmapHttpException} or {@link JmapRequestException} for a
 * structured request rejection, and I/O failure with {@link IOException}.
 * Cancelling a submitted operation cannot undo a server-side change.
 */
public final class JmapClient implements AutoCloseable {
    /** Server origin used for endpoint discovery. */
    private final URI origin;
    /** Maximum elapsed time of a client operation in nanoseconds. */
    private final long timeoutNanos;
    /** Authorization suppliers keyed by normalized origin. */
    private final Map<URI, Supplier<String>> credentials;
    /** HTTP transport used for requests to the configured origin. */
    private final HttpClient http;
    /** Transfer coordinator sharing this client's credentials and transport. */
    private final BlobTransfer blobs;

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
        this.blobs = new BlobTransfer(http, this::authorized);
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
     *                                  the arguments supply a second account ID, or a Session limit is exceeded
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
        var request = new JmapRequest(List.of(capability), List.of(new JmapInvocation(method, args, "0")), null);
        checkLimits(session, request);
        return post(session.apiUrl(), request.json());
    }

    /**
     * Sends one Standard JMAP Core Request to {@code apiUrl} (RFC 8620 §§3.3–3.6,
     * {@code urn:ietf:params:jmap:core}). Each method and its arguments determine
     * the additional capabilities, permissions and account scope.
     * @param session Session publishing the API endpoint and limits
     * @param request complete wire request in server execution order
     * @return cancellable future retaining all method responses in server order
     * @throws IllegalArgumentException before sending an envelope above a published limit;
     *         use {@link JmapRequest#partition(JmapSession)} to plan multiple requests
     */
    public CompletableFuture<JmapResponse> execute(JmapSession session, JmapRequest request) {
        checkLimits(session, request);
        return async(() -> JmapResponse.parse(requestBody(send(session.apiUrl(), request.json()))));
    }

    /**
     * Rejects an envelope exceeding an advertised request size or call-count limit.
     * @param session discovered endpoints, accounts and capabilities
     * @param request prepared request
     * @throws IllegalArgumentException if a serialized request exceeds either Core limit
     */
    private static void checkLimits(JmapSession session, JmapRequest request) {
        String exceeded = RequestLimits.from(session).exceeded(request);
        if (exceeded != null) throw new IllegalArgumentException("Request exceeds " + exceeded);
    }

    /**
     * Streams a file to the Session's {@code uploadUrl} under Standard JMAP Core
     * ({@code urn:ietf:params:jmap:core}, RFC 8620 §6.1). Keep the file stable during upload.
     * Size and simultaneous-upload limits are checked for the server and selected account.
     * @param session Session advertising the endpoint and limits
     * @param accountId wire account ID for the upload
     * @param type wire Content-Type for the file
     * @param source regular file containing the complete binary data
     * @return cancellable future with the verified server response, exceptional on a limit, file or HTTP error
     */
    public CompletableFuture<JmapBlob> upload(JmapSession session, String accountId, String type, Path source) {
        return async(() -> blobs.upload(session, accountId, type, source));
    }

    /**
     * Streams the file from Standard JMAP Core {@code downloadUrl} (RFC 8620 §6.2,
     * {@code urn:ietf:params:jmap:core}). Credentials are selected by expanded target origin.
     * Publishes the file after successful transfer using a temporary sibling.
     * Cancellation or timeout can win until destination replacement begins. Once
     * replacement begins the future reports its actual outcome.
     * @param session Session advertising the download template
     * @param accountId wire account ID that owns the blob reference
     * @param blobId wire blob ID to retrieve
     * @param type requested media type for this download
     * @param name protocol filename substituted into the remote template
     * @param target local destination to replace after receipt in full
     * @return cancellable future with received length and Content-Type
     */
    public CompletableFuture<JmapBlob> download(JmapSession session, String accountId, String blobId,
                                                 String type, String name, Path target) {
        var result = new BlobPublication();
        startWorker(result, () -> blobs.download(result, session, accountId, blobId, type, name, target));
        return result;
    }

    /**
     * Streams the binary response of Standard JMAP Core downloadUrl (RFC 8620 §6.2) to a
     * worker-thread callback. The HTTP body closes when the callback returns or fails.
     * @param session discovered JMAP Session
     * @param accountId account containing the blob
     * @param blobId wire blob reference
     * @param type requested MIME media type
     * @param name filename for URI template expansion
     * @param consume callback that consumes the stream within its lifetime
     * @param <T> consumer result type
     * @return cancellable future, exceptional on transfer or consumer failure
     */
    public <T> CompletableFuture<T> readBlob(JmapSession session,String accountId,String blobId,String type,
                                              String name,JmapBlobReader<T> consume) {
        Objects.requireNonNull(consume);
        return async(()->blobs.read(session,accountId,blobId,type,name,consume));
    }

    /**
     * Submits a JMAP envelope using the client's cancellable worker.
     * @param endpoint published JMAP API URL
     * @param json serialized JSON document
     * @return future carrying the response body or request rejection
     */
    private CompletableFuture<String> post(URI endpoint, String json) {
        return async(() -> requestBody(send(endpoint, json)));
    }

    /**
     * Opens the Standard JMAP Core Session's eventSourceUrl (RFC 8620 §§7.1, 7.3).
     * Credentials follow the expanded endpoint origin. StateChange invalidates a
     * local revision; callers fetch actual changes from their saved checkpoint.
     * @param session discovered Session publishing the SSE template
     * @param type selected JMAP data type for the wire types variable
     * @param opened callback after successful SSE headers, for catch-up after reconnect
     * @param changed receives each changed account ID and the opaque state for type
     * @return cancellable subscription future; EOF signals a gap requiring reconciliation
     */
    public CompletableFuture<Void> stateEvents(JmapSession session, String type, Runnable opened,
            java.util.function.BiConsumer<String,String> changed) {
        String encoded = java.net.URLEncoder.encode(type, StandardCharsets.UTF_8).replace("+","%20");
        URI target = URI.create(session.eventSourceUrl().replace("{types}",encoded)
                .replace("{closeafter}","no").replace("{ping}","30"));
        var request = authorized(target).header("Accept","text/event-stream")
                .timeout(Duration.ofNanos(timeoutNanos)).GET().build();
        return de.neitzel.net.http.ServerSentEvents.receive(http,request,null,JmapHttpException::new,opened,
                (name,data,stopped) -> {
                    if (!name.equals("state")) return false;
                    com.google.gson.JsonObject changes;
                    try {
                        var event = JmapJson.CODEC.fromJson(data,com.google.gson.JsonObject.class);
                        if (!"StateChange".equals(JmapJson.string(event.get("@type")))) throw new IllegalArgumentException();
                        changes = event.getAsJsonObject("changed");
                        if (changes == null) throw new IllegalArgumentException();
                        for (var entry: changes.entrySet()) {
                            if (stopped.getAsBoolean()) return true;
                            var value=entry.getValue().getAsJsonObject().get(type);
                            if (value!=null) changed.accept(entry.getKey(),JmapJson.string(value));
                        }
                    } catch (IllegalArgumentException | IllegalStateException invalid) {
                        throw new IOException("Invalid JMAP StateChange event");
                    }
                    return false;
                });
    }

    /**
     * Looks up credentials for the exact origin of this request.
     * @param target complete endpoint URI
     * @return request builder carrying the applicable authorization
     */
    private HttpRequest.Builder authorized(URI target) {
        var builder = HttpRequest.newBuilder(target);
        var supplier = credentials.get(originOf(target));
        if (supplier != null) {
            var header = supplier.get();
            if (header != null) builder.header("Authorization", header);
        }
        return builder;
    }

    /**
     * Sends a JSON POST or a discovery GET when the body is absent.
     * @param target complete endpoint URI
     * @param body serialized API request, or null for a session GET
     * @return HTTP response with its text body
     * @throws IOException if reading or validating the wire data fails
     * @throws InterruptedException if the worker is interrupted
     */
    private HttpResponse<String> send(URI target, String body) throws IOException, InterruptedException {
        var builder = authorized(target).header("Accept", "application/json");
        if (body != null) {
            builder.header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        }
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    /**
     * Classifies failed API requests using HTTP status and problem details.
     * @param response server response to inspect
     * @return successful JMAP response body
     * @throws JmapRequestException if a non-200 response contains a recognized JMAP problem document
     * @throws JmapHttpException if any other non-200 response is received
     * @throws IOException if the status of the received response indicates an HTTP or JMAP request failure
     */
    private static String requestBody(HttpResponse<String> response) throws IOException {
        if (response.statusCode() != 200) {
            throw JmapRequestException.from(response.statusCode(),
                    response.headers().firstValue("Content-Type").orElse(""), response.body());
        }
        return response.body();
    }

    /**
     * Checks the HTTP response to a session request.
     * @param response server response to inspect
     * @return successful session response body
     * @throws JmapHttpException if the session endpoint responds with a status other than 200
     * @throws IOException if the received session response has a status other than 200
     */
    private static String body(HttpResponse<String> response) throws IOException {
        if (response.statusCode() != 200) throw new JmapHttpException(response.statusCode());
        return response.body();
    }

    /**
     * Runs a value-producing operation under the client's timeout and cancellation policy.
     * @param task value-producing request operation
     * @param <T> result type of the asynchronous operation
     * @return future linked to the worker
     */
    private <T> CompletableFuture<T> async(Callable<T> task) {
        var result = new CompletableFuture<T>();
        startWorker(result, () -> result.complete(task.call()));
        return result;
    }

    /** Blocking client operation executed by a cancellable worker. */
    @FunctionalInterface
    private interface Operation {
        /**
         * Executes the blocking part of a client request.
         * @throws Exception if the underlying request fails or is interrupted
         */
        void run() throws Exception;
    }

    /**
     * Links a virtual-thread operation to its deadline, result and cancellation.
     * @param result future completed by the worker or its deadline
     * @param task work to run on the request worker
     */
    private void startWorker(CompletableFuture<?> result, Operation task) {
        var worker = Thread.ofVirtual().unstarted(() -> {
            try {
                if (!result.isDone()) task.run();
            } catch (Exception ex) {
                result.completeExceptionally(ex);
            }
        });
        result.whenComplete((value, failure) -> {
            if (failure != null && Thread.currentThread() != worker) worker.interrupt();
        });
        result.orTimeout(timeoutNanos, TimeUnit.NANOSECONDS);
        worker.start();
    }

    /**
     * Requires a bare HTTP origin for credential configuration.
     * @param uri HTTP URI to inspect
     * @return canonical scheme, host and port
     * @throws IllegalArgumentException if the URI includes a path beyond the root or a query
     */
    private static URI originKey(URI uri) {
        URI origin = originOf(uri);
        if (!(uri.getPath().isEmpty() || "/".equals(uri.getPath())) || uri.getRawQuery() != null) {
            throw new IllegalArgumentException("Expected a server origin");
        }
        return origin;
    }

    /**
     * Extracts the credential lookup origin from an HTTP endpoint.
     * @param uri HTTP URI to inspect
     * @return normalized HTTP origin
     * @throws IllegalArgumentException if the endpoint lacks a valid, permitted HTTP authority
     */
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
