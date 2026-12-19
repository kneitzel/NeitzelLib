package de.neitzel.lib.nativebindings;

import de.neitzel.fx.view.Command;
import de.neitzel.fx.view.ViewModel;
import de.neitzel.lib.nativebindings.model.Person;
import de.neitzel.lib.nativebindings.model.Visit;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.StringProperty;

/** Exposes the external Person and the command named in FXML. */
public final class DeskViewModel extends ViewModel {

    /** Read-only observation of the stored name. */
    private final ReadOnlyStringWrapper observed = new ReadOnlyStringWrapper();

    /** The command is available after the ordinary handler supplies a different name. */
    private final Command addVisit = new Command(
            Bindings.createBooleanBinding(() -> "Bea".equals(name().get()), name()), this::appendVisit);

    /**
     * Binds the ViewModel to the external Person.
     * @param person the Person being edited
     */
    public DeskViewModel(Person person) {
        super(person);
        observed.bind(name());
    }

    /**
     * Returns the command named by the FXML button.
     * @return command which appends a visible visit
     */
    public Command getAddVisit() {
        return addVisit;
    }

    /**
     * Exposes a read-only source for a toward-view binding.
     * @return the observed name
     */
    public ReadOnlyStringProperty observedNameProperty() {
        return observed.getReadOnlyProperty();
    }

    /**
     * Finds the existing name property wired by the ViewModel.
     * @return the stored name property
     */
    private StringProperty name() {
        return (StringProperty) property("name");
    }

    /** Appends a visit through the ViewModel's observable collection. */
    @SuppressWarnings("unchecked")
    private void appendVisit() {
        ((java.util.List<Visit>) property("visits").getValue()).add(new Visit("Cedar"));
    }
}
