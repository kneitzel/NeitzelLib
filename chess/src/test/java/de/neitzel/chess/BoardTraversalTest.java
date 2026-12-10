package de.neitzel.chess;

import org.junit.jupiter.api.Test;

import de.neitzel.chess.notation.UciMove;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Verifies the reversible traversal used by the search package. */
final class BoardTraversalTest {

    /** Creates the test instance. */
    BoardTraversalTest() {
    }

    /** Reuses the parent's move set and restores the position key after visiting a child. */
    @Test
    void restoresParentMovesAndKey() {
        Position root = Position.initial();
        BoardTraversal board = new BoardTraversal(root);
        var rootMoves = board.legalMoves();
        Move e4 = UciMove.parse("e2e4");
        board.play(e4);
        assertEquals(ChessRules.play(root, e4), board.position());
        assertEquals(Zobrist.key(board.position()), board.key());
        assertEquals(ChessRules.legalMoves(board.position()), board.legalMoves().moves());

        board.undo();
        assertSame(root, board.position());
        assertSame(rootMoves, board.legalMoves());
        assertEquals(Zobrist.key(root), board.key());
    }

    /** Rejects a move from another turn while preserving the node and its cached move set. */
    @Test
    void rejectsIllegalMovesWithoutChangingTheTraversal() {
        Position root = Position.initial();
        BoardTraversal board = new BoardTraversal(root);
        var rootMoves = board.legalMoves();
        assertThrows(IllegalArgumentException.class, () -> board.play(UciMove.parse("e7e5")));
        assertSame(root, board.position());
        assertSame(rootMoves, board.legalMoves());
        assertEquals(Zobrist.key(root), board.key());
    }
}
