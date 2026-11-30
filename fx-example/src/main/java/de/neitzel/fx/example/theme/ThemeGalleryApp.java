package de.neitzel.fx.example.theme;

import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

/** Launches the interactive gallery of themed JavaFX controls. */
public final class ThemeGalleryApp extends Application {

    /** Creates an instance of {@code ThemeGalleryApp}. */
    public ThemeGalleryApp() {}

    /** Controls and theme registrations owned by the gallery application. */
    private ThemeGallery gallery;

    /**
     * Installs the theme gallery and shows the application stage.
     *
     * @param stage JavaFX stage hosting the interaction
     */
    public void start(Stage stage) {
        gallery = new ThemeGallery();
        Scene scene = new Scene(gallery, 920, 900);
        gallery.install(scene);
        stage.setTitle("NeitzelLib theme gallery");
        stage.setScene(scene);
        stage.show();
    }

    /** Closes the theme gallery and releases its registrations. */
    public void stop() {
        if (gallery != null) gallery.close();
    }
}
