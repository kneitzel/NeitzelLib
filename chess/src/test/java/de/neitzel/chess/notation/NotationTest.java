package de.neitzel.chess.notation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.neitzel.chess.Move;
import de.neitzel.chess.Position;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies legal roundtrips and disambiguation in both move notations. */
class NotationTest {

    /** Creates the test instance. */
    NotationTest() {
    }

    /**
     * Checks canonical SAN and the equivalent UCI move.
     *
     * @param fen starting position
     * @param coordinates UCI token
     * @param algebraic expected SAN
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "4k3/8/8/8/8/8/8/1N2KN2 w - - 0 1 | b1d2 | Nbd2",
            "4k3/8/8/8/8/1N6/8/1N2K3 w - - 0 1 | b1d2 | N1d2",
            "4k3/8/8/8/8/1N6/8/1N2KN2 w - - 0 1 | b1d2 | Nb1d2",
            "4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 12 | e5d6 | exd6",
            "4k3/P7/8/8/8/8/8/4K3 w - - 0 1 | a7a8q | a8=Q+",
            "4k3/P7/8/8/8/8/8/4K3 w - - 0 1 | a7a8r | a8=R+",
            "4k3/P7/8/8/8/8/8/4K3 w - - 0 1 | a7a8b | a8=B",
            "4k3/P7/8/8/8/8/8/4K3 w - - 0 1 | a7a8n | a8=N",
            "4k3/8/8/8/8/8/8/R3K2R w KQ - 0 1 | e1g1 | O-O",
            "4k3/8/8/8/8/8/8/R3K2R w KQ - 0 1 | e1c1 | O-O-O",
            "7k/8/5KQ1/8/8/8/8/8 w - - 0 1 | g6g7 | Qg7#"
    })
    void roundtripsLegalMoves(String fen, String coordinates, String algebraic) {
        Position position = Fen.parse(fen);
        Move move = UciMove.parseLegal(position, coordinates);
        assertEquals(algebraic, San.format(position, move));
        assertEquals(move, San.parse(position, algebraic));
        assertEquals(coordinates, UciMove.format(move));
    }

    /** Rejects ambiguity, illegal origin, invalid check suffix and a non-king castle. */
    @Test
    void explainsInvalidNotation() {
        Position position = Fen.parse("4k3/8/8/8/8/8/8/1N2KN2 w - - 0 1");
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> San.parse(position, "Nd2")).getMessage().contains("Ambiguous"));
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> UciMove.parseLegal(position, "f1f3")).getMessage().contains("Illegal"));
        assertTrue(assertThrows(IllegalArgumentException.class,
                () -> San.parse(Position.initial(), "e4+")).getMessage().contains("suffix"));
        Position queenOnE1 = Fen.parse("4k3/8/8/8/8/8/8/K3Q3 w - - 0 1");
        assertThrows(IllegalArgumentException.class, () -> San.parse(queenOnE1, "O-O"));
    }
}
