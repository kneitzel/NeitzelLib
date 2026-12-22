package de.neitzel.chess;

import java.util.Set;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import de.neitzel.chess.notation.Fen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies king-safety filtering and published move-tree reference counts. */
class ChessRulesTest {

    /** Creates the test instance. */
    ChessRulesTest() {
    }

    /** Recognizes the king's castling geometry even when the path is blocked. */
    @Test
    void recognizesCastlingGeometryIndependentlyOfLegality() {
        Position position = Position.initial();
        Move castle = new Move(new Square(4, 0), new Square(6, 0));
        assertTrue(ChessRules.isCastlingMove(position, castle));
        assertFalse(ChessRules.isLegal(position, castle));
    }

    /** Checks all early plies and the breakdown of the second ply. */
    @Test
    void matchesStartingPositionPerftAndDivide() {
        Position root = Position.initial();
        assertEquals(1, Perft.count(root, 0));
        assertEquals(20, Perft.count(root, 1));
        assertEquals(400, Perft.count(root, 2));
        assertEquals(8_902, Perft.count(root, 3));
        assertEquals(197_281, Perft.count(root, 4));
        var divide = Perft.divide(root, 2);
        assertEquals(20, divide.size());
        assertEquals(20L, divide.get(new Move(new Square(4, 1), new Square(4, 3))));
        assertEquals(400, divide.values().stream().mapToLong(Long::longValue).sum());
    }

    /** Exercises both castling directions and tangled middle-game rays. */
    @Test
    void matchesKiwipetePerft() {
        Position position = Fen.parse("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1");
        assertEquals(48, Perft.count(position, 1));
        assertEquals(2_039, Perft.count(position, 2));
        assertEquals(97_862, Perft.count(position, 3));
    }

    /** Requires a king move in double check. */
    @Test
    void onlyTheKingCanEvadeDoubleCheck() {
        Position position = Fen.parse("k3r3/8/8/8/1b6/8/8/R3K3 w - - 0 1");
        assertTrue(ChessRules.isInCheck(position, Side.WHITE));
        var moves = ChessRules.legalMoves(position);
        assertFalse(moves.isEmpty());
        assertTrue(moves.stream().allMatch(move -> move.from().equals(new Square(4, 0))));
    }

    /** Tests the transit square even when the origin and destination are safe. */
    @Test
    void disallowsCastlingThroughCheck() {
        Position position = Fen.parse("k4r2/8/8/8/8/8/8/4K2R w K - 0 1");
        Move castle = new Move(new Square(4, 0), new Square(6, 0));
        assertTrue(MoveGenerator.pseudoLegalMoves(position).contains(castle));
        assertFalse(ChessRules.isLegal(position, castle));
    }

    /** Checks the opened ray after both en passant pawn squares become empty. */
    @Tag("CHESS-01")
    @Test
    void disallowsEnPassantThatExposesTheKing() {
        Position position = Fen.parse("4k3/8/8/r4pPK/8/8/8/8 w - f6 0 2");
        Move capture = new Move(new Square(6, 4), new Square(5, 5));
        assertTrue(MoveGenerator.pseudoLegalMoves(position).contains(capture));
        assertFalse(ChessRules.isLegal(position, capture));
    }

    /** Keeps a legal block and all four legal promotion choices. */
    @Test
    void allowsBlocksAndUnderpromotions() {
        Position check = Fen.parse("k3r3/8/8/8/8/8/8/2B1K3 w - - 0 1");
        Move block = new Move(new Square(2, 0), new Square(4, 2));
        assertTrue(ChessRules.isInCheck(check, Side.WHITE));
        assertFalse(ChessRules.isInCheck(ChessRules.play(check, block), Side.WHITE));
        Position promotion = Fen.parse("4k3/P7/8/8/8/8/8/4K3 w - - 0 1");
        var moves = ChessRules.legalMoves(promotion).stream().flatMap(move -> move.promotion().stream()).toList();
        assertEquals(4, moves.size());
        assertEquals(Set.of(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT), Set.copyOf(moves));
    }
}
