package de.neitzel.net.jmap;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** Streams file bodies using the Standard JMAP Core Session's published URI templates (RFC 8620 §6). */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class BlobTransfer {
    /** HTTP transport used for requests to the configured origin. */
    private final HttpClient http;
    /** Factory applying origin-scoped credentials to transfer URLs. */
    private final Function<URI, HttpRequest.Builder> request;
    /** Active upload count keyed by account ID. */
    private final Map<String, Integer> accounts = new HashMap<>();
    /** Total active upload slots claimed by this client. */
    private int uploading;

    /**
     * Claims one upload slot under both the server-wide and account-specific limits.
     * @param accountId session-local identifier of the selected account
     * @param totalLimit maximum concurrent uploads across the session
     * @param accountLimit maximum concurrent uploads for the selected account
     * @throws IllegalStateException if either concurrent-upload limit has been reached
     */
    private synchronized void reserve(String accountId, long totalLimit, long accountLimit) {
        int count = accounts.getOrDefault(accountId, 0);
        if (uploading >= totalLimit || count >= accountLimit) {
            throw new IllegalStateException("JMAP maxConcurrentUpload reached");
        }
        accounts.put(accountId, count + 1);
        uploading++;
    }

    /**
     * Returns one upload slot to both concurrency counters.
     * @param accountId session-local identifier of the selected account
     */
    private synchronized void release(String accountId) {
        accounts.computeIfPresent(accountId, (id, count) -> count == 1 ? null : count - 1);
        uploading--;
    }

    /**
     * Streams a file to the published upload URL and checks the returned blob metadata.
     * @param session discovered endpoints, accounts and capabilities
     * @param accountId session-local identifier of the selected account
     * @param type media type declared for the upload
     * @param source file to upload
     * @return account-bound metadata validated against the submitted file
     * @throws IOException if transfer or validation of the upload response fails
     * @throws InterruptedException if the worker is interrupted
     * @throws IllegalArgumentException if the source exceeds the advertised upload size
     */
    JmapBlob upload(JmapSession session, String accountId, String type, Path source)
            throws IOException, InterruptedException {
        var account = account(session, accountId);
        var limits = session.capabilities().get(JmapSession.CORE);
        var local = account.capabilities().getOrDefault(JmapSession.CORE, Map.of());
        var body = HttpRequest.BodyPublishers.ofFile(source);
        long size = body.contentLength();
        if (size > Math.min(limit(limits, "maxSizeUpload"), limit(local, "maxSizeUpload"))) {
            throw new IllegalArgumentException("Upload exceeds maxSizeUpload");
        }
        URI uri = expand(session.uploadUrl(), Map.of("accountId", accountId));
        var message = request.apply(uri).header("Content-Type", type).header("Accept", "application/json")
                .POST(body).build();
        reserve(accountId, limit(limits, "maxConcurrentUpload"), limit(local, "maxConcurrentUpload"));
        try {
            HttpResponse.BodyHandler<String> metadata = HttpResponse.BodyHandlers.limiting(
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8), 65536);
            var response = http.send(message, info -> info.statusCode() == 200 || info.statusCode() == 201
                    ? metadata.apply(info) : HttpResponse.BodySubscribers.replacing(""));
            if (response.statusCode() != 200 && response.statusCode() != 201) {
                throw new JmapHttpException(response.statusCode());
            }
            try {
                var json = JsonParser.parseString(response.body()).getAsJsonObject();
                var length = json.getAsJsonPrimitive("size");
                if (length == null || !length.isNumber()) throw new IOException("Invalid JMAP upload size");
                var blob = new JmapBlob(string(json, "accountId"), string(json, "blobId"), string(json, "type"),
                        length.getAsBigDecimal().longValueExact());
                if (!blob.accountId().equals(accountId) || blob.size() != size || !sameType(type, blob.type())) {
                    throw new IOException("JMAP upload metadata does not match request");
                }
                return blob;
            } catch (RuntimeException invalid) {
                throw new IOException("Invalid JMAP upload response");
            }
        } finally {
            release(accountId);
        }
    }

    /**
     * Compares media types and their parameters after parsing alternate wire spellings.
     * @param requested media type declared by the caller
     * @param received media type reported by the server
     * @return whether both values describe the same media type
     * @throws IOException if reading or validating the wire data fails
     */
    private static boolean sameType(String requested, String received) throws IOException {
        if (requested.equals(received)) return true;
        try {
            var left = new javax.mail.internet.ContentType(requested);
            var right = new javax.mail.internet.ContentType(received);
            if (!left.getBaseType().equalsIgnoreCase(right.getBaseType())) return false;
            return parameters(left).equals(parameters(right));
        } catch (javax.mail.internet.ParseException invalid) {
            throw new IOException("Invalid JMAP upload media type");
        }
    }

    /**
     * Normalizes MIME parameter names for media-type comparison.
     * @param type parsed MIME content type
     * @return parameter values keyed by lower-case name
     */
    private static Map<String, String> parameters(javax.mail.internet.ContentType type) {
        var parameters = new HashMap<String, String>();
        var list = type.getParameterList();
        if (list != null) {
            list.getNames().asIterator().forEachRemaining(name -> {
                var key = name.toLowerCase(java.util.Locale.ROOT);
                var value = list.get(name);
                parameters.put(key, key.equals("charset") ? value.toLowerCase(java.util.Locale.ROOT) : value);
            });
        }
        return parameters;
    }

    /**
     * Requires a string member in the upload response.
     * @param object parsed JSON object
     * @param name required string property of the upload response
     * @return the reported metadata value
     * @throws IOException if reading or validating the wire data fails
     */
    private static String string(JsonObject object, String name) throws IOException {
        var value = object.getAsJsonPrimitive(name);
        if (value == null || !value.isString()) throw new IOException("Invalid JMAP upload metadata");
        return value.getAsString();
    }

    /**
     * Expands the session template and delegates credential selection to the origin-aware request builder.
     * @param session discovered session
     * @param accountId account that owns the blob
     * @param blobId server-assigned blob ID
     * @param type requested media type
     * @param name suggested download filename
     * @return GET request scoped to the expanded download origin
     */
    private HttpRequest downloadRequest(JmapSession session, String accountId, String blobId, String type, String name) {
        account(session, accountId);
        URI uri = expand(session.downloadUrl(), Map.of("accountId", accountId, "blobId", blobId,
                "type", type, "name", name));
        return request.apply(uri).GET().build();
    }

    /**
     * Owns the HTTP response stream and closes it on return, HTTP failure or consumer failure.
     * @param session discovered session
     * @param accountId owning account
     * @param blobId server-assigned blob ID
     * @param type requested media type
     * @param name suggested filename
     * @param consume callback with access to the open response body
     * @param <T> materialized callback result
     * @return callback result
     * @throws IOException when transport, HTTP status or consumption fails
     * @throws InterruptedException if the transfer is interrupted
     */
    <T> T read(JmapSession session, String accountId, String blobId, String type, String name, JmapBlobReader<T> consume)
            throws IOException, InterruptedException {
        var request = downloadRequest(session, accountId, blobId, type, name);
        var response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        try (var input = response.body()) {
            if (response.statusCode() != 200) throw new JmapHttpException(response.statusCode());
            return consume.read(input);
        }
    }

    /**
     * Streams a blob to temporary storage and asks the publication handle to replace its destination.
     * A failed final move completes the publication future exceptionally.
     * @param publication handle arbitrating replacement and cancellation
     * @param session discovered endpoints, accounts and capabilities
     * @param accountId session-local identifier of the selected account
     * @param blobId account-local blob identifier
     * @param type requested response media type
     * @param name filename substituted into the download URL
     * @param target destination file to publish after the complete response
     * @throws IOException if the HTTP transfer, temporary file I/O or cleanup fails
     * @throws InterruptedException if the worker is interrupted
     */
    void download(BlobPublication publication, JmapSession session, String accountId, String blobId,
                  String type, String name, Path target)
            throws IOException, InterruptedException {
        var message = downloadRequest(session,accountId,blobId,type,name);
        Path tmp = Files.createTempFile(target.toAbsolutePath().getParent(), ".jmap-blob-", ".tmp");
        try {
            var response = http.send(message, info -> info.statusCode() == 200
                    ? HttpResponse.BodySubscribers.ofFile(tmp) : HttpResponse.BodySubscribers.replacing(tmp));
            if (response.statusCode() != 200) throw new JmapHttpException(response.statusCode());
            var result = new JmapBlob(accountId, blobId, response.headers().firstValue("Content-Type").orElse(type),
                    Files.size(tmp));
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            publication.publish(result, () -> {
                try {
                    Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException fallback) {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            });
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /**
     * Resolves an upload or download account in the discovered session.
     * @param session discovered endpoints, accounts and capabilities
     * @param id account-local object identifier
     * @return advertised account
     * @throws IllegalArgumentException if the session does not advertise the account
     */
    private static JmapSession.Account account(JmapSession session, String id) {
        var account = session.accounts().get(id);
        if (account == null) throw new IllegalArgumentException("Unknown JMAP account");
        return account;
    }

    /**
     * Reads a non-negative transfer limit from the server's capability parameters.
     * @param parameters advertised capability parameters
     * @param name capability parameter to inspect
     * @return the advertised value, or the unbounded sentinel when omitted
     * @throws IllegalArgumentException if the advertised limit is invalid
     */
    private static long limit(Map<String, Object> parameters, String name) {
        Object value = parameters.get(name);
        if (value == null) return Long.MAX_VALUE;
        if (value instanceof java.math.BigDecimal number && number.signum() >= 0) {
            try {
                return number.longValueExact();
            } catch (ArithmeticException invalid) {
                throw new IllegalArgumentException("Invalid " + name);
            }
        }
        throw new IllegalArgumentException("Invalid " + name);
    }

    /**
     * Substitutes encoded values into a published JMAP URL template.
     * @param template published upload or download URL template
     * @param variables template substitutions before URL encoding
     * @return resolved transfer URI
     */
    private static URI expand(String template, Map<String, String> variables) {
        String expanded = template;
        for (var entry : variables.entrySet()) {
            String value = URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8)
                    .replace("+", "%20").replace("*", "%2A").replace("%7E", "~");
            expanded = expanded.replace("{" + entry.getKey() + "}", value);
        }
        return URI.create(expanded);
    }
}
