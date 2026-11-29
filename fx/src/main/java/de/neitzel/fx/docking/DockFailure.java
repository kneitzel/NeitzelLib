package de.neitzel.fx.docking;

/** Machine-readable rejection with optional affected identity and technical cause.
 * @param code stable classification of the requested outcome
 * @param dockableId stable identifier of the dockable involved
 * @param message diagnostic text to present to the caller
 * @param cause exception explaining the unsuccessful operation
 * @param messageKey resource key describing the docking failure
 */
public record DockFailure(Code code, DockableId dockableId, String message, Throwable cause, String messageKey) {
    /** Preserves the direct-message form for failures without an application resource key.
     * @param code stable classification of the requested outcome
     * @param dockableId stable identifier of the dockable involved
     * @param message diagnostic text to present to the caller
     * @param cause exception explaining the unsuccessful operation
     */
    public DockFailure(Code code, DockableId dockableId, String message, Throwable cause) {
        this(code, dockableId, message, cause, null);
    }

    /** Stable classification of docking validation, callback and resource failures. */
    public enum Code {
        /** The application's shutdown callback failed. */
        SHUTDOWN_CALLBACK_FAILED,
        /** The requested operation targets a disposed docking manager. */
        MANAGER_CLOSED,
        /** Another layout change currently protects the target workspace. */
        LAYOUT_CHANGE_IN_PROGRESS,
        /** This restore requires a workspace with no existing dockables. */
        RESTORE_REQUIRES_EMPTY_MANAGER,
        /** The stored layout uses an unsupported format revision. */
        UNSUPPORTED_SNAPSHOT_VERSION,
        /** The saved layout contains inconsistent structure or references. */
        INVALID_SNAPSHOT,
        /** The runtime cannot represent a feature used by the saved workspace. */
        UNSUPPORTED_SNAPSHOT_FEATURE,
        /** Resolving or constructing the requested dockable failed. */
        DOCKABLE_LOAD_FAILED,
        /** The workspace could not find content for the requested identifier. */
        MISSING_DOCKABLE,
        /** The proposed settings violate a group configuration constraint. */
        INVALID_GROUP_CONFIGURATION,
        /** The group definition prevents collapsing this group. */
        COLLAPSE_DISABLED,
        /** The group's placement policy disallows this split direction. */
        SPLIT_DISABLED,
        /** The available geometry cannot fit the proposed split. */
        SPLIT_TOO_SMALL,
        /** The destination can no longer be resolved in the workspace. */
        TARGET_NOT_FOUND,
        /** The relative tab insertion refers to an unknown dockable. */
        REFERENCE_TAB_NOT_FOUND,
        /** The workspace could not find content for the requested identifier. */
        DOCKABLE_NOT_FOUND,
        /** The proposed content is already attached to a parent. */
        CONTENT_ALREADY_ATTACHED,
        /** The applicable placement rules refuse the requested destination. */
        PLACEMENT_REJECTED,
            /** A placement check failed while evaluating the proposed move. */
            PLACEMENT_CHECK_FAILED,
            /** The supplied content identity differs from the requested identifier. */
            ID_MISMATCH,
            /** A dockable factory failed while constructing its result. */
            FACTORY_FAILED,
            /** The content's placement policy restricts it to the primary window. */
            MAIN_WINDOW_ONLY,
        /** A pending close protects the targeted workspace state. */
        CLOSE_IN_PROGRESS,
            /** A close decision callback threw or completed exceptionally. */
            CLOSE_CHECK_FAILED,
            /** A resource cleanup callback failed while releasing docking content. */
            CLEANUP_FAILED,
            /** The requested detached window rectangle is invalid. */
            INVALID_WINDOW_BOUNDS,
            /** The detached window could not be constructed. */
            WINDOW_CREATION_FAILED }
}
