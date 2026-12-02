package de.neitzel.fx.example.rdp;

import javafx.application.Application;

/** Classpath launcher for the JavaFX RDP example. */
public final class RdpLauncher {
    /** Utility class. */
    private RdpLauncher() {
    }

    /**
     * Starts the RDP example from the classpath or packaged app image.
     * @param args JavaFX application arguments
     */
    public static void main(String[] args) {
        Application.launch(RdpExample.class, args);
    }
}
