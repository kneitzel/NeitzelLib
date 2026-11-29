package de.neitzel.fx.example.docking;

import javafx.application.Application;

/** Plain Java launcher for the asynchronous close example. */
public final class CloseDockingMain {
    /** Initializes the close docking main. */
    private CloseDockingMain() { }

    /**
     * Starts the JavaFX example through its application launcher.
     *
     * @param args arguments passed by the launcher
     */
    public static void main(String[] args) {
        Application.launch(CloseDockingApp.class, args);
    }
}
