package de.neitzel.fx.docking;

/** Outcome of a synchronous docking operation. */
public sealed interface ActionResult {
    /** Reports that the requested workspace action changed the layout. */
    record Applied() implements ActionResult { }
    /** Reports that the workspace already satisfies the requested action. */
    record NoChange() implements ActionResult { }
    /**
     * Describes a workspace action refused during validation.
     *
     * @param failure exception explaining the unsuccessful operation
     */
    record Rejected(DockFailure failure) implements ActionResult { }
}
