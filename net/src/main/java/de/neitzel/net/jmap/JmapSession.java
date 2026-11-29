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

    /**
     * Creates a snapshot that copies all supplied capability and account maps.
     *
     * @param username the authenticated user’s login name
     * @param state the opaque revision of this Session resource
     * @param apiUrl the absolute endpoint accepting JMAP method requests
     * @param downloadUrl the unexpanded URI template for blob downloads
     * @param uploadUrl the unexpanded URI template for uploading binary data
     * @param eventSourceUrl the unexpanded URI template for the event stream
     * @param capabilities the immutable server capability parameters indexed by capability URI
     * @param accounts the immutable accessible accounts indexed by their wire IDs
     * @param primaryAccounts the immutable mapping of capability URIs to primary account IDs
     * @throws NullPointerException if a required component or capability map is null
     * @throws IllegalArgumentException for an invalid API endpoint, missing Core capability
     *         or unsupported capability parameter value
     */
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
     * Reads Standard JMAP wire property {@code username} under the Core capability
     * ({@code urn:ietf:params:jmap:core}, RFC 8620 §2).
     *
     * @return the authenticated user’s login name
     */
    public String username() {
        return username;
    }

    /**
     * Reads Standard JMAP wire property {@code state} under the Core capability
     * ({@code urn:ietf:params:jmap:core}, RFC 8620 §2).
     *
     * @return the opaque revision of this Session resource
     */
    public String state() {
        return state;
    }

    /**
     * Reads Standard JMAP wire property {@code apiUrl} under the Core capability
     * ({@code urn:ietf:params:jmap:core}, RFC 8620 §2).
     *
     * @return the absolute endpoint accepting JMAP method requests
     */
    public URI apiUrl() {
        return apiUrl;
    }

    /**
     * Reads Standard JMAP wire property {@code downloadUrl} under the Core capability
     * ({@code urn:ietf:params:jmap:core}, RFC 8620 §2).
     *
     * @return the unexpanded URI template for blob downloads
     */
    public String downloadUrl() {
        return downloadUrl;
    }

    /**
     * Reads Standard JMAP wire property {@code uploadUrl} under the Core capability
     * ({@code urn:ietf:params:jmap:core}, RFC 8620 §2).
     *
     * @return the unexpanded URI template for uploading binary data
     */
    public String uploadUrl() {
        return uploadUrl;
    }

    /**
     * Reads Standard JMAP wire property {@code eventSourceUrl} under the Core capability
     * ({@code urn:ietf:params:jmap:core}, RFC 8620 §2).
     *
     * @return the unexpanded URI template for the event stream
     */
    public String eventSourceUrl() {
        return eventSourceUrl;
    }

    /**
     * Reads Standard JMAP wire property {@code capabilities} under the Core capability
     * ({@code urn:ietf:params:jmap:core}, RFC 8620 §2).
     *
     * @return the immutable server capability parameters indexed by capability URI
     */
    public Map<String, Map<String, Object>> capabilities() {
        return capabilities;
    }

    /**
     * Reads Standard JMAP wire property {@code accounts} under the Core capability
     * ({@code urn:ietf:params:jmap:core}, RFC 8620 §2).
     *
     * @return the immutable accessible accounts indexed by their wire IDs
     */
    public Map<String, Account> accounts() {
        return accounts;
    }

    /**
     * Reads Standard JMAP wire property {@code primaryAccounts} under the Core capability
     * ({@code urn:ietf:params:jmap:core}, RFC 8620 §2).
     *
     * @return the immutable mapping of capability URIs to primary account IDs
     */
    public Map<String, String> primaryAccounts() {
        return primaryAccounts;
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
        /**
         * Creates an immutable copy of the account description.
         *
         * @param name the user-visible account label
         * @param personal whether the account belongs to the authenticated user
         * @param readOnly whether all data in this account is read-only
         * @param capabilities the immutable capability parameters available on this account, indexed by URI
         * @throws NullPointerException if the name or a required capability map is null
         * @throws IllegalArgumentException for an unsupported capability parameter value
         */
        public Account {
            java.util.Objects.requireNonNull(name);
            capabilities = freezeCapabilities(capabilities);
        }

        /**
         * Reads Standard JMAP wire property {@code name} under the Core capability
         * ({@code urn:ietf:params:jmap:core}, RFC 8620 §2).
         *
         * @return the user-visible account label
         */
        public String name() {
            return name;
        }

        /**
         * Reads Standard JMAP wire property {@code isPersonal} under the Core capability
         * ({@code urn:ietf:params:jmap:core}, RFC 8620 §2).
         *
         * @return whether the account belongs to the authenticated user
         */
        public boolean personal() {
            return personal;
        }

        /**
         * Reads Standard JMAP wire property {@code isReadOnly} under the Core capability
         * ({@code urn:ietf:params:jmap:core}, RFC 8620 §2).
         *
         * @return whether all data in this account is read-only
         */
        public boolean readOnly() {
            return readOnly;
        }

        /**
         * Reads Standard JMAP wire property {@code accountCapabilities} under the Core capability
         * ({@code urn:ietf:params:jmap:core}, RFC 8620 §2).
         *
         * @return the immutable capability parameters available on this account, indexed by URI
         */
        public Map<String, Map<String, Object>> capabilities() {
            return capabilities;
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
