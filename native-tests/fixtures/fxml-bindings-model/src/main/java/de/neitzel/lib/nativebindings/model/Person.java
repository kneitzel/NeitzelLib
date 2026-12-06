package de.neitzel.lib.nativebindings.model;

import java.util.ArrayList;
import java.util.List;

/** Bean supplied from an external JAR without reachability or Designer metadata. */
public final class Person extends NamedPerson {

    /** Address exposed to the parent View through a nested path. */
    private Visit home = new Visit("Oak");

    /** Age translated to and from the text field. */
    private int age = 36;

    /** Initial list copied into the ViewModel's observable collection. */
    private List<Visit> visits = new ArrayList<>(List.of(new Visit("Pine")));

    /** Creates the initial Person for the fixture. */
    public Person() {}

    /**
     * Reads the current home address.
     * @return the home address
     */
    public Visit getHome() {
        return home;
    }

    /**
     * Replaces the home address.
     * @param home the new home address
     */
    public void setHome(Visit home) {
        this.home = home;
    }

    /**
     * Reads the current age.
     * @return the age
     */
    public int getAge() {
        return age;
    }

    /**
     * Stores a valid age.
     * @param age new age
     */
    public void setAge(int age) {
        this.age = age;
    }

    /**
     * Reads the current visits.
     * @return the visits
     */
    public List<Visit> getVisits() {
        return visits;
    }

    /**
     * Updates the visits from the ViewModel.
     * @param visits current list
     */
    public void setVisits(List<Visit> visits) {
        this.visits = visits;
    }
}
