package de.neitzel.fx.docking;

/** Whether an open group reserves layout space or temporarily covers nearby content. */
public enum DockGroupMode {
    /** The group occupies a reserved part of the docking layout. */
    DOCKED,
    /** The group can reveal content over the main docking surface. */
    OVERLAY }
