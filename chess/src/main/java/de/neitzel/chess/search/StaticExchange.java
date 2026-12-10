package de.neitzel.chess.search;

import de.neitzel.chess.BoardTraversal;
import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Piece;
import de.neitzel.chess.Position;
import de.neitzel.chess.Square;
import de.neitzel.chess.evaluation.PositionEvaluator;

import static de.neitzel.chess.PieceType.PAWN;

/** Evaluates optional recaptures on one square for transparent move ordering. */
public final class StaticExchange {

    /** Utility class. */
    private StaticExchange() {
    }

    /**
     * Scores a proposed first move and subsequent local recaptures.
     *
     * @param position snapshot before the move
     * @param move legal first move to score
     * @return material gain from the first mover's perspective
     * @throws IllegalArgumentException if the first move is illegal
     */
    public static int score(Position position, Move move) {
        Position next = ChessRules.play(position, move);
        return gain(position, move) - bestRecapture(new BoardTraversal(next), move.to(), null);
    }

    /**
     * Tests whether a legal move captures material or promotes.
     *
     * @param position position before the move
     * @param move legal move to classify
     * @return whether the move should precede quiet candidates
     */
    static boolean isTactical(Position position, Move move) {
        return move.promotion().isPresent() || position.pieces().containsKey(move.to())
                || position.pieces().get(move.from()).type() == PAWN && move.from().file() != move.to().file();
    }

    /**
     * Scores an already validated move using a reversible traversal.
     *
     * @param cursor cursor at the parent
     * @param move legal first move
     * @param budget optional time and cancellation budget
     * @return the exchange value
     */
    static int score(BoardTraversal cursor, Move move, SearchBudget budget) {
        Position position = cursor.position();
        cursor.play(move);
        try {
            return gain(position, move) - bestRecapture(cursor, move.to(), budget);
        } finally {
            cursor.undo();
        }
    }

    /**
     * Recursively scores legal recaptures without changing the caller's cursor.
     *
     * @param cursor reversible state
     * @param target square on which the captures alternate
     * @param budget optional time and cancellation budget
     * @return best local gain or zero if declining is better
     */
    private static int bestRecapture(BoardTraversal cursor, Square target, SearchBudget budget) {
        if (budget != null) {
            budget.checkpoint();
        }
        Position position = cursor.position();
        if (!position.pieces().containsKey(target)) {
            return 0;
        }
        int best = 0;
        for (Move reply : cursor.legalMoves().moves()) {
            if (reply.to().equals(target)) {
                cursor.play(reply);
                try {
                    best = Math.max(best, gain(position, reply) - bestRecapture(cursor, target, budget));
                } finally {
                    cursor.undo();
                }
            }
        }
        return best;
    }

    /**
     * Computes the direct material change before any reply.
     *
     * @param position snapshot before the move
     * @param move legal move to score
     * @return captured value plus any promotion gain
     */
    private static int gain(Position position, Move move) {
        Piece moving = position.pieces().get(move.from());
        Piece captured = position.pieces().get(move.to());
        int captureValue = captured != null ? PositionEvaluator.material(captured.type())
                : moving.type() == PAWN && move.from().file() != move.to().file() ? PositionEvaluator.material(PAWN) : 0;
        int promotionValue = move.promotion()
                .map(type -> PositionEvaluator.material(type) - PositionEvaluator.material(PAWN)).orElse(0);
        return captureValue + promotionValue;
    }
}
