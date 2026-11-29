package de.neitzel.net.jmap;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.Getter;
import lombok.experimental.Accessors;

/** Standard JMAP Core Response envelope (RFC 8620 §3.4, {@code urn:ietf:params:jmap:core}). */
@Accessors(fluent = true)
public final class JmapResponse {
    /** Method responses in their original wire order.
     * -- GETTER --
     * Reads Standard JMAP Core wire member {@code methodResponses} (RFC 8620 §3.4).
     * @return every invocation in wire order, including implicit responses and method errors
     */
    @Getter
    private final List<JmapInvocation> methodResponses;
    /**
     * Reads Standard JMAP Core wire member {@code sessionState} (RFC 8620 §3.4).
     * @return current opaque Session revision
     */
    @Getter
    private final String sessionState;
    /**
     * Reads Standard JMAP Core wire member {@code createdIds} (RFC 8620 §3.4).
     * @return creation-ID mappings returned by the server, null if omitted
     */
    @Getter
    private final Map<String, String> createdIds;

    /**
     * Decodes ordered method responses and session state from the wire object.
     * @param object parsed JSON object
     * @throws IllegalArgumentException if a method response is not a three-element invocation
     */
    private JmapResponse(JsonObject object) {
        var parsed = new ArrayList<JmapInvocation>();
        for (var element : object.getAsJsonArray("methodResponses")) {
            JsonArray tuple = element.getAsJsonArray();
            if (tuple.size() != 3) throw new IllegalArgumentException("Invalid Invocation");
            parsed.add(new JmapInvocation(JmapJson.string(tuple.get(0)),
                    JmapJson.map(tuple.get(1).getAsJsonObject(), JmapJson::value),
                    JmapJson.string(tuple.get(2))));
        }
        methodResponses = List.copyOf(parsed);
        sessionState = JmapJson.string(object.get("sessionState"));
        createdIds = object.has("createdIds")
                ? JmapJson.map(object.getAsJsonObject("createdIds"), JmapJson::string) : null;
    }

    /**
     * Validates a JMAP response envelope and classifies malformed input as an I/O failure.
     * @param body HTTP payload
     * @return decoded method responses
     * @throws IOException if reading or validating the wire data fails
     */
    static JmapResponse parse(String body) throws IOException {
        try {
            return new JmapResponse(JmapJson.CODEC.fromJson(body, JsonObject.class));
        } catch (RuntimeException malformed) {
            throw new IOException("Invalid JMAP Response envelope");
        }
    }
}
