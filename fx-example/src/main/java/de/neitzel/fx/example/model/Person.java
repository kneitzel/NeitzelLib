package de.neitzel.fx.example.model;

import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/**
 * An ordinary person the desk edits.
 * <p>
 * Read-write attributes are what the View binds to. The class carries no JavaFX types.
 */
@Getter
@Setter
public class Person {

    /**
     * The person's name.
     * @return name used to resolve the requested entry
     * @param name name used to resolve the requested entry
     */
    private String name = "";

    /**
     * The person's age in years, or {@code null} when it has not been set.
     * @return the person's age in years, or {@code null} when it has not been set
     * @param age the person's age in years, or {@code null} when it has not been set
     */
    private Integer age;

    /**
     * The home address.
     * @return user's home directory
     * @param home user's home directory
     */
    private Address home;

    /**
     * The visit addresses. After the View loads, this is the list the visit table and Repeat watch.
     * @return the visit addresses
     * @param visits the visit addresses
     */
    private List<Address> visits = new ArrayList<>();

    /**
     * The visit selected in the table and the combo box, or {@code null} when none is selected.
     * @return the visit selected in the table and the combo box, or {@code null} when none is selected
     * @param selectedVisit the visit selected in the table and the combo box, or {@code null} when none is selected
     */
    private Address selectedVisit;

    /**
     * The tags. After the View loads, this is the list the list view watches.
     * @return the tags
     * @param tags the tags
     */
    private List<String> tags = new ArrayList<>();

    /**
     * Whether the person is active. A primitive boolean cannot be null.
     * @return whether the person is active
     * @param active whether the person is active
     */
    private boolean active;

    /**
     * The person's role, or {@code null} when none is set.
     * @return the person's role, or {@code null} when none is set
     * @param role the person's role, or {@code null} when none is set
     */
    private Role role;

    /**
     * Creates an empty person.
     */
    public Person() {
    }

}
