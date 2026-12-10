package de.neitzel.chess.evaluation;

/** Independently selectable contributors to the static score. */
public enum EvaluationFeature {
    /** Value of the occupied pieces regardless of their squares. */
    MATERIAL,
    /** Piece-square bonuses for the current phase. */
    PIECE_SQUARE,
    /** Reachable attack squares for mobile pieces. */
    MOBILITY,
    /** Leaving a traditional home square with a minor piece. */
    DEVELOPMENT,
    /** Geometric influence over the four central squares. */
    CENTER_CONTROL,
    /** Rook on a file without a friendly pawn. */
    ROOK_FILE,
    /** Bishops on opposite square colors. */
    BISHOP_PAIR,
    /** An attack into the opposing king's immediate neighborhood. */
    KING_ATTACK,
    /** Pawns in front of a friendly king. */
    PAWN_SHIELD,
    /** A pawn whose adjacent files contain no friendly pawn. */
    ISOLATED_PAWN,
    /** An extra pawn behind another friendly pawn on its file. */
    DOUBLED_PAWN,
    /** A pawn with no opposing pawn ahead on its own or adjoining files. */
    PASSED_PAWN
}
