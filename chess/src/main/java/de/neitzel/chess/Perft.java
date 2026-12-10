package de.neitzel.chess;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Counts legal move paths without adjudicating repetition or other game-level draws. */
public final class Perft {

    /** Utility class. */
    private Perft() {
    }

    /**
     * Counts legal paths of exactly the specified depth.
     *
     * @param position root snapshot
     * @param depth number of half-moves, with zero counting the root
     * @return the number of paths
     * @throws IllegalArgumentException if depth is negative
     * @throws ArithmeticException if the path count exceeds the long range
     */
    public static long count(Position position, int depth) {
        if (depth < 0) {
            throw new IllegalArgumentException("Perft depth must be nonnegative");
        }
        return count(new PositionCursor(position), depth);
    }

    /**
     * Reports how many paths start with each legal root move.
     *
     * @param position root snapshot
     * @param depth positive number of half-moves including the root move
     * @return immutable counts in generation order
     * @throws IllegalArgumentException if depth is less than one
     * @throws ArithmeticException if a path count exceeds the long range
     */
    public static Map<Move, Long> divide(Position position, int depth) {
        if (depth < 1) {
            throw new IllegalArgumentException("Divide depth must be positive");
        }
        var cursor = new PositionCursor(position);
        Map<Move, Long> counts = new LinkedHashMap<>();
        for (Move move : ChessRules.legalMoves(position, cursor)) {
            counts.put(move, countAfter(cursor, move, depth - 1));
        }
        return Collections.unmodifiableMap(counts);
    }

    /**
     * Counts the paths below the cursor and leaves it at the same node.
     *
     * @param cursor cursor at the node to count
     * @param depth remaining number of half-moves
     * @return the path count
     */
    private static long count(PositionCursor cursor, int depth) {
        if (depth == 0) {
            return 1;
        }
        var moves = ChessRules.legalMoves(cursor.snapshot(), cursor);
        if (depth == 1) {
            return moves.size();
        }
        long total = 0;
        for (Move move : moves) {
            total = Math.addExact(total, countAfter(cursor, move, depth - 1));
        }
        return total;
    }

    /**
     * Counts the paths after a specific move and unwinds the cursor.
     *
     * @param cursor parent cursor
     * @param move legal move from the parent
     * @param depth remaining number of half-moves after the move
     * @return path count in the child
     */
    private static long countAfter(PositionCursor cursor, Move move, int depth) {
        cursor.make(move);
        try {
            return count(cursor, depth);
        } finally {
            cursor.unmake();
        }
    }
}
