package de.neitzel.fx.example.docking;

import javafx.application.Application;

/** Plain Java launcher for native cross-window tab dragging. */
public final class NativeDragDockingMain {
    /** Initializes the native drag docking main. */
    private NativeDragDockingMain() { }

    /**
     * Starts the JavaFX example through its application launcher.
     *
     * @param args arguments passed by the launcher
     */
    public static void main(String[] args) {
        Application.launch(NativeDragDockingApp.class, args);
    }
}
