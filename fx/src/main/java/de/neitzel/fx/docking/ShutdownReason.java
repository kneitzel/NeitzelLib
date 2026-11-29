package de.neitzel.fx.docking;

/** Distinguishes closing the main window from replacing its embedded manager. */
public enum ShutdownReason {
    /** Closure was requested for the main workspace window. */
    MAIN_WINDOW,
    /** The request covers the manager's dockables and lifecycle. */
    MANAGER_ONLY }
