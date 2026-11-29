package de.neitzel.net.jmap.stalwart.directory;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;

/** Intersects the known safe directory fields with the authenticated server's schema. */
final class RegistryProjection {
    /** Published property groups indexed by schema name. */
    private final JsonObject fields;
    /** Schema definitions indexed by registry object type. */
    private final JsonObject schemas;

    /**
     * Indexes the published registry schema to select safe property projections.
     * @param json serialized JSON document
     * @throws IllegalArgumentException if the supplied registry schema lacks its definitions
     */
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

    /**
     * Selects the published activation field including legacy spelling when available.
     * @param type registry type whose schema supplies the projection
     * @param legacy activation property used by older schemas
     * @return activation field or null if unavailable
     */
    String activation(String type, String legacy) {
        if (fields == null || has(type, "enable")) return "enable";
        return has(type, legacy) ? legacy : null;
    }

    /**
     * Intersects the requested projection with the fields the registry exposes.
     * @param type registry type whose schema supplies the projection
     * @param allowed candidate property names
     * @return permitted projection in request order
     */
    List<String> properties(String type, String... allowed) {
        var projection = new ArrayList<String>();
        for (String property : allowed) {
            if (property != null && ("id".equals(property) || "@type".equals(property)
                    || fields == null || has(type, property))) projection.add(property);
        }
        return projection;
    }

    /**
     * Looks for a property in the type's schema and its variants.
     * @param type registry type whose schema supplies the projection
     * @param property candidate registry property
     * @return whether the property is published
     */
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

    /**
     * Inspects one named schema property group.
     * @param schemaName registry schema group name
     * @param property candidate registry property
     * @return whether it defines the requested field
     */
    private boolean hasField(String schemaName, String property) {
        var group = fields.getAsJsonObject(schemaName);
        return group != null && group.has("properties") && group.getAsJsonObject("properties").has(property);
    }
}
