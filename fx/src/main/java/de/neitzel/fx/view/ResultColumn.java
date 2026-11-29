package de.neitzel.fx.view;

/** Immutable result-column definition. fixedPosition is zero-based, or -1 for movable.
 * @param id identifier used to look up this entry
 * @param header column or tab header targeted by the interaction
 * @param defaultWidth initial width in logical pixels
 * @param minimumWidth bound on the allowed column width in logical pixels
 * @param maximumWidth bound on the allowed column width in logical pixels
 * @param fixedPosition constraint on repositioning this column
 */
public record ResultColumn(
        String id,
        String header,
        double defaultWidth,
        double minimumWidth,
        double maximumWidth,
        int fixedPosition) {
    /**
     * Creates the result column with identifier used to look up this entry, column or tab header targeted by the interaction.
     *
     * @param id identifier used to look up this entry
     * @param header column or tab header targeted by the interaction
     * @param defaultWidth initial width in logical pixels
     * @param minimumWidth bound on the allowed column width in logical pixels
     * @param maximumWidth bound on the allowed column width in logical pixels
     * @param fixedPosition constraint on repositioning this column
     */
    public ResultColumn {
        if (id == null || id.isBlank() || header == null)
            throw new IllegalArgumentException("Invalid column identity/header");
        if (!Double.isFinite(minimumWidth)
                || !Double.isFinite(maximumWidth)
                || minimumWidth <= 0
                || maximumWidth < minimumWidth
                || !Double.isFinite(defaultWidth)
                || defaultWidth < minimumWidth
                || defaultWidth > maximumWidth
                || fixedPosition < -1)
            throw new IllegalArgumentException("Invalid column width/position");
    }
}
