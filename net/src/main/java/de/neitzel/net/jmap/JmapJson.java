package de.neitzel.net.jmap;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.Strictness;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** JSON codec and immutable Java representation shared by JMAP wire objects. */
final class JmapJson {
    /** Strict JSON codec shared by the JMAP envelope parsers. */
    static final Gson CODEC = new GsonBuilder().setStrictness(Strictness.STRICT).serializeNulls().create();

    /** Keeps this collection of static operations uninstantiable. */
    private JmapJson() {}

    /**
     * Checks that a JSON element holds a string.
     * @param value wire value to inspect
     * @return the string value
     * @throws IllegalArgumentException if the value is absent or is not a JSON string
     */
    static String string(JsonElement value) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("Expected a string in the JMAP Session");
        }
        return value.getAsString();
    }

    /**
     * Converts each JSON property while retaining its key and order.
     * @param object parsed JSON object
     * @param convert decoder for one JSON property
     * @param <T> decoded record type
     * @return immutable mapping of converted values
     */
    static <T> Map<String, T> map(JsonObject object, Function<JsonElement, T> convert) {
        Map<String, T> values = new LinkedHashMap<>();
        object.entrySet().forEach(entry -> values.put(entry.getKey(), convert.apply(entry.getValue())));
        return Collections.unmodifiableMap(values);
    }

    /**
     * Decodes a JSON subtree into immutable Java collections and scalar values.
     * @param json serialized JSON document
     * @return decoded value, including null for JSON null
     */
    static Object value(JsonElement json) {
        if (json.isJsonNull()) return null;
        if (json.isJsonObject()) return map(json.getAsJsonObject(), JmapJson::value);
        if (json.isJsonArray()) return json.getAsJsonArray().asList().stream().map(JmapJson::value).toList();
        var primitive = json.getAsJsonPrimitive();
        if (primitive.isNumber()) return primitive.getAsBigDecimal();
        if (primitive.isBoolean()) return primitive.getAsBoolean();
        return primitive.getAsString();
    }

    /**
     * Encodes a frozen wire value without looking up adapters for its Java collection classes.
     * @param value value from the JMAP JSON data model
     * @return JSON tree retaining member order, order of array items and explicit nulls
     * @throws IllegalArgumentException if the value cannot be represented as JSON
     */
    static JsonElement element(Object value) {
        return switch (value) {
            case null -> JsonNull.INSTANCE;
            case Map<?, ?> object -> {
                var result = new JsonObject();
                object.forEach((key, child) -> result.add((String) key, element(child)));
                yield result;
            }
            case List<?> array -> {
                var result = new JsonArray();
                array.forEach(child -> result.add(element(child)));
                yield result;
            }
            case String text -> new JsonPrimitive(text);
            case Boolean bool -> new JsonPrimitive(bool);
            case Number number -> new JsonPrimitive(number);
            default -> throw new IllegalArgumentException("Unsupported JSON value");
        };
    }

    /**
     * Copies a JSON object recursively and validates its keys.
     * @param source JSON object supplied by the caller
     * @return immutable snapshot
     * @throws IllegalArgumentException if a key is not a string or a value cannot be represented as JSON
     */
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

    /**
     * Validates and snapshots one value in the supported JSON data model.
     * @param value wire value to inspect
     * @return immutable equivalent
     * @throws IllegalArgumentException if the value is outside the supported JSON model
     */
    private static Object freeze(Object value) {
        if (value instanceof Map<?, ?> object) return freezeMap(object);
        if (value instanceof java.util.List<?> array) return array.stream().map(JmapJson::freeze).toList();
        if (value == null || value instanceof String || value instanceof Boolean) return value;
        if (value instanceof Number number) return new java.math.BigDecimal(number.toString());
        throw new IllegalArgumentException("Unsupported JSON value");
    }
}
