package de.neitzel.fx.docking;

/** Identity of a live tab group.
 * @param value stable string used to identify this docking element
 */
public record DockGroupId(String value) {
    /**
     * Creates the dock group id with value to read or apply.
     *
     * @param value stable string used to identify this docking element
     */
    public DockGroupId {
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Group ID must not be blank");
    }
}
