package de.neitzel.chess;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import static de.neitzel.chess.PieceType.KING;

/** Validates move legality and checks on standard chess positions. */
public final class ChessRules {

    /** Utility class. */
    private ChessRules() {
    }

    /**
     * Lists the legal moves of the active side.
     *
     * @param position snapshot to examine
     * @return the legal moves in deterministic generation order
     */
    public static List<Move> legalMoves(Position position) {
        return legalMoves(position, new PositionCursor(position));
    }

    /**
     * Binds generated legal moves to the position they describe for reuse in adjudication.
     *
     * @param position snapshot to examine
     * @return the snapshot and its legal moves
     */
    public static LegalMoves legalMoveSet(Position position) {
        return new LegalMoves(position, legalMoves(position));
    }

    /**
     * Checks whether a proposed move is legal in the given position.
     *
     * @param position snapshot to examine
     * @param move candidate to check
     * @return whether the move respects movement and king-safety rules
     */
    public static boolean isLegal(Position position, Move move) {
        Objects.requireNonNull(move, "move");
        return MoveGenerator.pseudoLegalMoves(position).contains(move)
                && keepsKingSafe(position, new PositionCursor(position), move);
    }

    /**
     * Applies a legal move to a new snapshot.
     *
     * @param position starting snapshot
     * @param move move to play
     * @return the resulting position
     * @throws IllegalArgumentException if the move is illegal
     */
    public static Position play(Position position, Move move) {
        Objects.requireNonNull(move, "move");
        var cursor = new PositionCursor(position);
        if (!MoveGenerator.pseudoLegalMoves(position).contains(move) || !keepsKingSafe(position, cursor, move)) {
            throw new IllegalArgumentException("Illegal move from " + move.from().notation() + " to " + move.to().notation());
        }
        cursor.make(move);
        return cursor.snapshot();
    }

    /**
     * Tests whether the given side's king is currently attacked.
     *
     * @param position board snapshot
     * @param side side of the king to check
     * @return whether the king is in check
     * @throws IllegalArgumentException if the requested king is missing
     */
    public static boolean isInCheck(Position position, Side side) {
        Piece king = new Piece(side, KING);
        for (var entry : position.pieces().entrySet()) {
            if (entry.getValue().equals(king)) {
                return MoveGenerator.isAttacked(position, entry.getKey(), side.opposite());
            }
        }
        throw new IllegalArgumentException("Missing " + side + " king");
    }

    /**
     * Identifies a standard castling move by the king and its home squares.
     * Rights, occupancy and attacks are checked separately by {@link #isLegal}.
     *
     * @param position snapshot containing the moving piece
     * @param move candidate move
     * @return whether the move has castling geometry
     */
    public static boolean isCastlingMove(Position position, Move move) {
        Piece moving = position.pieces().get(move.from());
        return moving != null && PositionCursor.castleFor(move, moving) != null;
    }

    /**
     * Finds the en passant target only when the active side can legally capture onto it.
     *
     * @param position snapshot whose repetition or opening identity is calculated
     * @return the effective en passant target
     */
    public static Optional<Square> legalEnPassantTarget(Position position) {
        return position.enPassantTarget().filter(target -> !position.pieces().containsKey(target)
                && legalMoves(position).stream().anyMatch(move -> move.to().equals(target)
                        && move.from().file() != target.file()
                        && position.pieces().get(move.from()).type() == PieceType.PAWN));
    }

    /**
     * Reuses an existing cursor when generating legal moves during tree traversal.
     *
     * @param position snapshot matching the cursor state
     * @param cursor cursor to keep at this position after probing candidates
     * @return the legal moves
     */
    static List<Move> legalMoves(Position position, PositionCursor cursor) {
        var legal = new ArrayList<Move>();
        for (Move move : MoveGenerator.pseudoLegalMoves(position)) {
            if (keepsKingSafe(position, cursor, move)) {
                legal.add(move);
            }
        }
        return List.copyOf(legal);
    }

    /**
     * Checks the destination and, for castling, the origin and transit square of the king.
     *
     * @param position original snapshot
     * @param cursor cursor at the original position
     * @param move generated candidate
     * @return whether each applicable board leaves the king safe
     */
    private static boolean keepsKingSafe(Position position, PositionCursor cursor, Move move) {
        Side side = position.sideToMove();
        Castle castle = PositionCursor.castleFor(move, position.pieces().get(move.from()));
        if (castle != null && (isInCheck(position, side)
                || !safeAfter(cursor, new Move(move.from(), castle.rookTo()), side))) {
            return false;
        }
        return safeAfter(cursor, move, side);
    }

    /**
     * Probes an applied candidate and restores the cursor before returning.
     *
     * @param cursor reversible traversal state
     * @param move candidate to apply
     * @param side side whose king must be safe
     * @return whether the king remains safe
     */
    private static boolean safeAfter(PositionCursor cursor, Move move, Side side) {
        cursor.make(move);
        try {
            return !isInCheck(cursor.snapshot(), side);
        } finally {
            cursor.unmake();
        }
    }

    /** A position and the immutable move list computed by the rule engine for it. */
    public static final class LegalMoves {

        /** Snapshot used to generate the move list. */
        private final Position position;
        /** All legal moves in generation order. */
        private final List<Move> moves;

        /**
         * Binds a move list produced by the rule engine to its source position.
         *
         * @param position snapshot that was examined
         * @param moves immutable list of generated legal moves
         */
        LegalMoves(Position position, List<Move> moves) {
            this.position = position;
            this.moves = moves;
        }

        /**
         * Returns the position used at generation time.
         *
         * @return immutable position
         */
        public Position position() {
            return position;
        }

        /**
         * Returns the generated legal moves.
         *
         * @return immutable list in generation order
         */
        public List<Move> moves() {
            return moves;
        }
    }
}
