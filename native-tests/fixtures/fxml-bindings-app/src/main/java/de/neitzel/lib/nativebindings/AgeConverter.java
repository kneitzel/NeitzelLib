package de.neitzel.lib.nativebindings;

import de.neitzel.fx.view.Converter;

/** Translates between the age and the exact syntax accepted by the age editor. */
public final class AgeConverter implements Converter {

    /** Creates the fixture converter. */
    public AgeConverter() {}

    /** {@inheritDoc} */
    @Override
    public Object toControlValue(Object attributeValue) {
        return "age " + attributeValue;
    }

    /** {@inheritDoc} */
    @Override
    public Object toAttributeValue(Object controlValue) {
        if (!(controlValue instanceof String value) || !value.startsWith("age ")) {
            throw new IllegalArgumentException("Expected age followed by an integer");
        }
        return Integer.parseInt(value.substring(4));
    }
}
