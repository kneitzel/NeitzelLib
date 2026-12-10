package de.neitzel.chess;

import java.util.Set;

import org.junit.jupiter.api.Test;

import de.neitzel.chess.notation.Fen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies geometric attacks and pseudolegal move rules. */
class MoveGeneratorTest {

    /** Creates the test instance. */
    MoveGeneratorTest() {
    }

    /** Retains attack squares of an absolutely pinned rook. */
    @Test
    void pinnedRookStillAttacksTheKingDestination() {
        Position position = Fen.parse("4k3/4r3/5K2/8/8/8/8/4R3 w - - 0 1");
        assertTrue(MoveGenerator.isAttacked(position, new Square(5, 6), Side.BLACK));
    }

    /** Bounds knight targets at an edge without wrapping. */
    @Test
    void knightAtTheEdgeHasTwoTargets() {
        Position position = Fen.parse("4k3/8/8/8/8/8/8/4K2N w - - 0 1");
        assertEquals(Set.of(new Square(5, 1), new Square(6, 2)),
                Set.copyOf(MoveGenerator.attackedSquares(position, new Square(7, 0))));
    }

    /** Stops rays at both a friendly and an opposing blocker. */
    @Test
    void includesOnlyTheFirstBlockerOnEachRay() {
        Position position = Fen.parse("4k3/8/8/8/1p1R1P2/8/8/4K3 w - - 0 1");
        Square from = new Square(3, 3);
        var attacks = MoveGenerator.attackedSquares(position, from);
        assertTrue(attacks.contains(new Square(1, 3)));
        assertTrue(attacks.contains(new Square(5, 3)));
        assertFalse(attacks.contains(new Square(0, 3)));
        assertFalse(attacks.contains(new Square(6, 3)));
        var moves = MoveGenerator.pseudoLegalMoves(position);
        assertTrue(moves.contains(new Move(from, new Square(1, 3))));
        assertFalse(moves.contains(new Move(from, new Square(5, 3))));
    }

    /** Distinguishes empty diagonal attacks from straight pawn advances. */
    @Test
    void pawnAttacksDiagonallyAndMovesStraight() {
        Position position = Position.initial();
        Square e2 = new Square(4, 1);
        assertEquals(Set.of(new Square(3, 2), new Square(5, 2)),
                Set.copyOf(MoveGenerator.attackedSquares(position, e2)));
        var pawnMoves = MoveGenerator.pseudoLegalMoves(position).stream().filter(move -> move.from().equals(e2)).toList();
        assertEquals(Set.of(new Move(e2, new Square(4, 2)), new Move(e2, new Square(4, 3))), Set.copyOf(pawnMoves));
    }

    /** Emits one move per promotion choice. */
    @Test
    void generatesFourPromotions() {
        Position position = Fen.parse("4k3/P7/8/8/8/8/8/4K3 w - - 0 1");
        var choices = MoveGenerator.pseudoLegalMoves(position).stream()
                .filter(move -> move.from().equals(new Square(0, 6)))
                .map(move -> move.promotion().orElseThrow())
                .toList();
        assertEquals(4, choices.size());
        assertEquals(Set.of(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT),
                Set.copyOf(choices));
    }
}
