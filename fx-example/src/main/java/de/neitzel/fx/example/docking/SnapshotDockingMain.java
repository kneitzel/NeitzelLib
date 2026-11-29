package de.neitzel.fx.example.docking;

import javafx.application.Application;

/** Plain classpath launcher for the snapshot example. */
public final class SnapshotDockingMain {
    /** Initializes the snapshot docking main. */
    private SnapshotDockingMain() { }
    /**
     * Starts the JavaFX example through its application launcher.
     *
     * @param args arguments passed by the launcher
     */
    public static void main(String[] args) { Application.launch(SnapshotDockingApp.class, args); }
}
