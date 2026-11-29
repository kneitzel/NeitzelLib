package de.neitzel.fx.view.managed;

import javafx.fxml.FXML;
import javafx.scene.control.TextField;
import lombok.Getter;


/** Supplies the view controller fixture for {@code ViewController}. */
public class ViewController implements AutoCloseable {


    /** Supplies the registry fixture for {@code ViewController}. */
    public static class Registry {

        /** Most recent controller constructed by the FXML fixture. */
        @Getter
        private ViewController lastCreated;


        /** Creates a registry instance. */
        public Registry() {
        }
    }

    /** Test registry supplying the controller's dependencies. */
    private final Registry registry;

    /** FXML-injected {@code TextField} for Control holding the editor's current text. */
    @FXML
    @Getter
    private TextField input;

    /** Number of times the controller's release callback has run. */
    @Getter
    private int closeCount;


    /**
     * Initializes the view controller fixture for {@code ViewController}.
     *
     * @param registry test registry supplying the controller's dependencies
     */
    public ViewController(Registry registry) {
        this.registry = registry;
    }

    /** Connects the test controller to its FXML-injected controls after loading. */
    @FXML
    public void initialize() {
        registry.lastCreated = this;
        input.setUserData(this);
    }

    /** Records a dispatched action for the controller fixture. */
    @FXML
    public void onAction() {
        input.setText("Handled");
    }

    /** {@inheritDoc} */
    @Override
    public void close() {
        closeCount++;
    }
}
