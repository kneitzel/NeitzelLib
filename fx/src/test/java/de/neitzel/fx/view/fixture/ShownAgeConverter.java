package de.neitzel.fx.view.fixture;

import de.neitzel.fx.view.Converter;

/**
 * Shows an age and has no reverse conversion.
 */

public class ShownAgeConverter implements Converter {

    /** Creates the ShownAgeConverter fixture. */
    public ShownAgeConverter() {}

    /**
     * Turns the age into label text.
     *
     * @param attributeValue the age
     * @return the label text
     */
    @Override
    public Object toControlValue(Object attributeValue) {
        return "shown " + attributeValue;
    }
}
