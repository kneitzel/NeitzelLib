package de.neitzel.chess;

/** The four independent castling rights remembered by a position. */
public enum CastlingRight {
    /** White may still be eligible to castle towards the h-file. */
    WHITE_KINGSIDE,
    /** White may still be eligible to castle towards the a-file. */
    WHITE_QUEENSIDE,
    /** Black may still be eligible to castle towards the h-file. */
    BLACK_KINGSIDE,
    /** Black may still be eligible to castle towards the a-file. */
    BLACK_QUEENSIDE
}
