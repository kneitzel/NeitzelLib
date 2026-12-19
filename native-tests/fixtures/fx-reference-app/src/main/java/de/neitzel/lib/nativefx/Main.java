package de.neitzel.lib.nativefx;

import javafx.application.Application;

/** Starts the JavaFX application from a plain classpath entry point. */
public final class Main {

    /** Prevents construction of the launcher. */
    private Main() {}

    /**
     * Opens the reference window.
     *
     * @param args application arguments forwarded to JavaFX
     */
    public static void main(String[] args) {
        Application.launch(FxReferenceApp.class, args);
    }
}
