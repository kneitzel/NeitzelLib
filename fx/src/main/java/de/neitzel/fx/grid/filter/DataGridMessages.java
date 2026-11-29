package de.neitzel.fx.grid.filter;

import de.neitzel.fx.i18n.Localizer;
import de.neitzel.fx.i18n.Messages;
import java.util.Locale;

/** Shared message catalog for the grid, its renderer and built-in filter controls. */
public final class DataGridMessages {
    /** Provides only catalog factories. */
    private DataGridMessages() {}

    /**
     * Creates messages for an independent grid or standalone editor.
     * @param locale initial display locale
     * @return live catalog with English fallback
     */
    public static Messages forLocale(Locale locale) {
        var localizer = new Localizer(locale, Locale.ENGLISH,
                new Localizer.Catalog(DataGridMessages.class, "DataGridMessages"));
        return localizer.forClass(DataGridMessages.class);
    }
}
