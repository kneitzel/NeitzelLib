package de.neitzel.fx.example.docking.mvvm;

import javafx.application.Application;

/** Classpath launcher that does not extend JavaFX Application. */
public final class MvvmDockingMain {
    /** Initializes the mvvm docking main. */
    private MvvmDockingMain() { }

    /**
     * Starts the JavaFX example through its application launcher.
     *
     * @param args arguments passed by the launcher
     */
    public static void main(String[] args) { Application.launch(MvvmDockingApp.class, args); }
}
