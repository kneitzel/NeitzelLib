package de.neitzel.chess.notation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.neitzel.chess.Position;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies the FEN interchange contract and its diagnostics. */
class FenTest {

    /** Creates the test instance. */
    FenTest() {
    }

    /** Ensures the starting snapshot encodes every starting field. */
    @Test
    void formatsTheStartingPosition() {
        assertEquals("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", Fen.format(Position.initial()));
    }

    /**
     * Checks canonical FEN text and semantic equivalence after formatting.
     *
     * @param fen canonical starting, double-step or endgame position
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
            "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1",
            "4k3/8/8/8/8/8/3P4/4K3 b - - 17 42"
    })
    void roundtripsPositions(String fen) {
        Position parsed = Fen.parse(fen);
        assertEquals(fen, Fen.format(parsed));
        assertEquals(parsed, Fen.parse(Fen.format(parsed)));
    }

    /**
     * Checks that an invalid field is identified without changing the existing position.
     *
     * @param fen input with an invalid field
     * @param field expected name in the diagnostic
     */
    @ParameterizedTest
    @CsvSource({
            "4k3/8/8/8/8/8/8/3K3 w - - 0 1, board rank 1",
            "4k3/8/8/8/8/8/8/8 w - - 0 1, white king",
            "4k3/8/8/8/8/8/8/4K3 x - - 0 1, active color",
            "4k3/8/8/8/8/8/8/4K3 w K - 0 1, castling right",
            "4k3/8/8/8/8/8/8/4K3 w - e6 0 1, en passant",
            "4k3/8/8/8/8/8/8/4K3 w - - -1 1, half-move clock",
            "4k3/8/8/8/8/8/8/4K3 w - - 0 0, full-move number"
    })
    void reportsTheInvalidField(String fen, String field) {
        Position open = Position.initial();
        String originalFen = Fen.format(open);
        var exception = assertThrows(IllegalArgumentException.class, () -> Fen.parse(fen));
        assertTrue(exception.getMessage().contains(field), exception.getMessage());
        assertEquals(originalFen, Fen.format(open));
    }
}
