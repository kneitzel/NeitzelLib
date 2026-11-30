package de.neitzel.fx.example.grid;

import javafx.application.Application;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.nio.file.Path;

/** Standalone entry point; resources are application-owned and released on shutdown. */
public final class ProductGridApp extends Application {

    /** Creates an instance of {@code ProductGridApp}. */
    public ProductGridApp() {}

    /** Product data sources owned by the running example. */
    private ProductCatalog catalog;
    /** Reference grid demonstration running in the application or fixture. */
    private ProductGridDemo demo;

    /**
     * Initializes the resources used by the product grid example.
     *
     * @throws Exception if the underlying operation fails
     */
    public void init() throws Exception {
        catalog = new ProductCatalog(10000);
    }

    /**
     * Creates the product grid scene and shows the application stage.
     *
     * @param stage JavaFX stage hosting the interaction
     */
    public void start(Stage stage) {
        demo =
                new ProductGridDemo(
                        catalog,
                        Path.of(
                                System.getProperty("user.home"),
                                ".neitzellib-example",
                                "products-setup.json"));
        var scene = new Scene(demo, 1120, 820);
        demo.install(scene);
        stage.setScene(scene);
        stage.setTitle("DataGrid — Memory and H2");
        stage.show();
    }

    /** Releases grid, persistence and catalog resources at shutdown. */
    public void stop() {
        DemoResources.closeAll(demo, catalog);
    }
}
