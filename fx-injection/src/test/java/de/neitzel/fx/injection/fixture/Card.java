package de.neitzel.fx.injection.fixture;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.layout.VBox;

/** Supplies the card fixture for {@code Card}. */
@Singleton
public final class Card extends VBox implements AutoCloseable {
    /** Scope recording acquisition and release of fixture instances. */
    private final Lifecycle lifecycle;
    /** Application object represented by the view or result row. */
    private final ObjectProperty<Entry> model = new SimpleObjectProperty<>(this, "model");

    /**
     * Initializes the card fixture for {@code Card}.
     *
     * @param lifecycle scope recording acquisition and release of fixture instances
     */
    @Inject
    public Card(Lifecycle lifecycle) {
        this.lifecycle = lifecycle;
        lifecycle.opened(this);
    }

    /**
     * Exposes application object represented by the view or result row for JavaFX observation and binding.
     *
     * @return observable application object represented by the view or result row
     */
    public ObjectProperty<Entry> modelProperty() { return model; }

    /**
     * Reads application object represented by the view or result row.
     *
     * @return application object represented by the view or result row
     */
    public Entry getModel() { return model.get(); }

    /**
     * Updates application object represented by the view or result row.
     *
     * @param entry application model or mapped entry supplied to this operation
     */
    public void setModel(Entry entry) { model.set(entry); }

    /** {@inheritDoc} */
    @Override
    public void close() { lifecycle.closed(this); }
}
