package de.neitzel.fx.example.docking.workspace;

import javafx.application.Application;

/** Launcher: --store=/absolute/path/workspace.json [java] [mvvm]. */
public final class ReferenceWorkspaceMain {
    /** Initializes the reference workspace main. */
    private ReferenceWorkspaceMain() { }
    /**
     * Starts the JavaFX example through its application launcher.
     *
     * @param args arguments passed by the launcher
     */
    public static void main(String[] args) { Application.launch(ReferenceWorkspaceApp.class, args); }
}
