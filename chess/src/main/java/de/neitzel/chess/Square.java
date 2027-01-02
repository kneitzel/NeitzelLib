package de.neitzel.chess;

/**
 * A board square measured from White's side.
 *
 * @param file zero-based file from a to h
 * @param rank zero-based rank from 1 to 8
 */
public record Square(int file, int rank) {
    //@ private invariant 0 <= file && file < 8 && 0 <= rank && rank < 8;

    /**
     * Creates a square from zero-based coordinates.
     *
     * @param file zero-based file from a to h
     * @param rank zero-based rank from 1 to 8
     * @throws IllegalArgumentException if either coordinate lies outside the board
     */
    /*@ public normal_behavior
      @ requires 0 <= file && file < 8 && 0 <= rank && rank < 8;
      @ assignable \nothing;
      @ ensures this.file() == file && this.rank() == rank;
      @ also
      @ public exceptional_behavior
      @ requires file < 0 || file >= 8 || rank < 0 || rank >= 8;
      @ assignable \nothing;
      @ signals_only IllegalArgumentException;
      @*/
    public Square {
        if (file < 0 || file >= 8 || rank < 0 || rank >= 8) {
            throw new IllegalArgumentException("Coordinates outside the board: " + file + ", " + rank);
        }
    }

    /**
     * Parses a lowercase coordinate such as e4.
     *
     * @param notation file letter and rank digit
     * @return the corresponding square
     * @throws IllegalArgumentException if the notation does not name a board square
     */
    /*@ public normal_behavior
      @ requires notation != null && notation.length() == 2;
      @ requires 'a' <= notation.charAt(0) && notation.charAt(0) <= 'h';
      @ requires '1' <= notation.charAt(1) && notation.charAt(1) <= '8';
      @ assignable \nothing;
      @ ensures \result.file() == \old(notation.charAt(0)) - 'a';
      @ ensures \result.rank() == \old(notation.charAt(1)) - '1';
      @ also
      @ public exceptional_behavior
      @ requires notation != null && (notation.length() != 2
      @     || notation.charAt(0) < 'a' || notation.charAt(0) > 'h'
      @     || notation.charAt(1) < '1' || notation.charAt(1) > '8');
      @ assignable \nothing;
      @ signals_only IllegalArgumentException;
      @*/
    public static Square parse(String notation) {
        if (notation.length() != 2 || notation.charAt(0) < 'a' || notation.charAt(0) > 'h'
                || notation.charAt(1) < '1' || notation.charAt(1) > '8') {
            throw new IllegalArgumentException("Invalid square: " + notation);
        }
        return new Square(notation.charAt(0) - 'a', notation.charAt(1) - '1');
    }

    /**
     * Returns the coordinate in standard algebraic board notation.
     *
     * @return the file letter followed by the rank number
     */
    public String notation() {
        return Character.toString('a' + file) + (rank + 1);
    }
}
