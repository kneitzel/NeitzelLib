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

/** Streams file bodies using the Standard JMAP Core Session's published URI templates (RFC 8620 §6). */
final class BlobTransfer {
    private final HttpClient http;
    private final Function<URI, HttpRequest.Builder> request;
    private final Map<String, Integer> accounts = new HashMap<>();
    private int uploading;

    BlobTransfer(HttpClient http, Function<URI, HttpRequest.Builder> request) {
        this.http = http;
        this.request = request;
    }

    private synchronized void reserve(String accountId, long totalLimit, long accountLimit) {
        int count = accounts.getOrDefault(accountId, 0);
        if (uploading >= totalLimit || count >= accountLimit) {
            throw new IllegalStateException("JMAP maxConcurrentUpload reached");
        }
        accounts.put(accountId, count + 1);
        uploading++;
    }

    private synchronized void release(String accountId) {
        accounts.computeIfPresent(accountId, (id, count) -> count == 1 ? null : count - 1);
        uploading--;
    }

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

    private static JmapSession.Account account(JmapSession session, String id) {
        var account = session.accounts().get(id);
        if (account == null) throw new IllegalArgumentException("Unknown JMAP account");
        return account;
    }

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
