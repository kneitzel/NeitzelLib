package de.neitzel.chessfx;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import de.neitzel.chess.Move;
import de.neitzel.chess.Square;

/**
 * Application-supplied annotations for one game-tree node.
 *
 * @param lastMove move played to reach the node, if available
 * @param markedSquares labeled squares relevant to the position or explanation
 * @param arrows labeled model-coordinate arrows for the current explanation
 */
public record BoardMarkings(Optional<Move> lastMove, Map<Square, String> markedSquares, List<Arrow> arrows) {

    /** An unannotated board. */
    public static final BoardMarkings EMPTY = new BoardMarkings(Optional.empty(), Map.of(), List.of());

    /**
     * Copies the collections and validates the text alternatives.
     *
     * @param lastMove move played to reach the node, if available
     * @param markedSquares labeled squares relevant to the position or explanation
     * @param arrows labeled model-coordinate arrows for the current explanation
     * @throws IllegalArgumentException if a marked square lacks a description
     */
    public BoardMarkings {
        Objects.requireNonNull(lastMove, "lastMove");
        markedSquares = Map.copyOf(markedSquares);
        arrows = List.copyOf(arrows);
        if (markedSquares.values().stream().anyMatch(String::isBlank)) {
            throw new IllegalArgumentException("Expected a description for each marked square");
        }
    }

    /**
     * A directed annotation from one board square to another.
     *
     * @param from arrow origin
     * @param to arrow destination
     * @param label accessible description of what this arrow represents
     */
    public record Arrow(Square from, Square to, String label) {

        /**
         * Validates the endpoints and meaningful description.
         *
         * @param from arrow origin
         * @param to arrow destination
         * @param label accessible description of what this arrow represents
         * @throws IllegalArgumentException if the endpoints are equal or the label is empty
         */
        public Arrow {
            Objects.requireNonNull(from, "from");
            Objects.requireNonNull(to, "to");
            Objects.requireNonNull(label, "label");
            if (from.equals(to) || label.isBlank()) {
                throw new IllegalArgumentException("Expected distinct endpoints and a nonempty arrow label");
            }
        }
    }
}
