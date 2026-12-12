package de.neitzel.chess;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import static de.neitzel.chess.PieceType.BISHOP;
import static de.neitzel.chess.PieceType.KING;
import static de.neitzel.chess.PieceType.KNIGHT;
import static de.neitzel.chess.PieceType.PAWN;
import static de.neitzel.chess.PieceType.QUEEN;
import static de.neitzel.chess.PieceType.ROOK;

/**
 * Immutable snapshot of the board and rule state at one point in a game.
 * Legal play and game history are handled separately.
 *
 * @param pieces pieces indexed by occupied square
 * @param sideToMove next side to play
 * @param castlingRights rights retained from earlier moves
 * @param enPassantTarget raw target square left by the preceding double pawn step, if present
 * @param halfmoveClock number of half-moves since the last capture or pawn move
 * @param fullmoveNumber move number starting at one and incremented after Black's move
 */
public record Position(
        Map<Square, Piece> pieces,
        Side sideToMove,
        Set<CastlingRight> castlingRights,
        Optional<Square> enPassantTarget,
        int halfmoveClock,
        int fullmoveNumber) {

    /** Piece order on both back ranks, beginning at the a-file. */
    private static final List<PieceType> BACK_RANK =
            List.of(ROOK, KNIGHT, BISHOP, QUEEN, KING, BISHOP, KNIGHT, ROOK);

    /**
     * Captures a position with immutable copies of its collections.
     *
     * @param pieces pieces indexed by occupied square
     * @param sideToMove next side to play
     * @param castlingRights rights retained from earlier moves
     * @param enPassantTarget raw target square left by the preceding double pawn step, if present
     * @param halfmoveClock number of half-moves since the last capture or pawn move
     * @param fullmoveNumber move number starting at one and incremented after Black's move
     * @throws NullPointerException if a reference component or collection element is null
     * @throws IllegalArgumentException if either counter lies outside its range
     */
    public Position {
        pieces = Map.copyOf(pieces);
        Objects.requireNonNull(sideToMove, "sideToMove");
        castlingRights = Set.copyOf(castlingRights);
        Objects.requireNonNull(enPassantTarget, "enPassantTarget");
        if (halfmoveClock < 0 || fullmoveNumber < 1) {
            throw new IllegalArgumentException("Expected a nonnegative half-move clock and a positive move number");
        }
    }

    /**
     * Places both sides in the standard starting arrangement.
     *
     * @return the initial position with White to move
     */
    public static Position initial() {
        Map<Square, Piece> pieces = new HashMap<>();
        for (int file = 0; file < BACK_RANK.size(); file++) {
            PieceType backRankPiece = BACK_RANK.get(file);
            pieces.put(new Square(file, 0), new Piece(Side.WHITE, backRankPiece));
            pieces.put(new Square(file, 1), new Piece(Side.WHITE, PAWN));
            pieces.put(new Square(file, 6), new Piece(Side.BLACK, PAWN));
            pieces.put(new Square(file, 7), new Piece(Side.BLACK, backRankPiece));
        }
        return new Position(pieces, Side.WHITE, EnumSet.allOf(CastlingRight.class), Optional.empty(), 0, 1);
    }

    /**
     * Looks up the occupant of a square.
     *
     * @param square square to query
     * @return the piece when the square is occupied
     * @throws NullPointerException if the square is null
     */
    public Optional<Piece> pieceAt(Square square) {
        return Optional.ofNullable(pieces.get(Objects.requireNonNull(square, "square")));
    }

    /**
     * Copies the board into an independently mutable map.
     * The caller owns the returned map and can use it to construct another snapshot.
     *
     * @return an editable copy indexed by square
     */
    public Map<Square, Piece> copyBoard() {
        return new HashMap<>(pieces);
    }
}
