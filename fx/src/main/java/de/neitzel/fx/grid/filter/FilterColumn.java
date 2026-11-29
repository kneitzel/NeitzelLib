package de.neitzel.fx.grid.filter;

import de.neitzel.grid.FilterCandidates;

import java.math.BigDecimal;
import java.util.*;

/** Developer configuration. Bounds express the actual numeric domain, without rounding.
 * @param editorId identifier of the registered filter editor
 * @param locale language and region used for message lookup
 * @param caseSensitive whether matching distinguishes uppercase and lowercase characters
 * @param integer integral value or policy used during numeric conversion
 * @param minimum bound accepted by the target value or dimension
 * @param maximum bound accepted by the target value or dimension
 * @param checklist candidate enumeration policy for the filter editor
 * @param candidates candidate values available for selection
 */
public record FilterColumn(
        String editorId,
        Locale locale,
        boolean caseSensitive,
        boolean integer,
        BigDecimal minimum,
        BigDecimal maximum,
        Checklist checklist,
        FilterCandidates.Provider candidates) {
    /** Associates candidate lookup with the supported filter scopes. */
    public enum Checklist {
        /** Uses the grid's default checklist policy. */
        INHERIT,
        /** Hides checklist choices for this column. */
        DISABLED,
        /** Limits candidate choices to the rows of the displayed result page. */
        CURRENT_PAGE,
        /** Requests candidates from all rows supported by the source. */
        SOURCE_WIDE
    }

    /**
     * Creates the filter column with identifier of the registered filter editor, language and region used for message lookup.
     *
     * @param editorId identifier of the registered filter editor
     * @param locale language and region used for message lookup
     * @param caseSensitive whether matching distinguishes uppercase and lowercase characters
     * @param integer integral value or policy used during numeric conversion
     * @param minimum bound accepted by the target value or dimension
     * @param maximum bound accepted by the target value or dimension
     * @param checklist candidate enumeration policy for the filter editor
     * @param candidates candidate values available for selection
     */
    public FilterColumn {
        Objects.requireNonNull(editorId);
        Objects.requireNonNull(locale);
        Objects.requireNonNull(checklist);
        if (minimum != null && maximum != null && minimum.compareTo(maximum) > 0)
            throw new IllegalArgumentException("Reversed numeric domain");
        if ((checklist == Checklist.CURRENT_PAGE || checklist == Checklist.SOURCE_WIDE)
                && candidates == null)
            throw new IllegalArgumentException(
                    "Enabled checklist requires a developer-supplied provider");
    }

    /**
     * Creates a filter descriptor for a column with the declared value family.
     *
     * @return a filter descriptor for a column with the declared value family
     */
    public static FilterColumn text() {
        return new FilterColumn(
                "neitzel.text",
                Locale.getDefault(),
                false,
                false,
                null,
                null,
                Checklist.INHERIT,
                null);
    }

    /**
     * Creates a filter descriptor for a column with the declared value family.
     *
     * @param locale language and region used for message lookup
     * @param integer integral value or policy used during numeric conversion
     * @param minimum bound accepted by the target value or dimension
     * @param maximum bound accepted by the target value or dimension
     * @return a filter descriptor for a column with the declared value family
     */
    public static FilterColumn number(
            Locale locale, boolean integer, BigDecimal minimum, BigDecimal maximum) {
        return new FilterColumn(
                "neitzel.number",
                locale,
                false,
                integer,
                minimum,
                maximum,
                Checklist.INHERIT,
                null);
    }

    /**
     * Supplies a candidate provider for checklist-based selection.
     *
     * @param mode policy controlling behavior for this request
     * @param provider supplies candidate values for checklist filtering
     * @return a candidate provider for checklist-based selection
     */
    public FilterColumn withChecklist(Checklist mode, FilterCandidates.Provider provider) {
        return new FilterColumn(
                editorId, locale, caseSensitive, integer, minimum, maximum, mode, provider);
    }
}
