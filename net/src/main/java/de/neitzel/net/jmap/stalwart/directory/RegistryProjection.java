package de.neitzel.net.jmap.stalwart.directory;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;

/** Intersects the known safe directory fields with the authenticated server's schema. */
final class RegistryProjection {
    private final JsonObject fields;
    private final JsonObject schemas;

    RegistryProjection(String json) {
        if (json == null) {
            fields = null;
            schemas = null;
        } else {
            try {
                var document = JsonParser.parseString(json).getAsJsonObject();
                fields = document.getAsJsonObject("fields");
                schemas = document.getAsJsonObject("schemas");
                if (fields == null || schemas == null) throw new IllegalArgumentException();
            } catch (RuntimeException invalid) {
                throw new IllegalArgumentException("Missing Stalwart registry schema definitions");
            }
        }
    }

    String activation(String type, String legacy) {
        if (fields == null || has(type, "enable")) return "enable";
        return has(type, legacy) ? legacy : null;
    }

    List<String> properties(String type, String... allowed) {
        var projection = new ArrayList<String>();
        for (String property : allowed) {
            if (property != null && ("id".equals(property) || "@type".equals(property)
                    || fields == null || has(type, property))) projection.add(property);
        }
        return projection;
    }

    private boolean has(String type, String property) {
        var definition = schemas.getAsJsonObject(type);
        if (definition == null) return false;
        if (definition.has("variants")) {
            for (var variant : definition.getAsJsonArray("variants")) {
                // A unit variant has a discriminator but no field schema.
                var name = variant.getAsJsonObject().get("schemaName");
                if (name != null && hasField(name.getAsString(), property)) return true;
            }
            return false;
        }
        var name = definition.get("schemaName");
        return name != null && hasField(name.getAsString(), property);
    }

    private boolean hasField(String schemaName, String property) {
        var group = fields.getAsJsonObject(schemaName);
        return group != null && group.has("properties") && group.getAsJsonObject("properties").has(property);
    }
}
