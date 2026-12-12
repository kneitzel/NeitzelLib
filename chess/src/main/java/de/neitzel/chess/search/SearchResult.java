package de.neitzel.chess.search;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

import de.neitzel.chess.Move;
import de.neitzel.chess.game.DrawClaim;

/**
 * Result from one completed fixed-depth search.
 *
 * @param score score from the root side's point of view
 * @param bound relation between the score and the true value at the requested depth
 * @param principalVariation best examined sequence, empty for an immediate draw claim or terminal position
 * @param claim draw action selected at the root, if any
 */
public record SearchResult(int score, Bound bound, List<Move> principalVariation, Optional<Claim> claim) {

    /** Copies the variation before exposing the search result.
     * @param score score from the root side's point of view
     * @param bound relation between the score and the true value at the requested depth
     * @param principalVariation best examined sequence, empty for an immediate draw claim or terminal position
     * @param claim draw action selected at the root, if any
     */
    public SearchResult {
        principalVariation = List.copyOf(principalVariation);
    }

    /**
     * Decodes the distance of an encoded mate score. The sign of {@link #score()}
     * identifies the side delivering mate, including at a terminal position.
     *
     * @return the unsigned mate distance in half-moves, or empty for a centipawn score
     */
    public OptionalInt mateDistance() {
        long distance = Negamax.MATE - Math.abs((long) score);
        return distance >= 0 && distance <= Negamax.MAX_PLY ? OptionalInt.of((int) distance) : OptionalInt.empty();
    }

    /** Whether the returned score is a value or a bound. */
    public enum Bound {
        /** The value was resolved within the requested window. */
        EXACT,
        /** The score is at or above the upper edge of the window. */
        LOWER,
        /** The score is at or below the lower edge of the window. */
        UPPER
    }

    /**
     * A possible declaration of a draw, valued at zero when available.
     *
     * @param rule reason for the claim
     * @param announcedMove legal move on which the claim depends, if any
     */
    public record Claim(DrawClaim rule, Optional<Move> announcedMove) {
    }
}
