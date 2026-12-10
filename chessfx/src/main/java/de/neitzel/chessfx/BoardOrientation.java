package de.neitzel.chessfx;

import de.neitzel.chess.Square;

/** Determines which side appears at the bottom of a displayed chessboard. */
public enum BoardOrientation {
    /** White appears at the bottom, with a8 in the top-left corner. */
    WHITE,
    /** Black appears at the bottom, with h1 in the top-left corner. */
    BLACK;

    /**
     * Maps a displayed cell to a square in the shared chess model.
     *
     * @param column zero-based column from the left
     * @param row zero-based row from the top
     * @return the corresponding square
     * @throws IllegalArgumentException if the cell is outside the board
     */
    public Square squareAt(int column, int row) {
        return switch (this) {
            case WHITE -> new Square(column, 7 - row);
            case BLACK -> new Square(7 - column, row);
        };
    }

    /**
     * Returns the visible column for a square.
     *
     * @param square square in model coordinates
     * @return zero-based column from the left
     */
    public int columnOf(Square square) {
        return this == WHITE ? square.file() : 7 - square.file();
    }

    /**
     * Returns the visible row for a square.
     *
     * @param square square in model coordinates
     * @return zero-based row from the top
     */
    public int rowOf(Square square) {
        return this == WHITE ? 7 - square.rank() : square.rank();
    }
}
