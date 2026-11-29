package de.neitzel.fx.example.docking;

import javafx.application.Application;

/** Plain launcher for the application-owned shutdown/save workflow. */
public final class ShutdownDockingMain {
    /** Initializes the shutdown docking main. */
    private ShutdownDockingMain() { }
    /**
     * Starts the JavaFX example through its application launcher.
     *
     * @param args arguments passed by the launcher
     */
    public static void main(String[] args) { Application.launch(ShutdownDockingApp.class, args); }
}
