package de.neitzel.chessfx;

import java.util.Optional;

import de.neitzel.chess.Square;

/**
 * Pixel layout shared by the chessboard skin and hit testing.
 *
 * @param left board left edge
 * @param top board top edge
 * @param cell size of one square in local coordinates
 */
record BoardGeometry(double left, double top, double cell) {

    /** Number of rows and files of a standard chessboard. */
    static final int SIZE = 8;

    /**
     * Fits a square board inside the content box and centers any remaining space.
     *
     * @param x content left edge
     * @param y content top edge
     * @param width available width
     * @param height available height
     * @return centered board geometry
     */
    static BoardGeometry fit(double x, double y, double width, double height) {
        double side = Math.max(0, Math.min(width, height));
        return new BoardGeometry(x + (width - side) / 2, y + (height - side) / 2, side / SIZE);
    }

    /**
     * Maps a point in the Control to the oriented board square.
     *
     * @param x point from the control's left edge
     * @param y point from the control's top edge
     * @param orientation side at the bottom
     * @return square at the point, empty for off-board space
     */
    Optional<Square> hit(double x, double y, BoardOrientation orientation) {
        double column = (x - left) / cell;
        double row = (y - top) / cell;
        if (!(column >= 0 && column < SIZE && row >= 0 && row < SIZE)) {
            return Optional.empty();
        }
        return Optional.of(orientation.squareAt((int) column, (int) row));
    }

    /**
     * Gets the local x-coordinate of a cell's left edge.
     *
     * @param column zero-based visible column
     * @return local x-coordinate
     */
    double x(int column) {
        return left + column * cell;
    }

    /**
     * Gets the local y-coordinate of a cell's top edge.
     *
     * @param row zero-based visible row
     * @return local y-coordinate
     */
    double y(int row) {
        return top + row * cell;
    }
}
