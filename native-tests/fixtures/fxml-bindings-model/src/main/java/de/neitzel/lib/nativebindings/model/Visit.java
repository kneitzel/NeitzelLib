package de.neitzel.lib.nativebindings.model;

/** Mutable row and nested address Model used by the legacy Table and Repeat. */
public final class Visit {

    /** Street shown by bindings in the parent and repeated row. */
    private String street;

    /**
     * Creates a visit to a named street.
     * @param street the street to display
     */
    public Visit(String street) {
        this.street = street;
    }

    /**
     * Reads the current street.
     * @return the street
     */
    public String getStreet() {
        return street;
    }

    /**
     * Stores a change from the view.
     * @param street replacement street
     */
    public void setStreet(String street) {
        this.street = street;
    }
}
