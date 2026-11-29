package de.neitzel.fx.example.docking;

import javafx.application.Application;

/** Plain Java launcher for the floating editor example. */
public final class FloatingDockingMain {
    /** Initializes the floating docking main. */
    private FloatingDockingMain() { }

    /**
     * Starts the JavaFX example through its application launcher.
     *
     * @param args arguments passed by the launcher
     */
    public static void main(String[] args) {
        Application.launch(FloatingDockingApp.class, args);
    }
}
