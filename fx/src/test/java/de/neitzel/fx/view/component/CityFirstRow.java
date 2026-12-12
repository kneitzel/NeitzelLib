package de.neitzel.fx.view.component;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.layout.HBox;

/**
 * A Row that lays city out before street.
 */

public class CityFirstRow extends HBox {

    /**
     * The visit this row shows.
     * The public property is writable and is observed on the JavaFX application thread.
     */
    private final ObjectProperty<Object> model = new SimpleObjectProperty<>(this, "model");

    /**
     * Creates a row.
     */

    public CityFirstRow() {
    }

    public ObjectProperty<Object> modelProperty() {
        return model;
    }

    /**
     * Returns the visit this row shows.
     *
     * @return the visit, or {@code null}
     */
    public Object getModel() {
        return model.get();
    }
}
