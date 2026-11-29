package de.neitzel.fx.docking;

import java.util.List;
import java.util.Objects;

/** Immutable description of the Dockables covered by the running close request.
 * @param kind discriminator selecting the applicable representation
 * @param dockableIds stable docking identifiers in tab order
 */
public record CloseScope(Kind kind, List<DockableId> dockableIds) {
    /**
     * Creates the close scope with discriminator selecting the applicable representation, stable docking identifiers in tab order.
     *
     * @param kind discriminator selecting the applicable representation
     * @param dockableIds stable docking identifiers in tab order
     */
    public CloseScope {
        Objects.requireNonNull(kind, "kind");
        dockableIds = List.copyOf(dockableIds);
    }

    /** The entry point that requested consent. */
    public enum Kind {
        /** The request covers a single dockable tab. */
        TAB,
        /** The close request covers one detached workspace window. */
        FLOATING_WINDOW,
        /** Closure was requested for the main workspace window. */
        MAIN_WINDOW,
        /** The request covers the manager's dockables and lifecycle. */
        MANAGER_ONLY }
}
