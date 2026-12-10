package de.neitzel.chess.endgame;

import java.util.ArrayList;
import java.util.Arrays;

/** Solves king and rook or queen against a bare king by retrograde traversal. */
final class MateDistances {

    /** Number of indexed placements times two sides to move. */
    private static final int STATES = 64 * 64 * 64 * 2;
    /** Unproven, drawn, or invalid table slot. */
    private static final short UNKNOWN = -1;
    /** King steps at each square. */
    private static final int[][] NEIGHBORS = createNeighbors();
    /** Sliding rays at each square, ordered orthogonal then diagonal. */
    private static final int[][][] RAYS = createRays();
    /** Whether diagonal officer moves are possible. */
    private final boolean queen;
    /** Exact mate distances in normalized positions. */
    private final short[] distances = new short[STATES];

    /**
     * Solves the normalized material class.
     *
     * @param queen whether the extra piece is a queen
     */
    MateDistances(boolean queen) {
        this.queen = queen;
        solve();
    }

    /**
     * Returns the solved distance for a normalized board.
     *
     * @param attackingKing index of the strong king
     * @param officer index of the extra piece
     * @param defendingKing index of the bare king
     * @param defenderMoves whether the bare king moves next
     * @return half-moves to mate, or minus one outside the winning attractor
     */
    int distance(int attackingKing, int officer, int defendingKing, boolean defenderMoves) {
        return distances[encode(attackingKing, officer, defendingKing, defenderMoves)];
    }

    /**
     * Counts legal moves of the defending king, including captures of the extra piece.
     *
     * @param attackingKing index of the strong king
     * @param officer index of the extra piece
     * @param defendingKing index of the bare king
     * @return number of legal defensive replies
     */
    int defenderReplies(int attackingKing, int officer, int defendingKing) {
        int count = 0;
        for (int target : NEIGHBORS[defendingKing]) {
            if (kingDistance(attackingKing, target) > 1
                    && (target == officer || !attacked(officer, attackingKing, target))) {
                count++;
            }
        }
        return count;
    }

    /** Seeds the mate positions and propagates shortest forced distances backwards. */
    private void solve() {
        Arrays.fill(distances, UNKNOWN);
        int[] queue = new int[STATES];
        byte[] pendingReplies = new byte[STATES];
        int end = 0;
        for (int state = 1; state < STATES; state += 2) {
            int strongKing = attackingKing(state);
            int officer = officer(state);
            int weakKing = defendingKing(state);
            if (!valid(strongKing, officer, weakKing)) {
                continue;
            }
            int replies = defenderReplies(strongKing, officer, weakKing);
            pendingReplies[state] = (byte) replies;
            if (replies == 0 && attacked(officer, strongKing, weakKing)) {
                distances[state] = 0;
                queue[end++] = state;
            }
        }
        int[] predecessors = new int[40];
        for (int head = 0; head < end; head++) {
            int child = queue[head];
            int count = predecessors(child, predecessors);
            for (int index = 0; index < count; index++) {
                int parent = predecessors[index];
                if (distances[parent] != UNKNOWN) {
                    continue;
                }
                boolean defenderMoves = (parent & 1) != 0;
                if (!defenderMoves || --pendingReplies[parent] == 0) {
                    distances[parent] = (short) (distances[child] + 1);
                    queue[end++] = parent;
                }
            }
        }
    }

    /**
     * Enumerates valid same-material predecessors whose legal move produces the child.
     *
     * @param child solved child index
     * @param output reusable buffer for predecessor indices
     * @return populated length
     */
    private int predecessors(int child, int[] output) {
        int strong = attackingKing(child);
        int piece = officer(child);
        int weak = defendingKing(child);
        int count = 0;
        if ((child & 1) == 0) {
            for (int prior : NEIGHBORS[weak]) {
                if (valid(strong, piece, prior)) {
                    output[count++] = encode(strong, piece, prior, true);
                }
            }
            return count;
        }
        for (int prior : NEIGHBORS[strong]) {
            if (valid(prior, piece, weak) && !attacked(piece, prior, weak)) {
                output[count++] = encode(prior, piece, weak, false);
            }
        }
        for (int direction = 0; direction < (queen ? 8 : 4); direction++) {
            for (int prior : RAYS[piece][direction]) {
                if (prior == strong || prior == weak) {
                    break;
                }
                if (!attacked(prior, strong, weak)) {
                    output[count++] = encode(strong, prior, weak, false);
                }
            }
        }
        return count;
    }

    /**
     * Tests a line from the extra piece to a target, respecting the strong king as a blocker.
     *
     * @param piece extra piece location
     * @param blocker strong king location
     * @param target checked square
     * @return whether the line reaches the target
     */
    private boolean attacked(int piece, int blocker, int target) {
        for (int direction = 0; direction < (queen ? 8 : 4); direction++) {
            for (int square : RAYS[piece][direction]) {
                if (square == blocker) {
                    break;
                }
                if (square == target) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Checks occupancy and king separation.
     *
     * @param strong strong king location
     * @param piece extra piece location
     * @param weak bare king location
     * @return whether the three distinct pieces satisfy king separation
     */
    private static boolean valid(int strong, int piece, int weak) {
        return piece != strong && piece != weak && kingDistance(strong, weak) > 1;
    }

    /**
     * Measures unobstructed king distance.
     *
     * @param first origin index
     * @param second destination index
     * @return number of king steps on an open board
     */
    static int kingDistance(int first, int second) {
        return Math.max(Math.abs(first % 8 - second % 8), Math.abs(first / 8 - second / 8));
    }

    /**
     * Packs three square indices and the active side into one integer.
     *
     * @param strong strong king
     * @param piece extra piece
     * @param weak bare king
     * @param defenderMoves whether the bare king moves next
     * @return table index
     */
    private static int encode(int strong, int piece, int weak, boolean defenderMoves) {
        return (strong << 13) | (piece << 7) | (weak << 1) | (defenderMoves ? 1 : 0);
    }

    /**
     * Extracts the strong king.
     *
     * @param state packed index
     * @return square index
     */
    private static int attackingKing(int state) {
        return state >>> 13;
    }

    /**
     * Extracts the extra piece.
     *
     * @param state packed index
     * @return square index
     */
    private static int officer(int state) {
        return (state >>> 7) & 63;
    }

    /**
     * Extracts the weak king.
     *
     * @param state packed index
     * @return square index
     */
    private static int defendingKing(int state) {
        return (state >>> 1) & 63;
    }

    /**
     * Precomputes unobstructed one-square king moves.
     *
     * @return neighbor list for each origin
     */
    private static int[][] createNeighbors() {
        int[][] result = new int[64][];
        for (int origin = 0; origin < 64; origin++) {
            var neighbors = new ArrayList<Integer>();
            for (int target = 0; target < 64; target++) {
                if (kingDistance(origin, target) == 1) {
                    neighbors.add(target);
                }
            }
            result[origin] = neighbors.stream().mapToInt(Integer::intValue).toArray();
        }
        return result;
    }

    /**
     * Precomputes bounded straight and diagonal rays.
     *
     * @return rays indexed by origin and direction
     */
    private static int[][][] createRays() {
        int[][] directions = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}};
        int[][][] result = new int[64][8][];
        for (int origin = 0; origin < 64; origin++) {
            for (int index = 0; index < directions.length; index++) {
                int[] direction = directions[index];
                var ray = new ArrayList<Integer>();
                int file = origin % 8 + direction[0];
                int rank = origin / 8 + direction[1];
                while (file >= 0 && file < 8 && rank >= 0 && rank < 8) {
                    ray.add(rank * 8 + file);
                    file += direction[0];
                    rank += direction[1];
                }
                result[origin][index] = ray.stream().mapToInt(Integer::intValue).toArray();
            }
        }
        return result;
    }
}
