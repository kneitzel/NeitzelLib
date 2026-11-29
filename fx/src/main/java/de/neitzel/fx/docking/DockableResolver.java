package de.neitzel.fx.docking;

/** Prepares fresh application content for a stored Dockable identity. */
@FunctionalInterface
public interface DockableResolver {
    /**
     * Supplies fresh content or an explicit missing or failed outcome for a saved identifier.
     *
     * @param id identifier used to look up this entry
     * @return fresh content or an explicit missing or failed outcome for a saved identifier
     */
    DockableResolution resolve(DockableId id);
}
