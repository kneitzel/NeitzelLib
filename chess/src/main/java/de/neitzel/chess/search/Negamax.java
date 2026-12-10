package de.neitzel.chess.search;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.ToIntFunction;

import de.neitzel.chess.BoardTraversal;
import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.PieceType;
import de.neitzel.chess.Position;
import de.neitzel.chess.game.DrawClaim;
import de.neitzel.chess.game.GameResult;
import de.neitzel.chess.game.GameRules;

/** Fixed-depth reference search with fail-soft alpha-beta bounds. */
public final class Negamax {

    /** Root score for immediate mate, reduced by distance in half-moves. */
    public static final int MATE = 100_000;
    /** Endpoint of the full search window, outside all attainable scores. */
    public static final int INFINITY = 1_000_000;
    /** Largest accepted absolute static evaluation, leaving room for mate scores. */
    private static final int STATIC_MAX = 90_000;
    /** Maximum stack depth including quieting moves. */
    static final int MAX_PLY = 256;

    /** Whether to extend tactical leaves. */
    private final Horizon horizon;

    /** Number of cache buckets, or zero to use the uncached reference. */
    private final int cacheCapacity;

    /** Returns a bounded static estimate from the perspective of the active side. */
    private final ToIntFunction<Position> evaluator;
    /** Independently selectable search methods. */
    private final Options options;

    /**
     * Creates a search with a configurable evaluation function.
     *
     * @param evaluator active-side score for a nonterminal leaf
     */
    public Negamax(ToIntFunction<Position> evaluator) {
        this(evaluator, Horizon.STATIC);
    }

    /**
     * Creates a search with a selected horizon strategy.
     *
     * @param evaluator active-side score for a nonterminal leaf
     * @param horizon treatment at the fixed depth boundary
     */
    public Negamax(ToIntFunction<Position> evaluator, Horizon horizon) {
        this(evaluator, horizon, 0);
    }

    /**
     * Creates a search with an optional bounded transposition table.
     *
     * @param evaluator active-side score for a nonterminal leaf
     * @param horizon treatment at the fixed depth boundary
     * @param cacheCapacity number of buckets, or zero to disable the table
     * @throws IllegalArgumentException if the capacity is negative
     */
    public Negamax(ToIntFunction<Position> evaluator, Horizon horizon, int cacheCapacity) {
        this(evaluator, horizon, cacheCapacity, Options.REFERENCE);
    }

    /**
     * Configures complete or selective comparisons over the same search implementation.
     *
     * @param evaluator active-side score for a nonterminal leaf
     * @param horizon treatment at the fixed depth boundary
     * @param cacheCapacity number of buckets, or zero to disable the table
     * @param options opt-in search methods
     * @throws IllegalArgumentException if the capacity is negative
     */
    public Negamax(ToIntFunction<Position> evaluator, Horizon horizon, int cacheCapacity, Options options) {
        this.options = Objects.requireNonNull(options, "options");
        if (cacheCapacity < 0) {
            throw new IllegalArgumentException("Expected a nonnegative cache capacity");
        }
        this.cacheCapacity = cacheCapacity;
        this.evaluator = Objects.requireNonNull(evaluator, "evaluator");
        this.horizon = Objects.requireNonNull(horizon, "horizon");
    }

    /** Treatment of nonterminal positions at the depth limit. */
    public enum Horizon {
        /** Stops after the static evaluation. */
        STATIC,
        /** Extends captures, promotions and all replies to check. */
        QUIESCENCE
    }

    /**
     * Switches that can be compared individually against the reference search.
     *
     * @param principalVariation search later moves with a trial window and complete re-search
     * @param aspiration center the next root window on the prior score with full fallback
     * @param lateMoveReduction selectively reduce late quiet moves
     * @param nullMove try a reduced hypothetical pass for bounded interior nodes
     */
    public record Options(boolean principalVariation, boolean aspiration, boolean lateMoveReduction, boolean nullMove) {

        /** Complete baseline with the original full root and child windows. */
        public static final Options REFERENCE = new Options(false, false, false, false);
    }

    /**
     * Indicates whether iterative deepening should try an aspiration window.
     *
     * @return whether the root should try a narrow window first
     */
    boolean usesAspiration() {
        return options.aspiration();
    }

    /**
     * Searches a full score window along one path.
     *
     * @param path known chronology, with the position to search last
     * @param depth half-moves to search before static evaluation
     * @return exact result for the explored depth
     */
    public SearchResult search(List<Position> path, int depth) {
        return search(path, depth, -INFINITY, INFINITY);
    }

    /**
     * Searches within the given score window.
     *
     * @param path known chronology, with the position to search last
     * @param depth half-moves to search before static evaluation
     * @param alpha lower window edge
     * @param beta upper window edge
     * @return fail-soft score and associated variation or claim
     * @throws IllegalArgumentException if the depth, history, window or evaluator score is outside the contract
     */
    public SearchResult search(List<Position> path, int depth, int alpha, int beta) {
        return search(path, depth, alpha, beta, newTable(), null);
    }

    /**
     * Creates a table owned by one standalone or iterative search.
     *
     * @return empty cache, or null when caching is disabled
     */
    TranspositionTable newTable() {
        return cacheCapacity == 0 ? null : new TranspositionTable(cacheCapacity);
    }

    /**
     * Runs a fixed-depth iteration with request-scoped controls.
     *
     * @param path known chronology
     * @param depth remaining reference depth at the root
     * @param alpha lower window edge
     * @param beta upper window edge
     * @param table cache owned by the request, or null
     * @param budget shared budget, or null for unrestricted search
     * @return the completed iteration
     */
    SearchResult search(List<Position> path, int depth, int alpha, int beta, TranspositionTable table, SearchBudget budget) {
        if (path.isEmpty() || depth < 0 || depth > SearchLimits.MAX_DEPTH || alpha >= beta || alpha < -INFINITY || beta > INFINITY) {
            throw new IllegalArgumentException("Expected a nonempty history, depth in 0–128 and a valid search window");
        }
        var history = new ArrayList<>(path);
        var cursor = new BoardTraversal(history.getLast());
        Line line = visit(history, cursor, table, budget, depth, alpha, beta, 0, true);
        return new SearchResult(line.score(), bound(line.score(), alpha, beta), line.moves(), line.claim());
    }

    /**
     * Classifies a fail-soft result against the unchanged incoming window.
     *
     * @param value returned search value
     * @param alpha original lower edge
     * @param beta original upper edge
     * @return the relation to that window
     */
    private static SearchResult.Bound bound(int value, int alpha, int beta) {
        return value <= alpha ? SearchResult.Bound.UPPER
                : value >= beta ? SearchResult.Bound.LOWER : SearchResult.Bound.EXACT;
    }

    /**
     * Visits one node and restores the cursor and history on return.
     *
     * @param history positions up to the node
     * @param cursor cursor at the node
     * @param table cache owned by this search, or null
     * @param budget request limits, or null
     * @param depth remaining search depth
     * @param alpha lower window edge
     * @param beta upper window edge
     * @param ply distance from the root in half-moves
     * @param realPath whether the branch contains only legal played moves
     * @return best examined line, fail-soft at a window edge
     */
    private Line visit(List<Position> history, BoardTraversal cursor, TranspositionTable table, SearchBudget budget,
                       int depth, int alpha, int beta, int ply, boolean realPath) {
        if (budget != null) {
            budget.visit();
        }
        Position position = history.getLast();
        List<Move> moves = cursor.legalMoves().moves();
        Optional<GameResult> automatic = GameRules.automaticResult(realPath ? history : List.of(position), cursor.legalMoves());
        if (automatic.isPresent()) {
            int value = automatic.get().winner().isPresent() ? -MATE + ply : 0;
            return new Line(value, List.of(), Optional.empty());
        }

        long key = cursor.key();
        boolean cacheable = table != null && depth > 0;
        var cached = cacheable ? table.probe(key, position, moves) : Optional.<TranspositionTable.Entry>empty();
        if (cached.isPresent()) {
            var entry = cached.get();
            int score = entry.scoreAt(ply);
            if (entry.matchesContext(history, depth)
                    && (entry.bound() == SearchResult.Bound.EXACT
                    || entry.bound() == SearchResult.Bound.LOWER && score >= beta
                    || entry.bound() == SearchResult.Bound.UPPER && score <= alpha)) {
                return new Line(score, entry.variation(), Optional.empty());
            }
        }
        int originalAlpha = alpha;
        Optional<SearchResult.Claim> claim = realPath ? drawClaim(history, cursor, moves) : Optional.empty();
        if (realPath && options.nullMove() && claim.isEmpty() && ply > 0 && depth >= 3 && beta == alpha + 1
                && Math.abs(beta) <= STATIC_MAX && nullMoveEligible(position)) {
            int trial = nullMoveTrial(position, budget, depth, beta, ply);
            if (trial >= beta && Math.abs(trial) <= STATIC_MAX) {
                return new Line(trial, List.of(), Optional.empty());
            }
        }
        Line best = new Line(claim.isPresent() ? 0 : -INFINITY, List.of(), claim);
        if (depth == 0) {
            if (horizon == Horizon.STATIC) {
                return withStaticValue(best, position);
            }
            if (ply == MAX_PLY) {
                if (budget != null) {
                    throw new SearchBudget.Abort(SearchReport.Reason.TRAVERSAL_LIMIT);
                }
                throw new IllegalStateException("Quiescence reached the supported traversal depth");
            }
            if (!ChessRules.isInCheck(position, position.sideToMove())) {
                best = withStaticValue(best, position);
                moves = moves.stream().filter(move -> StaticExchange.isTactical(position, move)).toList();
            }
        }
        if (horizon == Horizon.QUIESCENCE && best.score() < beta) {
            moves = tacticalOrder(position, cursor, moves, budget);
        }

        if (cached.isPresent()) {
            Move hashMove = cached.get().variation().getFirst();
            var ordered = new ArrayList<>(moves);
            ordered.remove(hashMove);
            ordered.addFirst(hashMove);
            moves = ordered;
        }

        boolean reduceQuiet = options.lateMoveReduction() && depth >= 3
                && !ChessRules.isInCheck(position, position.sideToMove());
        for (int index = 0; index < moves.size(); index++) {
            Move move = moves.get(index);
            if (best.score() >= beta) {
                break;
            }
            alpha = Math.max(alpha, best.score());
            cursor.play(move);
            history.add(cursor.position());
            Line child;
            try {
                boolean late = reduceQuiet && index >= 4 && !StaticExchange.isTactical(position, move)
                        && !ChessRules.isInCheck(history.getLast(), history.getLast().sideToMove());
                int nextDepth = Math.max(0, depth - 1);
                Line reduced = late ? visit(history, cursor, table, budget, nextDepth - 1, -alpha - 1, -alpha,
                        ply + 1, realPath) : null;
                if (reduced != null && -reduced.score() <= alpha) {
                    child = reduced;
                } else if (options.principalVariation() && depth > 0 && index > 0 && beta > alpha + 1) {
                    child = visit(history, cursor, table, budget, nextDepth, -alpha - 1, -alpha, ply + 1, realPath);
                    if (-child.score() > alpha && -child.score() < beta) {
                        child = visit(history, cursor, table, budget, nextDepth, -beta, -alpha, ply + 1, realPath);
                    }
                } else {
                    child = visit(history, cursor, table, budget, nextDepth, -beta, -alpha, ply + 1, realPath);
                }
            } finally {
                history.removeLast();
                cursor.undo();
            }
            int value = -child.score();
            if (value > best.score()) {
                var variation = new ArrayList<Move>();
                variation.add(move);
                variation.addAll(child.moves());
                best = new Line(value, variation, Optional.empty());
            }
        }
        if (cacheable) {
            table.store(key, history, depth, ply, best.score(), bound(best.score(), originalAlpha, beta), best.moves());
        }
        return best;
    }

    /**
     * Checks conservative material and rule guards for the selective null move.
     *
     * @param position candidate position
     * @return whether a hypothetical pass can be tried
     */
    static boolean nullMoveEligible(Position position) {
        if (position.pieces().size() <= 7 || position.halfmoveClock() >= 90
                || ChessRules.isInCheck(position, position.sideToMove())) {
            return false;
        }
        return position.pieces().values().stream().anyMatch(piece -> piece.side() == position.sideToMove()
                && piece.type() != PieceType.KING && piece.type() != PieceType.PAWN);
    }

    /**
     * Searches a hypothetical pass in an isolated branch with en passant cleared.
     *
     * @param position real node before the fictitious pass
     * @param budget common node and time limits
     * @param depth real node's remaining depth
     * @param beta fail-high target for the real node
     * @param ply real node's distance in half-moves
     * @return reduced trial value from the real side to move
     */
    private int nullMoveTrial(Position position, SearchBudget budget, int depth, int beta, int ply) {
        Position passed = new Position(position.pieces(), position.sideToMove().opposite(), position.castlingRights(),
                Optional.empty(), position.halfmoveClock(), position.fullmoveNumber());
        var path = new ArrayList<>(List.of(passed));
        return -visit(path, new BoardTraversal(passed), null, budget, depth - 3, -beta, -beta + 1, ply + 1, false).score();
    }

    /**
     * Compares the static estimate with a draw claim when the position can stand pat.
     *
     * @param best best current choice
     * @param position nonterminal position
     * @return improved static line or the previous choice
     */
    private Line withStaticValue(Line best, Position position) {
        int score = evaluator.applyAsInt(position);
        if (score < -STATIC_MAX || score > STATIC_MAX) {
            throw new IllegalArgumentException("Static score overlaps the reserved mate score range");
        }
        return score > best.score() ? new Line(score, List.of(), Optional.empty()) : best;
    }

    /**
     * Ranks tactical moves by exchange value without removing losing exchanges.
     *
     * @param position parent board
     * @param cursor cursor at the parent
     * @param moves already legal candidates
     * @param budget request limits, or null
     * @return ordered moves, with tactical candidates first
     */
    private static List<Move> tacticalOrder(Position position, BoardTraversal cursor, List<Move> moves, SearchBudget budget) {
        return moves.stream().map(move -> new RatedMove(move, StaticExchange.isTactical(position, move)
                        ? StaticExchange.score(cursor, move, budget) : -INFINITY))
                .sorted(Comparator.comparingInt(RatedMove::priority).reversed()).map(RatedMove::move).toList();
    }

    /**
     * A move with its precomputed ordering value.
     *
     * @param move legal move
     * @param priority exchange estimate, or the quiet-move sentinel
     */
    private record RatedMove(Move move, int priority) {
    }

    /**
     * Finds an available current or announced draw claim for the active side.
     *
     * @param history applicable repetition history
     * @param cursor cursor at the current position
     * @param moves already verified legal moves
     * @return a zero-valued alternative if the rules permit one
     */
    private static Optional<SearchResult.Claim> drawClaim(List<Position> history, BoardTraversal cursor, List<Move> moves) {
        Position position = history.getLast();
        if (position.halfmoveClock() >= 100) {
            return Optional.of(new SearchResult.Claim(DrawClaim.FIFTY_MOVE_RULE, Optional.empty()));
        }
        if (history.size() >= 5 && GameRules.occurrences(history, position) >= 3) {
            return Optional.of(new SearchResult.Claim(DrawClaim.THREEFOLD_REPETITION, Optional.empty()));
        }
        if (position.halfmoveClock() < 99 && history.size() < 4) {
            return Optional.empty();
        }
        for (Move move : moves) {
            cursor.play(move);
            try {
                Position next = cursor.position();
                if (next.halfmoveClock() >= 100) {
                    return Optional.of(new SearchResult.Claim(DrawClaim.FIFTY_MOVE_RULE, Optional.of(move)));
                }
                if (history.size() >= 4 && GameRules.occurrences(history, next) >= 2) {
                    return Optional.of(new SearchResult.Claim(DrawClaim.THREEFOLD_REPETITION, Optional.of(move)));
                }
            } finally {
                cursor.undo();
            }
        }
        return Optional.empty();
    }

    /**
     * Score and choices used while building a principal variation.
     *
     * @param score perspective of the active side at this node
     * @param moves best examined sequence
     * @param claim claim available when the selected action is a draw
     */
    private record Line(int score, List<Move> moves, Optional<SearchResult.Claim> claim) {
    }
}
