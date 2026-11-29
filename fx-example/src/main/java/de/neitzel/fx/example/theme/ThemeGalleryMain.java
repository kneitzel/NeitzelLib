package de.neitzel.fx.example.theme;

/** Starts the theme gallery from a classpath application launcher. */
public final class ThemeGalleryMain {
    /** Initializes the theme gallery main. */
    private ThemeGalleryMain() {}

    /**
     * Starts the JavaFX example through its application launcher.
     *
     * @param args arguments passed by the launcher
     */
    public static void main(String[] args) {
        javafx.application.Application.launch(ThemeGalleryApp.class, args);
    }
}
