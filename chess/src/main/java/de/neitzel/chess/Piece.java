package de.neitzel.chess;

import java.util.Objects;

/**
 * The side and type occupying a square.
 *
 * @param side side the piece belongs to
 * @param type movement category of the piece
 */
public record Piece(Side side, PieceType type) {

    /**
     * Creates a piece of the given side and type.
     *
     * @param side side the piece belongs to
     * @param type movement category of the piece
     * @throws NullPointerException if either component is null
     */
    public Piece {
        Objects.requireNonNull(side, "side");
        Objects.requireNonNull(type, "type");
    }
}
