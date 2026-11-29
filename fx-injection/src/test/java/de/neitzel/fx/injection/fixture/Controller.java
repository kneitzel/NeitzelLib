package de.neitzel.fx.injection.fixture;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import javafx.scene.control.Label;
import javafx.fxml.FXML;
import lombok.Getter;

/** Supplies the controller fixture for {@code Controller}. */
@Singleton
public final class Controller implements AutoCloseable {
    /** Scope recording acquisition and release of fixture instances. */
    @Getter
    private final Lifecycle lifecycle;

    /** FXML-injected {@code Label} for caption. */
    @FXML
    private Label caption;

    /**
     * Initializes the controller fixture for {@code Controller}.
     *
     * @param lifecycle scope recording acquisition and release of fixture instances
     */
    @Inject
    public Controller(Lifecycle lifecycle) {
        this.lifecycle = lifecycle;
        lifecycle.opened(this);
    }

    /** Connects the test controller to its FXML-injected controls after loading. */
    @FXML
    private void initialize() {
        caption.setUserData(this);
    }

    /** {@inheritDoc} */
    @Override
    public void close() {
        lifecycle.closed(this);
    }
}
