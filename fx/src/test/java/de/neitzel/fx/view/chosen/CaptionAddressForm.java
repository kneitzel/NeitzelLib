package de.neitzel.fx.view.chosen;

import de.neitzel.fx.view.ViewModelClass;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.layout.VBox;

/**
 * Component that names {@link StreetTitleViewModel} for the address it shows.
 */

@ViewModelClass(StreetTitleViewModel.class)
public class CaptionAddressForm extends VBox {

    /** Creates the CaptionAddressForm fixture. */
    public CaptionAddressForm() {}

    /**
     * Returns the model property a parent view sets with a direct binding.
     * <p>
     * The model this component edits. A parent view or a repeat sets it once.
     * The public property is writable and is observed on the JavaFX application thread.
     */
    private final ObjectProperty<Object> model = new SimpleObjectProperty<>(this, "model");

    public ObjectProperty<Object> modelProperty() {
        return model;
    }

    /**
     * Returns the address this component shows.
     *
     * @return the address, or {@code null} when none is set
     */
    public Object getModel() {
        return model.get();
    }

    /**
     * Sets the address this component shows.
     *
     * @param model the address
     */
    public void setModel(Object model) {
        this.model.set(model);
    }
}
