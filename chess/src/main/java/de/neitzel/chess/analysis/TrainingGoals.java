package de.neitzel.chess.analysis;

import java.util.List;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;

/** Finite one-ply training goals. See docs/modules/chess/training-goals.md and TrainingGoalsTest. */
public final class TrainingGoals {
    /** Utility class. */
    private TrainingGoals() {}

    /**
     * Enumerates every checkmate and excludes stalemate.
     * @param start decision position
     * @return all legal moves delivering immediate mate
     */
    public static List<Move> mates(Position start) {
        return ChessRules.legalMoves(start).stream().filter(move -> {
            var next = ChessRules.play(start, move);
            return ChessRules.isInCheck(next, next.sideToMove()) && ChessRules.legalMoves(next).isEmpty();
        }).toList();
    }

    /**
     * Checks every authored transition in a local exercise.
     * @param start legal initial board, possibly before an opponent move
     * @param line proposed variation
     * @return resulting board
     * @throws IllegalArgumentException for an illegal starting check or continuation
     */
    public static Position replay(Position start, List<Move> line) {
        if (ChessRules.isInCheck(start, start.sideToMove().opposite())) {
            throw new IllegalArgumentException("The previous player remains in check");
        }
        var board = start;
        for (var move : line) {
            board = ChessRules.play(board, move);
        }
        return board;
    }
}
