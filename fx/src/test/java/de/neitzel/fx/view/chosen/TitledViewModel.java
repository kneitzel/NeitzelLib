package de.neitzel.fx.view.chosen;

import de.neitzel.fx.view.ViewModel;
import de.neitzel.fx.view.fixture.Person;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

/**
 * ViewModel subclass that adds a title property taken from the Model's name.
 */
public class TitledViewModel extends ViewModel {

    /**
     * Returns the title property a binding element addresses by name.
     * <p>
     * The title this view model adds beside the model attributes.
     * The public property is writable and is observed on the JavaFX application thread.
     */
    private final StringProperty title = new SimpleStringProperty();

    /**
     * Builds a ViewModel and sets the title from the person's name.
     *
     * @param model the Model instance
     */
    public TitledViewModel(Object model) {
        super(model);
        Person person = (Person) model;
        title.set("titled-" + person.getName());
    }

    public StringProperty titleProperty() {
        return title;
    }
}
