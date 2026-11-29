package de.neitzel.fx.docking;

/** Stable application identity of one Dockable.
 * @param value stable string used to identify this docking element
 */
public record DockableId(String value) {
    /**
     * Creates the dockable id with value to read or apply.
     *
     * @param value stable string used to identify this docking element
     */
    public DockableId {
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Dockable ID must not be blank");
    }
}
