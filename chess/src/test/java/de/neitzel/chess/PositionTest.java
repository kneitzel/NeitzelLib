package de.neitzel.chess;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies the starting layout and ownership of snapshots. */
class PositionTest {

    /** Creates the test instance. */
    PositionTest() {
    }

    /** Checks the starting pieces, counters and rights. */
    @Test
    void createsTheStandardStartingPosition() {
        Position position = Position.initial();
        assertEquals(32, position.pieces().size());
        assertEquals(new Piece(Side.WHITE, PieceType.KING), position.pieceAt(new Square(4, 0)).orElseThrow());
        assertEquals(new Piece(Side.BLACK, PieceType.QUEEN), position.pieceAt(new Square(3, 7)).orElseThrow());
        assertEquals(Side.WHITE, position.sideToMove());
        assertEquals(4, position.castlingRights().size());
        assertTrue(position.enPassantTarget().isEmpty());
        assertEquals(0, position.halfmoveClock());
        assertEquals(1, position.fullmoveNumber());
    }

    /** Verifies that changes to two independently copied boards do not leak across snapshots. */
    @Test
    void isolatesSiblingBoards() {
        Square e2 = new Square(4, 1);
        Square e4 = new Square(4, 3);
        Position root = Position.initial();
        var firstBoard = root.copyBoard();
        var secondBoard = root.copyBoard();
        firstBoard.put(e4, firstBoard.remove(e2));
        Position child = new Position(firstBoard, Side.BLACK, root.castlingRights(),
                Optional.of(new Square(4, 2)), 0, 1);

        firstBoard.clear();
        secondBoard.remove(new Square(3, 1));
        assertEquals(32, root.pieces().size());
        assertEquals(new Piece(Side.WHITE, PieceType.PAWN), child.pieceAt(e4).orElseThrow());
        assertTrue(child.pieceAt(e2).isEmpty());
        assertTrue(secondBoard.containsKey(e2));
        assertThrows(UnsupportedOperationException.class, () -> child.pieces().clear());
    }

    /** Rejects a move with coinciding squares or an invalid promotion category. */
    @Test
    void rejectsMalformedProposedMoves() {
        Square a7 = new Square(0, 6);
        Square a8 = new Square(0, 7);
        assertThrows(IllegalArgumentException.class, () -> new Move(a7, a7));
        assertThrows(IllegalArgumentException.class, () -> new Move(a7, a8, Optional.of(PieceType.KING)));
    }
}
