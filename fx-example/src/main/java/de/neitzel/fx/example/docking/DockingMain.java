package de.neitzel.fx.example.docking;

import javafx.application.Application;

/** Plain launcher for the docking example; pass --fxml to load the equivalent FXML layout. */
public final class DockingMain {
    /** Initializes the docking main. */
    private DockingMain() { }

    /**
     * Starts the JavaFX example through its application launcher.
     *
     * @param args arguments passed by the launcher
     */
    public static void main(String[] args) {
        Application.launch(DockingApp.class, args);
    }
}
