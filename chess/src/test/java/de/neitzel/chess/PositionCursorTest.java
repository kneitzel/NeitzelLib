package de.neitzel.chess;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.neitzel.chess.notation.Fen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies transitions and inverse transitions against explicit board snapshots. */
class PositionCursorTest {

    /** Creates the test instance. */
    PositionCursorTest() {
    }

    /**
     * Checks candidate application and full restoration for ordinary moves and special moves.
     *
     * @param before initial FEN
     * @param coordinates move in coordinate notation
     * @param after expected FEN
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "4k3/8/8/8/8/8/4P3/4K3 w - - 0 1 | e2e4 | 4k3/8/8/8/4P3/8/8/4K3 b - e3 0 1",
            "4k3/8/8/8/8/p7/8/R3K3 w - - 7 3 | a1a3 | 4k3/8/8/8/8/R7/8/4K3 b - - 0 3",
            "4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 12 | e5d6 | 4k3/8/3P4/8/8/8/8/4K3 b - - 0 12",
            "r3k2r/8/8/8/8/8/8/R3K2R b KQkq - 1 4 | e8c8 | 2kr3r/8/8/8/8/8/8/R3K2R w KQ - 2 5",
            "r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 1 4 | e1g1 | r3k2r/8/8/8/8/8/8/R4RK1 b kq - 2 4",
            "r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 1 4 | a1a8 | R3k2r/8/8/8/8/8/8/4K2R b Kk - 0 4",
            "4k3/P7/8/8/8/8/8/4K3 w - - 0 2 | a7a8Q | Q3k3/8/8/8/8/8/8/4K3 b - - 0 2",
            "4k3/P7/8/8/8/8/8/4K3 w - - 0 2 | a7a8R | R3k3/8/8/8/8/8/8/4K3 b - - 0 2",
            "4k3/P7/8/8/8/8/8/4K3 w - - 0 2 | a7a8B | B3k3/8/8/8/8/8/8/4K3 b - - 0 2",
            "1r2k3/P7/8/8/8/8/8/4K3 w - - 0 2 | a7b8N | 1N2k3/8/8/8/8/8/8/4K3 b - - 0 2"
    })
    void makesAndUnmakesEachMoveKind(String before, String coordinates, String after) {
        Position initial = Fen.parse(before);
        var cursor = new PositionCursor(initial);
        Move move = findMove(initial, coordinates);
        cursor.make(move);
        assertEquals(Fen.parse(after), cursor.snapshot());
        assertEquals(Zobrist.key(cursor.snapshot()), cursor.key());
        cursor.unmake();
        assertEquals(Zobrist.key(initial), cursor.key());
        assertEquals(initial, cursor.snapshot());
    }

    /** Rewinds multiple moves and then continues along a different branch. */
    @Test
    void rewindsToTheCorrectHalfmove() {
        Position start = Position.initial();
        PositionCursor cursor = new PositionCursor(start);
        cursor.make(findMove(start, "e2e4"));
        Position afterWhite = cursor.snapshot();
        cursor.make(findMove(afterWhite, "c7c5"));
        cursor.make(findMove(cursor.snapshot(), "g1f3"));
        assertTrue(cursor.snapshot().enPassantTarget().isEmpty());
        cursor.unmake();
        assertEquals(Optional.of(new Square(2, 5)), cursor.snapshot().enPassantTarget());
        cursor.unmake();
        assertEquals(afterWhite, cursor.snapshot());
        cursor.make(findMove(afterWhite, "e7e5"));
        cursor.unmake();
        assertEquals(afterWhite, cursor.snapshot());
        cursor.unmake();
        assertEquals(start, cursor.snapshot());
    }

    /**
     * Selects one generated candidate using its coordinates.
     *
     * @param position snapshot to search
     * @param notation concatenated squares and optional promotion letter
     * @return the sought pseudolegal move
     */
    private static Move findMove(Position position, String notation) {
        return MoveGenerator.pseudoLegalMoves(position).stream()
                .filter(move -> notation.equals(move.from().notation() + move.to().notation()
                        + move.promotion().map(type -> type == PieceType.KNIGHT ? "N" : type.name().substring(0, 1)).orElse("")))
                .findFirst().orElseThrow();
    }
}
