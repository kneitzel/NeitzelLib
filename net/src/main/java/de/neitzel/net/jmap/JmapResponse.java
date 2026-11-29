package de.neitzel.net.jmap;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Standard JMAP Core Response envelope (RFC 8620 §3.4, {@code urn:ietf:params:jmap:core}). */
public final class JmapResponse {
    private final List<JmapInvocation> responses;
    private final String sessionState;
    private final Map<String, String> createdIds;

    private JmapResponse(JsonObject object) {
        var parsed = new ArrayList<JmapInvocation>();
        for (var element : object.getAsJsonArray("methodResponses")) {
            JsonArray tuple = element.getAsJsonArray();
            if (tuple.size() != 3) throw new IllegalArgumentException("Invalid Invocation");
            parsed.add(new JmapInvocation(JmapJson.string(tuple.get(0)),
                    JmapJson.map(tuple.get(1).getAsJsonObject(), JmapJson::value),
                    JmapJson.string(tuple.get(2))));
        }
        responses = List.copyOf(parsed);
        sessionState = JmapJson.string(object.get("sessionState"));
        createdIds = object.has("createdIds")
                ? JmapJson.map(object.getAsJsonObject("createdIds"), JmapJson::string) : null;
    }

    /**
     * Reads Standard JMAP Core wire member {@code methodResponses} (RFC 8620 §3.4).
     * @return every invocation in wire order, including implicit responses and method errors
     */
    public List<JmapInvocation> methodResponses() { return responses; }

    /**
     * Reads Standard JMAP Core wire member {@code sessionState} (RFC 8620 §3.4).
     * @return current opaque Session revision
     */
    public String sessionState() { return sessionState; }

    /**
     * Reads Standard JMAP Core wire member {@code createdIds} (RFC 8620 §3.4).
     * @return creation-ID mappings returned by the server, null if omitted
     */
    public Map<String, String> createdIds() { return createdIds; }

    static JmapResponse parse(String body) throws IOException {
        try {
            return new JmapResponse(JmapJson.CODEC.fromJson(body, JsonObject.class));
        } catch (RuntimeException malformed) {
            throw new IOException("Invalid JMAP Response envelope");
        }
    }
}
