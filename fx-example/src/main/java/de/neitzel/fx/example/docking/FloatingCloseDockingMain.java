package de.neitzel.fx.example.docking;

import javafx.application.Application;

/** Plain Java launcher for the floating-window consent example. */
public final class FloatingCloseDockingMain {
    /** Initializes the floating close docking main. */
    private FloatingCloseDockingMain() { }

    /**
     * Starts the JavaFX example through its application launcher.
     *
     * @param args arguments passed by the launcher
     */
    public static void main(String[] args) {
        Application.launch(FloatingCloseDockingApp.class, args);
    }
}
