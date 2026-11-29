package de.neitzel.fx.docking;

import java.util.Optional;

/** Application placement policy; evaluating it must not change the layout. */
@FunctionalInterface
public interface PlacementRule {
    /** Empty permits placement; a failure rejects it with an application explanation.
     * @param dockable content registered with the docking workspace
     * @param destination requested destination for the operation
     * @return reason to refuse placement when the rule rejects the proposed destination
     */
    Optional<DockFailure> check(Dockable dockable, ResolvedDockTarget destination);
}
