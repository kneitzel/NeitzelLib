package de.neitzel.net.jmap;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.Strictness;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/** JSON codec and immutable Java representation shared by JMAP wire objects. */
final class JmapJson {
    static final Gson CODEC = new GsonBuilder().setStrictness(Strictness.STRICT).serializeNulls().create();

    private JmapJson() {}

    static String string(JsonElement value) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("Expected a string in the JMAP Session");
        }
        return value.getAsString();
    }

    static <T> Map<String, T> map(JsonObject object, Function<JsonElement, T> convert) {
        Map<String, T> values = new LinkedHashMap<>();
        object.entrySet().forEach(entry -> values.put(entry.getKey(), convert.apply(entry.getValue())));
        return Collections.unmodifiableMap(values);
    }

    static Object value(JsonElement json) {
        if (json.isJsonNull()) return null;
        if (json.isJsonObject()) return map(json.getAsJsonObject(), JmapJson::value);
        if (json.isJsonArray()) return json.getAsJsonArray().asList().stream().map(JmapJson::value).toList();
        var primitive = json.getAsJsonPrimitive();
        if (primitive.isNumber()) return primitive.getAsBigDecimal();
        if (primitive.isBoolean()) return primitive.getAsBoolean();
        return primitive.getAsString();
    }

    static Map<String, Object> freezeMap(Map<?, ?> source) {
        Map<String, Object> result = new LinkedHashMap<>();
        source.forEach((key, value) -> {
            if (!(key instanceof String name)) {
                throw new IllegalArgumentException("JSON object keys must be strings");
            }
            result.put(name, freeze(value));
        });
        return Collections.unmodifiableMap(result);
    }

    private static Object freeze(Object value) {
        if (value instanceof Map<?, ?> object) return freezeMap(object);
        if (value instanceof java.util.List<?> array) return array.stream().map(JmapJson::freeze).toList();
        if (value == null || value instanceof String || value instanceof Boolean) return value;
        if (value instanceof Number number) return new java.math.BigDecimal(number.toString());
        throw new IllegalArgumentException("Unsupported JSON value");
    }
}
