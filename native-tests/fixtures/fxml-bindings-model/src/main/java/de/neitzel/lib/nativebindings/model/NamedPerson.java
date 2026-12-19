package de.neitzel.lib.nativebindings.model;

/** Declares an inherited JavaBean endpoint in the external fixture JAR. */
public class NamedPerson {

    /** Name initially displayed by the view. */
    private String name = "Ada";

    /** Creates the initial named Model. */
    public NamedPerson() {}

    /**
     * Reads the current name.
     * @return the name
     */
    public String getName() {
        return name;
    }

    /**
     * Stores a change from the view.
     * @param name replacement name
     */
    public void setName(String name) {
        this.name = name;
    }
}
