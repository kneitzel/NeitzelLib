package de.neitzel.net.stalwart.http;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.zip.GZIPInputStream;

/**
 * Asynchronous access to Stalwart 1.2.1 HTTP management endpoints under one
 * trusted origin. A Java credential supplier may provide an OAuth bearer token,
 * Stalwart API key, or another Authorization header accepted by that origin.
 * See the <a href="https://stalw.art/docs/server/http/api/">HTTP API reference</a>.
 * Owns its HTTP client and does not follow redirects automatically.
 */
public final class StalwartAccess implements AutoCloseable {
    /** Stalwart 1.2.1 OAuth scope for administrative access, still bounded by account rights. */
    public static final String FULL_SCOPE = "urn:stalwart:oauth:scope:full";

    /** OAuth error codes safe to expose to client diagnostics. */
    private static final Set<String> OAUTH_ERRORS = Set.of("invalid_grant", "invalid_client", "invalid_scope",
            "invalid_request", "unauthorized_client", "unsupported_grant_type", "access_denied",
            "server_error", "temporarily_unavailable");
    /** Maximum response body size for metadata requests in bytes. */
    private static final int MAX_METADATA_BYTES = 1024 * 1024;
    /** Maximum uncompressed schema response size in bytes. */
    private static final int MAX_SCHEMA_BYTES = 16 * 1024 * 1024;
    /** Expected path prefix of a versioned Stalwart schema. */
    private static final String SCHEMA_PATH = "/api/schema/";
    /** Last successfully loaded versioned registry schema. */
    private volatile StalwartSchema cachedSchema;
    /** Server origin used for endpoint discovery. */
    private final URI origin;
    /** HTTP transport used for requests to the configured origin. */
    private final HttpClient http;
    /** Deadline applied to an individual HTTP operation. */
    private final Duration timeout;
    /** Source of the current Authorization header for this origin. */
    private final Supplier<String> authorization;

    /**
     * Creates an HTTP adapter for one server profile.
     * @param origin HTTPS origin, or HTTP on a numeric loopback address for local testing
     * @param timeout positive timeout per HTTP request
     * @param authorization fresh Authorization header value for an authenticated request
     * @throws IllegalArgumentException if the origin or timeout is invalid
     */
    public StalwartAccess(URI origin, Duration timeout, Supplier<String> authorization) {
        String scheme = origin.getScheme();
        boolean loopback = "127.0.0.1".equals(origin.getHost()) || "[::1]".equals(origin.getHost());
        if (origin.getHost() == null || origin.getUserInfo() != null || origin.getFragment() != null
                || origin.getQuery() != null || origin.getPort() > 65535
                || !(origin.getPath().isEmpty() || origin.getPath().equals("/"))
                || !("https".equalsIgnoreCase(scheme) || loopback && "http".equalsIgnoreCase(scheme))) {
            throw new IllegalArgumentException("Expected a trusted HTTPS origin or local HTTP origin");
        }
        if (!timeout.isPositive()) throw new IllegalArgumentException("Expected a positive timeout");
        this.origin = origin;
        this.timeout = timeout;
        this.authorization = Objects.requireNonNull(authorization);
        this.http = HttpClient.newBuilder().connectTimeout(timeout).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    /**
     * Reads identity metadata and effective permissions using authenticated
     * Stalwart HTTP GET /api/account (1.2.1, all editions).
     * @return future containing the effective account metadata
     */
    public CompletableFuture<StalwartAccountInfo> account() {
        return get("/api/account", MAX_METADATA_BYTES).thenApply(response -> {
            JsonObject object = json(success(response));
            try {
                var permissions = new LinkedHashSet<String>();
                object.getAsJsonArray("permissions").forEach(item -> permissions.add(item.getAsString()));
                return new StalwartAccountInfo(permissions, object.get("edition").getAsString(),
                        object.get("locale").getAsString());
            } catch (RuntimeException invalid) {
                throw malformed("Invalid Stalwart account metadata");
            }
        });
    }

    /**
     * Revalidates the authenticated Stalwart HTTP GET /api/schema redirect and
     * retrieves GET /api/schema/{hash} when its revision changes (1.2.1).
     * A cache hit still requires a successful authenticated redirect.
     * @return future containing a digest-verified immutable schema
     */
    public CompletableFuture<StalwartSchema> schema() {
        return readSchema(0);
    }

    /**
     * Follows the advertised same-origin schema version and caches the matching document.
     * @param retries remaining attempts to follow a changing schema
     * @return version-qualified schema
     */
    private CompletableFuture<StalwartSchema> readSchema(int retries) {
        return get("/api/schema", MAX_METADATA_BYTES).thenCompose(response -> {
            if (!isRedirect(response)) {
                success(response);
                throw malformed("Expected a schema redirect");
            }
            String hash = schemaHash(response);
            StalwartSchema existing = cachedSchema;
            if (existing != null && existing.hash().equals(hash)) {
                return CompletableFuture.completedFuture(existing);
            }
            return get(SCHEMA_PATH + hash, MAX_SCHEMA_BYTES).thenCompose(payload -> {
                if (isRedirect(payload) && retries < 2) return readSchema(retries + 1);
                byte[] compressed = success(payload);
                try {
                    String actual = Base64.getUrlEncoder().withoutPadding().encodeToString(
                            MessageDigest.getInstance("SHA-256").digest(compressed));
                    if (!actual.equals(hash)) throw malformed("Unexpected schema digest");
                    try (var gzip = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
                        byte[] decoded = gzip.readNBytes(MAX_SCHEMA_BYTES + 1);
                        if (decoded.length > MAX_SCHEMA_BYTES) throw malformed("Schema exceeds size limit");
                        json(decoded);
                        var schema = new StalwartSchema(hash, new String(decoded, StandardCharsets.UTF_8));
                        cachedSchema = schema;
                        return CompletableFuture.completedFuture(schema);
                    }
                } catch (IOException | NoSuchAlgorithmException ex) {
                    throw malformed("Unable to decode Stalwart schema");
                }
            });
        });
    }

    /**
     * Recognizes HTTP redirects accepted during schema discovery.
     * @param response server response to inspect
     * @return whether the status is a supported redirect
     */
    private static boolean isRedirect(HttpResponse<?> response) {
        return switch (response.statusCode()) {
            case 301, 302, 303, 307, 308 -> true;
            default -> false;
        };
    }

    /**
     * Checks the redirect origin and extracts the advertised schema revision.
     * @param response server response to inspect
     * @return validated schema hash
     */
    private String schemaHash(HttpResponse<?> response) {
        URI target;
        try {
            target = origin.resolve(response.headers().firstValue("Location")
                    .orElseThrow(() -> malformed("Missing schema location")));
        } catch (IllegalArgumentException invalid) {
            throw malformed("Invalid schema location");
        }
        String path = target.getRawPath();
        if (path == null || !path.startsWith(SCHEMA_PATH) || !target.equals(origin.resolve(path))) {
            throw malformed("Untrusted schema location");
        }
        String hash = path.substring(SCHEMA_PATH.length());
        if (!hash.matches("[A-Za-z0-9_-]{43}")) throw malformed("Invalid schema revision");
        return hash;
    }

    /**
     * Wraps malformed administrative metadata as an asynchronous I/O failure.
     * @param message diagnostic for the invalid response
     * @return classified response failure
     */
    private static CompletionException malformed(String message) {
        return new CompletionException(new IOException(message));
    }

    /**
     * Exchanges a native client's authorization code at Stalwart HTTP POST /auth/token
     * (1.2.1, RFC 6749 §4.1.3 and RFC 7636 §4.5). The caller first matches the
     * callback state and uses the same redirect URI as the authorization request.
     * @param clientId registered public desktop client ID
     * @param redirectUri redirect URI bound to the original request
     * @param code single-use authorization code
     * @param verifier original PKCE verifier for the S256 challenge
     * @return granted tokens or an exceptional future with a redacted HTTP error
     */
    public CompletableFuture<StalwartTokens> exchangeCode(String clientId, URI redirectUri,
                                                          String code, String verifier) {
        return tokens(Map.of("grant_type", "authorization_code", "client_id", clientId,
                "redirect_uri", redirectUri.toASCIIString(), "code", code, "code_verifier", verifier));
    }

    /**
     * Renews a grant at Stalwart HTTP POST /auth/token (1.2.1, RFC 6749 §6).
     * The caller replaces rotated credentials only after a successful exchange.
     * @param clientId registered public desktop client ID
     * @param refreshToken current secret refresh token
     * @return new tokens, or an exceptional future indicating reauthentication on invalid_grant
     */
    public CompletableFuture<StalwartTokens> refresh(String clientId, String refreshToken) {
        return tokens(Map.of("grant_type", "refresh_token", "client_id", clientId, "refresh_token", refreshToken));
    }

    /**
     * Posts a URL-encoded OAuth token request and validates the response.
     * @param fields OAuth token-endpoint form fields
     * @return issued or refreshed tokens
     */
    private CompletableFuture<StalwartTokens> tokens(Map<String, String> fields) {
        String form = fields.entrySet().stream().map(entry -> entry.getKey() + "="
                + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8)).collect(Collectors.joining("&"));
        var request = HttpRequest.newBuilder(origin.resolve("/auth/token")).timeout(timeout)
                .header("Content-Type", "application/x-www-form-urlencoded").header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build();
        return http.sendAsync(request, HttpResponse.BodyHandlers.limiting(HttpResponse.BodyHandlers.ofByteArray(), MAX_METADATA_BYTES)).thenApply(response -> {
            if (response.statusCode() != 200) {
                String error = "";
                try {
                    var parsed = json(response.body());
                    if (parsed.has("error") && OAUTH_ERRORS.contains(parsed.get("error").getAsString())) {
                        error = parsed.get("error").getAsString();
                    }
                } catch (RuntimeException ignored) {
                    // A non-JSON proxy or unknown error body still carries an HTTP status.
                }
                throw new CompletionException(new StalwartHttpException(response.statusCode(), error));
            }
            try {
                var object = json(response.body());
                String token = object.get("access_token").getAsString();
                if (!"bearer".equalsIgnoreCase(object.get("token_type").getAsString()) || token.isBlank()) {
                    throw malformed("Invalid OAuth token response");
                }
                var scopes = Arrays.stream(object.get("scope").getAsString().split(" "))
                        .filter(scope -> !scope.isEmpty()).collect(Collectors.toSet());
                return new StalwartTokens(token, object.has("refresh_token")
                        ? object.get("refresh_token").getAsString() : null,
                        object.get("expires_in").getAsLong(), scopes);
            } catch (RuntimeException invalid) {
                throw malformed("Invalid OAuth token response");
            }
        });
    }

    /**
     * Checks the HTTP listener at Stalwart 1.2.1 GET /healthz/live without credentials.
     * @return HTTP status of the selected server or load balancer, exceptionally completed on transport failure
     */
    public CompletableFuture<Integer> liveness() {
        return health("/healthz/live");
    }

    /**
     * Checks backing-store readiness at Stalwart 1.2.1 GET /healthz/ready without credentials.
     * @return observed HTTP status, including 503 when the data store is unavailable
     */
    public CompletableFuture<Integer> readiness() {
        return health("/healthz/ready");
    }

    /**
     * Sends an anonymous request to a Stalwart health endpoint.
     * @param path liveness or readiness path
     * @return reported HTTP status
     */
    private CompletableFuture<Integer> health(String path) {
        var request = HttpRequest.newBuilder(origin.resolve(path)).timeout(timeout).GET().build();
        return http.sendAsync(request, HttpResponse.BodyHandlers.discarding()).thenApply(HttpResponse::statusCode);
    }

    /**
     * Observes the direct MX route from the configured Stalwart 1.2.1 server
     * with GET /api/live/delivery/{target} and permission {@code liveDeliveryTest}.
     * The server bypasses configured relays, tries SMTP port 25, and optionally
     * checks RCPT TO for a recipient address. It sends no message. A clean end
     * describes completion of the diagnostic even if an individual stage was rejected.
     * @param target configured domain or recipient address for this check
     * @param stages receives stages in order on a background thread, including the terminal {@code completed} event
     * @return future completing at the terminal stage, exceptionally on permission denial, premature EOF or deadline;
     *         cancellation closes the local event stream
     * @throws IllegalArgumentException for a blank target or one containing a control character, space or angle bracket
     */
    public CompletableFuture<Void> diagnoseDelivery(String target, java.util.function.Consumer<StalwartDeliveryStage> stages) {
        Objects.requireNonNull(stages);
        if (target.isBlank() || target.chars().anyMatch(c -> Character.isWhitespace(c)
                || Character.isISOControl(c) || c == '<' || c == '>')) throw new IllegalArgumentException("Invalid target");
        String path = "/api/live/delivery/" + URLEncoder.encode(target, StandardCharsets.UTF_8).replace("+","%20");
        return de.neitzel.net.http.ServerSentEvents.receive(http, authorized(path,"text/event-stream").GET().build(), timeout,
                status -> new StalwartHttpException(status, ""), () -> { }, (name,data,stopped) -> {
                    if (!name.equals("event")) return false;
                    com.google.gson.JsonArray batch;
                    try {
                        batch = JsonParser.parseString(data).getAsJsonArray();
                    } catch (RuntimeException invalid) {
                        throw new IOException("Invalid Stalwart delivery event");
                    }
                    for (var item : batch) {
                        if (stopped.getAsBoolean()) return true;
                        StalwartDeliveryStage stage;
                        try {
                            var object = item.getAsJsonObject();
                            var type = object.getAsJsonPrimitive("type");
                            if (!type.isString()) throw new IllegalArgumentException();
                            stage = new StalwartDeliveryStage(target,type.getAsString(),java.time.Instant.now(),
                                    object.has("elapsed") ? object.get("elapsed").getAsBigDecimal().longValueExact() : null,
                                    optionalText(object,"reason"),optionalText(object,"hostname"),optionalText(object,"remoteIp"));
                        } catch (RuntimeException invalid) {
                            throw new IOException("Invalid Stalwart delivery stage");
                        }
                        if (stopped.getAsBoolean()) return true;
                        stages.accept(stage);
                        if (stage.type().equals("completed")) return true;
                    }
                    return false;
                });
    }

    /**
     * Reads a string member when present.
     * @param object parsed JSON object
     * @param field wire property to read
     * @return the member or null if absent
     */
    private static String optionalText(JsonObject object, String field) {
        return object.has(field) ? object.get(field).getAsString() : null;
    }

    /**
     * Reads Stalwart 1.2.1 HTTP GET /metrics/prometheus using its dedicated
     * scrape credential. Requests OpenMetrics or Prometheus text exposition.
     * @param scrapeAuthorization supplier of the scrape Authorization header, null value for public metrics
     * @return the UTF-8 exposition body; an unsuccessful status becomes a Stalwart HTTP error
     */
    public CompletableFuture<String> scrapeMetrics(Supplier<String> scrapeAuthorization) {
        var request = HttpRequest.newBuilder(origin.resolve("/metrics/prometheus")).timeout(timeout)
                .header("Accept", "application/openmetrics-text, text/plain;version=0.0.4;q=0.9");
        setAuthorization(request, scrapeAuthorization);
        return http.sendAsync(request.GET().build(), HttpResponse.BodyHandlers.limiting(
                HttpResponse.BodyHandlers.ofByteArray(), MAX_SCHEMA_BYTES))
                .thenApply(response -> new String(success(response),StandardCharsets.UTF_8));
    }

    /**
     * Opens Stalwart 1.2.1 Enterprise GET /api/live/tracing with permission liveTracing.
     * @param frames receives the JSON data of each wire trace event in order off the UI thread
     * @return cancellable subscription future; an unexpected EOF indicates a potential gap
     */
    public CompletableFuture<Void> liveTracing(java.util.function.Consumer<String> frames) {
        return live("/api/live/tracing","trace",frames);
    }

    /**
     * Opens Stalwart 1.2.1 Enterprise GET /api/live/metrics with permission liveMetrics.
     * @param frames receives the JSON data of each wire metrics event in order off the UI thread
     * @return cancellable subscription future; an unexpected EOF indicates a potential gap
     */
    public CompletableFuture<Void> liveMetrics(java.util.function.Consumer<String> frames) {
        return live("/api/live/metrics","metrics",frames);
    }

    /**
     * Subscribes to a named Stalwart event and forwards matching frames.
     * @param path endpoint path on the configured origin
     * @param event expected SSE event name
     * @param frames consumer of matching event data
     * @return cancellable subscription completion
     */
    private CompletableFuture<Void> live(String path, String event, java.util.function.Consumer<String> frames) {
        Objects.requireNonNull(frames);
        return de.neitzel.net.http.ServerSentEvents.receive(http, authorized(path,"text/event-stream").GET().build(), null,
                status -> new StalwartHttpException(status, ""), () -> { }, (name,data,stopped) -> {
                    if (event.equals(name) && !stopped.getAsBoolean()) frames.accept(data);
                    return false;
                });
    }

    /**
     * Builds a bounded HTTP request with current authorization for the configured origin.
     * @param path endpoint path on the configured origin
     * @param accept accepted response media type
     * @return authenticated request builder
     */
    private HttpRequest.Builder authorized(String path, String accept) {
        var request = HttpRequest.newBuilder(origin.resolve(path)).timeout(timeout).header("Accept", accept);
        setAuthorization(request, authorization);
        return request;
    }

    /**
     * Applies the current credential when supplied, keeping header values out of diagnostics.
     * @param request HTTP request builder receiving the credential
     * @param supplier source of the current Authorization header
     * @throws IllegalArgumentException if the supplied header value is invalid
     */
    private static void setAuthorization(HttpRequest.Builder request, Supplier<String> supplier) {
        String header = supplier.get();
        if (header != null) {
            try {
                request.header("Authorization", header);
            } catch (IllegalArgumentException invalid) {
                throw new IllegalArgumentException("Invalid Stalwart authorization header");
            }
        }
    }

    /**
     * Reads a Stalwart JSON endpoint with a response-body limit.
     * @param path endpoint path on the configured origin
     * @param limit maximum accepted response bytes
     * @return HTTP status, headers and bounded response body
     */
    private CompletableFuture<HttpResponse<byte[]>> get(String path, int limit) {
        return http.sendAsync(authorized(path, "application/json").GET().build(),
                HttpResponse.BodyHandlers.limiting(HttpResponse.BodyHandlers.ofByteArray(), limit));
    }

    /**
     * Requires HTTP 200 before parsing administrative metadata.
     * @param response server response to inspect
     * @return successful response bytes
     * @throws CompletionException if the response does not have HTTP status 200
     */
    private static byte[] success(HttpResponse<byte[]> response) {
        if (response.statusCode() != 200) throw new CompletionException(new StalwartHttpException(response.statusCode(), ""));
        return response.body();
    }

    /**
     * Parses a UTF-8 JSON object with value-free failure diagnostics.
     * @param bytes UTF-8 response bytes
     * @return parsed response object
     * @throws CompletionException if the response does not contain a JSON object
     */
    private static JsonObject json(byte[] bytes) {
        try {
            return JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (RuntimeException ex) {
            throw new CompletionException(new IOException("Malformed Stalwart HTTP document"));
        }
    }

    /** Releases this Java adapter's underlying HTTP exchanges and connections. */
    @Override
    public void close() {
        http.shutdownNow();
        http.close();
    }
}
