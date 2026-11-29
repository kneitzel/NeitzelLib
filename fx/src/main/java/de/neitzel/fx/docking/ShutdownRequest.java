package de.neitzel.fx.docking;

/** Immutable pre-close state passed after every Dockable has consented.
 * @param snapshot state captured before subsequent changes
 * @param reason explanation shown when the operation cannot proceed
 */
public record ShutdownRequest(LayoutSnapshot snapshot, ShutdownReason reason) {
    /**
     * Creates the shutdown request with state captured before subsequent changes, explanation shown when the operation cannot proceed.
     *
     * @param snapshot state captured before subsequent changes
     * @param reason explanation shown when the operation cannot proceed
     */
    public ShutdownRequest {
        java.util.Objects.requireNonNull(snapshot, "snapshot");
        java.util.Objects.requireNonNull(reason, "reason");
    }
}
