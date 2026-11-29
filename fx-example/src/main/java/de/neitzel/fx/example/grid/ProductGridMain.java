package de.neitzel.fx.example.grid;

/** Classpath launcher separate from Application for JavaFX startup. */
public final class ProductGridMain {
    /** Initializes the product grid main. */
    private ProductGridMain() {}

    /**
     * Starts the JavaFX example through its application launcher.
     *
     * @param args arguments passed by the launcher
     */
    public static void main(String[] args) {
        javafx.application.Application.launch(ProductGridApp.class, args);
    }
}
