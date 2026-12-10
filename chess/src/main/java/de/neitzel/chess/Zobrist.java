package de.neitzel.chess;

import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;

/** Stable lookup keys for piece placement and reversible board state. */
public final class Zobrist {

    /** Packed offsets for every piece category and side. */
    private static final int PLACEMENTS = 2 * PieceType.values().length * 64;
    /** Offset of the castling bit table. */
    private static final int CASTLING = PLACEMENTS;
    /** Offset of the raw en passant target table. */
    private static final int EN_PASSANT = CASTLING + CastlingRight.values().length;
    /** Index of the active-side key. */
    private static final int BLACK_TO_MOVE = EN_PASSANT + 64;
    /** Seeded table shared by recomputation and incremental updates. */
    private static final long[] KEYS = new SplittableRandom(0x4e4368657373L).longs(BLACK_TO_MOVE + 1).toArray();

    /** Utility class. */
    private Zobrist() {
    }

    /**
     * Recalculates the raw board-state key from a snapshot.
     * History and counters belong to a separate cache validity check.
     *
     * @param position snapshot to hash
     * @return the 64-bit key
     */
    public static long key(Position position) {
        long value = state(position.sideToMove(), position.castlingRights(), position.enPassantTarget());
        for (var entry : position.pieces().entrySet()) {
            value ^= piece(entry.getKey(), entry.getValue());
        }
        return value;
    }

    /**
     * Returns the key component for one occupied square.
     *
     * @param square piece location
     * @param piece occupant
     * @return its XOR component
     */
    static long piece(Square square, Piece piece) {
        int type = piece.side().ordinal() * PieceType.values().length + piece.type().ordinal();
        return KEYS[type * 64 + index(square)];
    }

    /**
     * Returns the active-side and special-rights components.
     *
     * @param side active side
     * @param rights castling rights
     * @param target raw en passant target
     * @return their combined XOR component
     */
    static long state(Side side, Set<CastlingRight> rights, Optional<Square> target) {
        long value = side == Side.BLACK ? KEYS[BLACK_TO_MOVE] : 0L;
        for (CastlingRight right : rights) {
            value ^= KEYS[CASTLING + right.ordinal()];
        }
        return target.isPresent() ? value ^ KEYS[EN_PASSANT + index(target.get())] : value;
    }

    /**
     * Indexes a square in rank-major order.
     *
     * @param square board location
     * @return index from zero to 63
     */
    private static int index(Square square) {
        return square.rank() * 8 + square.file();
    }
}
