package de.neitzel.chess.game;

/** The draw rules that require a player to claim them. */
public enum DrawClaim {
    /** The same position has occurred, or would occur after the announced move, three times. */
    THREEFOLD_REPETITION,
    /** Fifty full moves have passed, or would pass after the announced move, without capture or pawn move. */
    FIFTY_MOVE_RULE
}
