package de.neitzel.chessfx;

import de.neitzel.chess.Square;

/** Composes the production coordinate mappings in an isolated source proof. */
final class BoardOrientationProof {
    /**
     * Checks that mapping a model square to the display and back preserves its coordinates.
     *
     * @param orientation selected board orientation
     * @param square square with valid file and rank coordinates
     */
    /*@ private normal_behavior
      @ requires orientation != null && square != null;
      @ requires 0 <= square.file() && square.file() < 8;
      @ requires 0 <= square.rank() && square.rank() < 8;
      @ assignable \nothing;
      @*/
    private static void roundTripSquare(BoardOrientation orientation, Square square) {
        Square result = orientation.squareAt(orientation.columnOf(square), orientation.rowOf(square));
        //@ assert result.file() == square.file() && result.rank() == square.rank();
    }
}
