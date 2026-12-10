package de.neitzel.chess;

/** One of the two sides in standard chess. */
public enum Side {
    /** The side that makes the first move. */
    WHITE,
    /** The side that makes the second move. */
    BLACK;

    /**
     * Returns the other side.
     *
     * @return the opponent
     */
    public Side opposite() {
        return this == WHITE ? BLACK : WHITE;
    }
}
