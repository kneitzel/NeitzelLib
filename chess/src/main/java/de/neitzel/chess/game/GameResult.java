package de.neitzel.chess.game;

import java.util.Objects;
import java.util.Optional;

import de.neitzel.chess.Side;

/**
 * The recorded result and reason of a finished game.
 *
 * @param winner winning side, empty for a draw
 * @param reason rule or action that ended the game
 */
public record GameResult(Optional<Side> winner, Reason reason) {

    /**
     * Validates the relationship between the winner and the reason.
     *
     * @param winner winning side, empty for a draw
     * @param reason rule or action that ended the game
     * @throws NullPointerException if a component is null
     * @throws IllegalArgumentException if the outcome does not match the reason
     */
    public GameResult {
        Objects.requireNonNull(winner, "winner");
        Objects.requireNonNull(reason, "reason");
        boolean isDecisive = switch (reason) {
            case CHECKMATE, RESIGNATION, TIME_FORFEIT -> true;
            default -> false;
        };
        if (isDecisive != winner.isPresent()) {
            throw new IllegalArgumentException("The winner does not match the termination reason");
        }
    }

    /** The reasons an over-the-board game can end in this model. */
    public enum Reason {
        /** The side to move is checked and has no legal reply. */
        CHECKMATE,
        /** The side to move has no legal move and is not checked. */
        STALEMATE,
        /** Neither side can mate by any legal continuation. */
        DEAD_POSITION,
        /** A player made a valid threefold repetition claim. */
        THREEFOLD_REPETITION,
        /** The position occurred five times. */
        FIVEFOLD_REPETITION,
        /** A player made a valid fifty-move claim. */
        FIFTY_MOVE_RULE,
        /** The seventy-five-move limit was reached. */
        SEVENTY_FIVE_MOVE_RULE,
        /** A player resigned. */
        RESIGNATION,
        /** A player resigned and the opponent could not mate. */
        RESIGNATION_DRAW,
        /** The players agreed to a draw. */
        DRAW_AGREEMENT,
        /** A player lost on time. */
        TIME_FORFEIT,
        /** A player ran out of time and the opponent could not mate. */
        TIME_FORFEIT_DRAW
    }
}
