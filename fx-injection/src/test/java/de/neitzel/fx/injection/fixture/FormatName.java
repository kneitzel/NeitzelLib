package de.neitzel.fx.injection.fixture;

import de.neitzel.fx.view.Converter;
import jakarta.inject.Singleton;

/** Supplies the format name fixture for {@code FormatName}. */
@Singleton
public final class FormatName implements Converter {

    /** Creates the FormatName fixture. */
    public FormatName() {}

    /** {@inheritDoc} */
    @Override
    public Object toControlValue(Object value) { return "[" + value + "]"; }

    /** {@inheritDoc} */
    @Override
    public Object toAttributeValue(Object value) { return value; }
}
