package de.neitzel.fx.docking;

/** A named initial destination, containing either a group or a binary split. */
public sealed interface DockLayoutNode permits DockGroupDefinition, DockSplitDefinition {
    /**
     * Reads stable group or area identifier used when resolving placements.
     *
     * @return stable group or area identifier used when resolving placements
     */
    String getDestinationId();
    /**
     * Updates stable group or area identifier used when resolving placements.
     *
     * @param id identifier used to look up this entry
     */
    void setDestinationId(String id);
}
