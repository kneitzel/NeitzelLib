package de.neitzel.fx.example.view;

import de.neitzel.fx.example.model.Address;
import de.neitzel.fx.example.model.Person;
import jakarta.inject.Singleton;
import lombok.Setter;

/** Removes a visit from the Model that owns the repeated forms and table rows. */
@Singleton
public final class VisitActions {

    /** Creates an instance of {@code VisitActions}. */
    public VisitActions() {}

    /**
     * Person model whose visit collection is edited by these actions.
     * @param person person model whose visit collection is edited by these actions
     */
    @Setter
    private Person person;

    /**
     * Removes the selected visit from the observable collection.
     *
     * @param visit address entry to remove from the person's visit collection
     */
    public void remove(Address visit) {
        person.getVisits().remove(visit);
    }
}
