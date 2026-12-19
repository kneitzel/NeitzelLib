package de.neitzel.lib.nativebindings;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.layout.HBox;

/** Component and Row whose body is supplied by its sibling fx:root document. */
public final class VisitRow extends HBox {

    /** The fixture framework assigns one Visit to each row. */
    private final ObjectProperty<Object> visit = new SimpleObjectProperty<>(this, "model");

    /** Creates the row before its FXML loads. */
    public VisitRow() {}

    /**
     * Exposes the Model property used by NeitzelLib's Component loader.
     * @return the Model property
     */
    public ObjectProperty<Object> modelProperty() {
        return visit;
    }
}
