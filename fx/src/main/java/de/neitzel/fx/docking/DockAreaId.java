package de.neitzel.fx.docking;

/** Stable identity of an application's predefined destination.
 * @param value stable string used to identify this docking element
 */
public record DockAreaId(String value) {
    /**
     * Creates the dock area id with value to read or apply.
     *
     * @param value stable string used to identify this docking element
     */
    public DockAreaId {
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Area ID must not be blank");
    }
}
