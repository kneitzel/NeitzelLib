package de.neitzel.net.jmap.stalwart.directory;

import java.util.Objects;

/**
 * Java reference to a typed object in the current Stalwart registry and management account.
 * Under {@code urn:stalwart:jmap}, Stalwart 1.2.1 specifies each foreign ID's target in its
 * <a href="https://github.com/stalwartlabs/stalwart/blob/v1.2.1/resources/schema/schema.json.gz">object schema</a>.
 * @param type top-level wire type such as {@code x:Account}
 * @param id referenced wire object ID
 */
public record DirectoryReference(String type, String id) {
    /**
     * Builds a reference in the current account's registry.
     * @param type wire type
     * @param id referenced object ID
     * @throws NullPointerException for a missing type or ID
     */
    public DirectoryReference {
        Objects.requireNonNull(type);
        Objects.requireNonNull(id);
    }

    /**
     * Identifies the target type defined by a Stalwart 1.2.1 registry relationship.
     * @return wire type for the next query or get under {@code urn:stalwart:jmap}
     */
    public String type() { return type; }

    /**
     * Retains the opaque Stalwart JMAP ID as supplied by the relationship field.
     * @return object ID for the target type and selected account
     */
    public String id() { return id; }
}
