package de.neitzel.net.jmap;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.Strictness;

import java.net.URI;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Immutable Standard JMAP Session resource, including extension capability
 * parameters. Wire properties are specified by
 * <a href="https://www.rfc-editor.org/rfc/rfc8620.html#section-2">RFC 8620 §2</a>
 * under the Core capability. Unknown capability parameters retain their JSON
 * structure as immutable maps, lists, strings, booleans, decimal numbers and null.
 *
 * @param username wire {@code username}, the authenticated user's login name
 * @param state wire {@code state}, an opaque session revision
 * @param apiUrl wire {@code apiUrl}, the absolute JMAP request endpoint
 * @param downloadUrl wire {@code downloadUrl}, unchanged blob download URI template
 * @param uploadUrl wire {@code uploadUrl}, unchanged blob upload URI template
 * @param eventSourceUrl wire {@code eventSourceUrl}, unchanged event source URI template
 * @param capabilities wire {@code capabilities}, server capability URIs and parameters
 * @param accounts wire {@code accounts}, keyed by the exact account ID
 * @param primaryAccounts wire {@code primaryAccounts}, capability URI to primary account ID
 */
public record JmapSession(String username, String state, URI apiUrl, String downloadUrl,
                          String uploadUrl, String eventSourceUrl,
                          Map<String, Map<String, Object>> capabilities,
                          Map<String, Account> accounts, Map<String, String> primaryAccounts) {

    /** Standard JMAP Core capability URI used in {@code using} (RFC 8620 §3.3). */
    public static final String CORE = "urn:ietf:params:jmap:core";

    /** Creates a snapshot that copies all supplied capability and account maps. */
    public JmapSession {
        java.util.Objects.requireNonNull(username);
        java.util.Objects.requireNonNull(state);
        JmapClient.originOf(apiUrl);
        java.util.Objects.requireNonNull(downloadUrl);
        java.util.Objects.requireNonNull(uploadUrl);
        java.util.Objects.requireNonNull(eventSourceUrl);
        capabilities = freezeCapabilities(capabilities);
        if (!capabilities.containsKey(CORE)) {
            throw new IllegalArgumentException("Missing JMAP Core capability");
        }
        accounts = Map.copyOf(accounts);
        primaryAccounts = Map.copyOf(primaryAccounts);
    }

    /**
     * Standard JMAP account advertised under {@code accounts} in a Core Session
     * (RFC 8620 §2). The account ID is the key in {@link JmapSession#accounts()}.
     *
     * @param name wire {@code name}, a user-visible account label
     * @param personal wire {@code isPersonal}, whether this is a personal account
     * @param readOnly wire {@code isReadOnly}, whether all data in this account is read-only
     * @param capabilities wire {@code accountCapabilities}, supported account capabilities and parameters
     */
    public record Account(String name, boolean personal, boolean readOnly,
                          Map<String, Map<String, Object>> capabilities) {
        /** Creates an immutable copy of the account description. */
        public Account {
            java.util.Objects.requireNonNull(name);
            capabilities = freezeCapabilities(capabilities);
        }
    }

    static JmapSession parse(String text) {
        var gson = new GsonBuilder().setStrictness(Strictness.STRICT).create();
        JsonObject json = gson.fromJson(text, JsonObject.class);
        return new JmapSession(string(json.get("username")), string(json.get("state")),
                URI.create(string(json.get("apiUrl"))), string(json.get("downloadUrl")),
                string(json.get("uploadUrl")), string(json.get("eventSourceUrl")),
                parseCapabilities(json.getAsJsonObject("capabilities")),
                map(json.getAsJsonObject("accounts"), JmapSession::parseAccount),
                map(json.getAsJsonObject("primaryAccounts"), JmapSession::string));
    }

    private static Account parseAccount(JsonElement element) {
        var account = element.getAsJsonObject();
        return new Account(string(account.get("name")), bool(account.get("isPersonal")),
                bool(account.get("isReadOnly")), parseCapabilities(account.getAsJsonObject("accountCapabilities")));
    }

    private static String string(JsonElement value) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("Expected a string in the JMAP Session");
        }
        return value.getAsString();
    }

    private static boolean bool(JsonElement value) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
            throw new IllegalArgumentException("Expected a boolean in the JMAP Session");
        }
        return value.getAsBoolean();
    }

    private static Map<String, Map<String, Object>> parseCapabilities(JsonObject object) {
        return map(object, value -> map(value.getAsJsonObject(), JmapSession::value));
    }

    private static <T> Map<String, T> map(JsonObject object, Function<JsonElement, T> convert) {
        Map<String, T> values = new LinkedHashMap<>();
        object.entrySet().forEach(entry -> values.put(entry.getKey(), convert.apply(entry.getValue())));
        return Collections.unmodifiableMap(values);
    }

    private static Object value(JsonElement json) {
        if (json.isJsonNull()) return null;
        if (json.isJsonObject()) return map(json.getAsJsonObject(), JmapSession::value);
        if (json.isJsonArray()) return json.getAsJsonArray().asList().stream().map(JmapSession::value).toList();
        var primitive = json.getAsJsonPrimitive();
        if (primitive.isNumber()) return primitive.getAsBigDecimal();
        if (primitive.isBoolean()) return primitive.getAsBoolean();
        return primitive.getAsString();
    }

    private static Map<String, Map<String, Object>> freezeCapabilities(Map<String, Map<String, Object>> source) {
        Map<String, Map<String, Object>> result = new LinkedHashMap<>();
        source.forEach((uri, parameters) -> result.put(uri, freezeMap(parameters)));
        return Map.copyOf(result);
    }

    private static Map<String, Object> freezeMap(Map<?, ?> source) {
        Map<String, Object> result = new LinkedHashMap<>();
        source.forEach((key, value) -> result.put((String) key, freeze(value)));
        return Collections.unmodifiableMap(result);
    }

    private static Object freeze(Object value) {
        if (value instanceof Map<?, ?> object) return freezeMap(object);
        if (value instanceof java.util.List<?> array) return array.stream().map(JmapSession::freeze).toList();
        if (value == null || value instanceof String || value instanceof Boolean) return value;
        if (value instanceof Number number) return new java.math.BigDecimal(number.toString());
        throw new IllegalArgumentException("Unsupported capability value");
    }
}
