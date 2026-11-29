package de.neitzel.fx.docking;

/** Identity of a window managed by a docking manager.
 * @param value stable string used to identify this docking element
 */
public record DockWindowId(String value) {
    /**
     * Creates the dock window id with value to read or apply.
     *
     * @param value stable string used to identify this docking element
     */
    public DockWindowId {
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Window ID must not be blank");
    }
}
