package de.neitzel.chess.game;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;

/** A single played line with its own move history and adjudication. */
public final class Game {

    /** Known positions in chronological order, including the root. */
    private final List<Position> positions = new ArrayList<>();
    /** Moves from the root to the current position. */
    private final List<Move> moves = new ArrayList<>();
    /** Result when the game has finished. */
    private Optional<GameResult> result;

    /**
     * Opens a game with the given position as its first known occurrence.
     *
     * @param start starting position
     */
    public Game(Position start) {
        positions.add(Objects.requireNonNull(start, "start"));
        result = GameRules.automaticResult(positions);
    }

    /**
     * Replays a saved line and restores its recorded outcome.
     * Automatically adjudicated outcomes must agree with the replayed game.
     *
     * @param start starting position
     * @param moves chronological legal moves
     * @param recorded outcome stored with the saved line
     * @return restored game
     * @throws IllegalArgumentException if an automatic result conflicts with the saved outcome
     */
    public static Game restore(Position start, List<Move> moves, Optional<GameResult> recorded) {
        Objects.requireNonNull(recorded, "recorded");
        var game = new Game(start);
        moves.forEach(game::play);
        if (game.result.isPresent() && !game.result.equals(recorded)
                || game.result.isEmpty() && recorded.filter(Game::isAutomatic).isPresent()) {
            throw new IllegalArgumentException("The saved outcome conflicts with the replayed game");
        }
        game.result = recorded;
        return game;
    }

    /**
     * Identifies outcomes that must already have been detected when replaying the moves.
     *
     * @param outcome recorded result
     * @return whether the rules apply without further player action
     */
    private static boolean isAutomatic(GameResult outcome) {
        return switch (outcome.reason()) {
            case CHECKMATE, STALEMATE, DEAD_POSITION, FIVEFOLD_REPETITION, SEVENTY_FIVE_MOVE_RULE -> true;
            default -> false;
        };
    }

    /**
     * Returns the current position.
     *
     * @return the last known snapshot
     */
    public Position position() {
        return positions.getLast();
    }

    /**
     * Returns a copy of the position path.
     *
     * @return root and subsequent positions in order
     */
    public List<Position> positions() {
        return List.copyOf(positions);
    }

    /**
     * Returns the played moves.
     *
     * @return immutable copy of the recorded move line
     */
    public List<Move> moves() {
        return List.copyOf(moves);
    }

    /**
     * Returns the result if the game has ended.
     *
     * @return the current termination result
     */
    public Optional<GameResult> result() {
        return result;
    }

    /**
     * Determines the next position and automatic result before changing the game.
     *
     * @param move move chosen by the active side
     * @return the new position
     * @throws IllegalArgumentException if the move is illegal
     * @throws IllegalStateException if the game has ended
     * @throws ArithmeticException if the move or result calculation exceeds the supported counter range
     */
    public Position play(Move move) {
        requireInProgress();
        Position next = ChessRules.play(position(), move);
        var nextHistory = new ArrayList<>(positions);
        nextHistory.add(next);
        Optional<GameResult> nextResult = GameRules.automaticResult(nextHistory);
        positions.add(next);
        moves.add(move);
        result = nextResult;
        return next;
    }

    /**
     * Claims a draw for the active side, optionally on the basis of an announced move.
     *
     * @param claim draw rule to apply
     * @param announcedMove move the player would have played, if supplied
     * @return whether the claim succeeded
     * @throws IllegalStateException if the game has ended
     */
    public boolean claimDraw(DrawClaim claim, Optional<Move> announcedMove) {
        requireInProgress();
        if (!GameRules.canClaim(positions, claim, announcedMove)) {
            return false;
        }
        result = Optional.of(GameRules.draw(switch (claim) {
            case FIFTY_MOVE_RULE -> GameResult.Reason.FIFTY_MOVE_RULE;
            case THREEFOLD_REPETITION -> GameResult.Reason.THREEFOLD_REPETITION;
        }));
        return true;
    }

    /**
     * Records a player's resignation.
     *
     * @param side side that resigned
     * @throws IllegalStateException if the game has ended
     */
    public void resign(Side side) {
        requireInProgress();
        Side opponent = side.opposite();
        result = Optional.of(GameRules.cannotMate(position(), opponent)
                ? GameRules.draw(GameResult.Reason.RESIGNATION_DRAW)
                : new GameResult(Optional.of(opponent), GameResult.Reason.RESIGNATION));
    }

    /**
     * Records a draw agreed by both players.
     *
     * @throws IllegalStateException if the game has ended
     */
    public void agreeDraw() {
        requireInProgress();
        result = Optional.of(GameRules.draw(GameResult.Reason.DRAW_AGREEMENT));
    }

    /**
     * Adjudicates a clock flag reported by the playing session.
     *
     * @param flagged side whose time ran out
     * @throws IllegalStateException if the game has ended
     */
    public void flagFell(Side flagged) {
        requireInProgress();
        result = Optional.of(GameRules.timeForfeit(position(), flagged));
    }

    /**
     * Rejects attempts to mutate a finished game.
     *
     * @throws IllegalStateException if the result has already been recorded
     */
    private void requireInProgress() {
        if (result.isPresent()) {
            throw new IllegalStateException("The game has already ended");
        }
    }
}
