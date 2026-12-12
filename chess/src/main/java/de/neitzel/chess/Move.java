package de.neitzel.chess;

import java.util.Objects;
import java.util.Optional;

/**
 * A proposed move independent of the position on which it is played.
 *
 * @param from origin square
 * @param to destination square
 * @param promotion requested new piece type when promoting
 */
public record Move(Square from, Square to, Optional<PieceType> promotion) {

    /**
     * Creates a move with distinct endpoints and a valid promotion choice.
     *
     * @param from origin square
     * @param to destination square
     * @param promotion requested new piece type when promoting
     * @throws NullPointerException if a component is null
     * @throws IllegalArgumentException if the endpoints coincide or the promotion type is invalid
     */
    public Move {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(promotion, "promotion");
        if (from.equals(to)) {
            throw new IllegalArgumentException("The move must change squares");
        }
        if (promotion.filter(type -> type == PieceType.PAWN || type == PieceType.KING).isPresent()) {
            throw new IllegalArgumentException("Promotion requires a queen, rook, bishop or knight");
        }
    }

    /**
     * Creates a proposed move without a promotion choice.
     *
     * @param from origin square
     * @param to destination square
     * @throws NullPointerException if either square is null
     * @throws IllegalArgumentException if the endpoints coincide
     */
    public Move(Square from, Square to) {
        this(from, to, Optional.empty());
    }
}
