package de.neitzel.fx.example.docking;

import javafx.application.Application;

/** Plain Java launcher for the FXML overlay example. */
public final class OverlayDockingMain {
    /** Initializes the overlay docking main. */
    private OverlayDockingMain() { }

    /**
     * Starts the JavaFX example through its application launcher.
     *
     * @param args arguments passed by the launcher
     */
    public static void main(String[] args) {
        Application.launch(OverlayDockingApp.class, args);
    }
}
