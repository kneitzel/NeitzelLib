package de.neitzel.fx.docking;

/** Final application decision after saving or retrying the pre-close snapshot. */
public enum ShutdownDecision {
    /** Approves the pending shutdown request. */
    PROCEED,
    /** Cancels the pending operation. */
    CANCEL }
