package de.neitzel.fx.view.chosen;

import de.neitzel.fx.view.ViewModel;
import de.neitzel.fx.view.fixture.Address;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

/**
 * ViewModel for an address that adds a caption taken from the street.
 */
public class StreetTitleViewModel extends ViewModel {

    /**
     * Returns the caption property a binding element addresses by name.
     * <p>
     * The caption this view model adds for the street.
     * The public property is writable and is observed on the JavaFX application thread.
     */
    private final StringProperty caption = new SimpleStringProperty();

    /**
     * Builds a ViewModel and sets the caption from the address street.
     *
     * @param model the address
     */
    public StreetTitleViewModel(Object model) {
        super(model);
        Address address = (Address) model;
        caption.set("caption-" + address.getStreet());
    }

    public StringProperty captionProperty() {
        return caption;
    }
}
