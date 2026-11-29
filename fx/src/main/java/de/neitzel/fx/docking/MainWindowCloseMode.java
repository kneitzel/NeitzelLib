package de.neitzel.fx.docking;

/** Selects who handles and finally closes the main Stage. */
public enum MainWindowCloseMode {
    /** Lets the manager coordinate main-window closure automatically. */
    AUTOMATIC,
    /** Lets the application coordinate main-window close with its own shutdown policy. */
    APPLICATION_COORDINATED }
