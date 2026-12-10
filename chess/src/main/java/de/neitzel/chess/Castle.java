package de.neitzel.chess;

import static de.neitzel.chess.PieceType.KING;
import static de.neitzel.chess.PieceType.ROOK;

/** Shared coordinates for the four standard castling moves. */
enum Castle {
    /** White castles towards h1. */
    WHITE_SHORT(Side.WHITE, CastlingRight.WHITE_KINGSIDE, true),
    /** White castles towards a1. */
    WHITE_LONG(Side.WHITE, CastlingRight.WHITE_QUEENSIDE, false),
    /** Black castles towards h8. */
    BLACK_SHORT(Side.BLACK, CastlingRight.BLACK_KINGSIDE, true),
    /** Black castles towards a8. */
    BLACK_LONG(Side.BLACK, CastlingRight.BLACK_QUEENSIDE, false);

    /** Side of the castling pieces. */
    private final Side side;
    /** Historical permission for this move. */
    private final CastlingRight right;
    /** Whether the rook starts on the h-file. */
    private final boolean kingside;

    /**
     * Defines the side, right and direction of a castle.
     *
     * @param side side of the king and rook
     * @param right historical flag
     * @param kingside whether the king moves towards h
     */
    Castle(Side side, CastlingRight right, boolean kingside) {
        this.side = side;
        this.right = right;
        this.kingside = kingside;
    }

    /**
     * Returns the moving side.
     *
     * @return the castling side
     */
    Side side() {
        return side;
    }

    /**
     * Returns the king's move in standard coordinate notation.
     *
     * @return the e-file to c-file or g-file move
     */
    Move kingMove() {
        return new Move(home(4), home(kingside ? 6 : 2));
    }

    /**
     * Returns the historical castling flag.
     *
     * @return the flag removed if either involved piece loses its eligibility
     */
    CastlingRight right() {
        return right;
    }

    /**
     * Returns the rook's home square for this castle.
     *
     * @return the a-file or h-file home square
     */
    Square rookFrom() {
        return home(kingside ? 7 : 0);
    }

    /**
     * Returns the rook's destination, also the king's transit square.
     *
     * @return f-file or d-file home square
     */
    Square rookTo() {
        return home(kingside ? 5 : 3);
    }

    /**
     * Checks rights, pieces and occupancy before the attack checks.
     *
     * @param position the snapshot before the castle
     * @return whether these prerequisites are satisfied
     */
    boolean isAvailable(Position position) {
        if (!position.castlingRights().contains(right) || !new Piece(side, KING).equals(position.pieces().get(home(4)))
                || !new Piece(side, ROOK).equals(position.pieces().get(rookFrom()))) {
            return false;
        }
        for (int file = kingside ? 5 : 1; file <= (kingside ? 6 : 3); file++) {
            if (position.pieces().containsKey(home(file))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Locates a file on the home rank of the castling pieces.
     *
     * @param file requested file
     * @return the home square
     */
    private Square home(int file) {
        return new Square(file, side == Side.WHITE ? 0 : 7);
    }
}
