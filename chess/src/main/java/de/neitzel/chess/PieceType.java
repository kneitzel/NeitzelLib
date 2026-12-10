package de.neitzel.chess;

/** The movement and promotion categories of chess pieces. */
public enum PieceType {
    /** A pawn moves forward and captures diagonally. */
    PAWN,
    /** A knight jumps in an L shape. */
    KNIGHT,
    /** A bishop slides diagonally. */
    BISHOP,
    /** A rook slides along ranks and files. */
    ROOK,
    /** A queen slides along ranks, files and diagonals. */
    QUEEN,
    /** A king moves one square and may participate in castling. */
    KING
}
