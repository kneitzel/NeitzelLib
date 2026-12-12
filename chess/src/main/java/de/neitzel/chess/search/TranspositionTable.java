package de.neitzel.chess.search;

import java.util.List;
import java.util.Optional;

import de.neitzel.chess.Move;
import de.neitzel.chess.Position;

/** Fixed-capacity search cache whose score entries are verified against the rule context. */
final class TranspositionTable {

    /** Directly indexed entries, with one entry per bucket. */
    private final Entry[] entries;

    /**
     * Creates an empty table with the selected capacity.
     *
     * @param capacity positive number of buckets
     */
    TranspositionTable(int capacity) {
        entries = new Entry[capacity];
    }

    /**
     * Probes for a matching board and verifies the recorded first move.
     * The caller still needs to check search depth and repetition context for a score hit.
     *
     * @param key current board-state key
     * @param position snapshot for collision checking
     * @param legal moves already checked for king safety
     * @return an entry suitable at least for ordering, if present
     */
    Optional<Entry> probe(long key, Position position, List<Move> legal) {
        Entry entry = entries[index(key)];
        if (entry == null || entry.key() != key || !entry.matchesBoard(position)
                || entry.variation().isEmpty() || !legal.contains(entry.variation().getFirst())) {
            return Optional.empty();
        }
        return Optional.of(entry);
    }

    /**
     * Records a completed node result after classifying it against its window.
     *
     * @param key board-state key
     * @param history current path including the searched node
     * @param depth remaining reference depth
     * @param ply search root distance for mate normalization
     * @param value returned search value
     * @param bound type of the returned value
     * @param variation examined move sequence
     */
    void store(long key, List<Position> history, int depth, int ply, int value, SearchResult.Bound bound,
               List<Move> variation) {
        if (!variation.isEmpty()) {
            entries[index(key)] = new Entry(key, ruleContext(history), depth, normalizeMate(value, ply),
                    bound, List.copyOf(variation));
        }
    }

    /**
     * Gets the suffix in which a repeated position may still occur.
     *
     * @param history current path including the node
     * @return an owned copy ending with the current position
     */
    private static List<Position> ruleContext(List<Position> history) {
        Position current = history.getLast();
        int start = Math.max(0, history.size() - 1 - current.halfmoveClock());
        return List.copyOf(history.subList(start, history.size()));
    }

    /**
     * Converts a mate score from a root-relative distance to a node-relative distance.
     *
     * @param score search value
     * @param ply root distance
     * @return score suitable for storage
     */
    private static int normalizeMate(int score, int ply) {
        if (score >= Negamax.MATE - Negamax.MAX_PLY) {
            return score + ply;
        }
        if (score <= -Negamax.MATE + Negamax.MAX_PLY) {
            return score - ply;
        }
        return score;
    }

    /**
     * Selects the bucket for one key.
     *
     * @param key board-state key
     * @return bucket index
     */
    private int index(long key) {
        return Math.floorMod(key, entries.length);
    }

    /**
     * Cached result and the context in which it was recorded.
     *
     * @param key board-state key
     * @param context repetition-sensitive suffix of the original path
     * @param depth remaining depth in full-depth search
     * @param normalizedScore node-relative score for mates
     * @param bound exact value or search bound
     * @param variation examined continuation
     */
    record Entry(long key, List<Position> context, int depth, int normalizedScore, SearchResult.Bound bound,
                 List<Move> variation) {

        /**
         * Verifies board identity independently of the probabilistic key.
         *
         * @param position current snapshot
         * @return whether the same raw board and rights were searched
         */
        private boolean matchesBoard(Position position) {
            Position cached = context.getLast();
            return cached.sideToMove() == position.sideToMove() && cached.pieces().equals(position.pieces())
                    && cached.castlingRights().equals(position.castlingRights())
                    && cached.enPassantTarget().equals(position.enPassantTarget());
        }

        /**
         * Tests whether the value is reusable at the requested depth and on this exact rule path.
         *
         * @param history current path including the node
         * @param requestedDepth desired remaining depth
         * @return whether a value may be reused subject to the search window
         */
        boolean matchesContext(List<Position> history, int requestedDepth) {
            return depth == requestedDepth && context.equals(ruleContext(history));
        }

        /**
         * Determines whether the cached bound proves a result for this window.
         * @param history current rule history
         * @param requestedDepth remaining search depth
         * @param score score converted to the current ply
         * @param alpha lower window edge
         * @param beta upper window edge
         * @return whether the caller can return without searching children
         */
        boolean canReuse(List<Position> history, int requestedDepth, int score, int alpha, int beta) {
            return matchesContext(history, requestedDepth) && switch (bound) {
                case EXACT -> true;
                case LOWER -> score >= beta;
                case UPPER -> score <= alpha;
            };
        }

        /**
         * Converts a cached mate distance back to the current root perspective.
         *
         * @param ply distance from this search root to the cached node
         * @return reusable score with the right distance
         */
        int scoreAt(int ply) {
            return normalizeMate(normalizedScore, -ply);
        }
    }
}
