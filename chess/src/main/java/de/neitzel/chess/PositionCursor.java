package de.neitzel.chess;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import static de.neitzel.chess.PieceType.KING;
import static de.neitzel.chess.PieceType.PAWN;
import static de.neitzel.chess.PieceType.ROOK;

/** Owns the mutable board and undo stack of one traversal. */
final class PositionCursor {

    /** Owned copy of the occupied squares. */
    private final Map<Square, Piece> board;
    /** Moves made on this cursor, newest first. */
    private final Deque<Undo> history = new ArrayDeque<>();
    /** Side to move. */
    private Side side;
    /** Castling rights before the next move. */
    private Set<CastlingRight> rights;
    /** Raw en passant target before the next move. */
    private Optional<Square> enPassantTarget;
    /** Half-moves since the last pawn move or capture. */
    private int halfmoveClock;
    /** Incremental key of the current board and raw rule flags. */
    private long key;
    /** Current full-move number. */
    private int fullmoveNumber;

    /**
     * Opens a traversal at the given snapshot.
     *
     * @param position snapshot to copy
     */
    PositionCursor(Position position) {
        board = position.copyBoard();
        side = position.sideToMove();
        rights = position.castlingRights();
        enPassantTarget = position.enPassantTarget();
        halfmoveClock = position.halfmoveClock();
        fullmoveNumber = position.fullmoveNumber();
        key = Zobrist.key(position);
    }

    /**
     * Captures the current board and state as an immutable position.
     *
     * @return independent snapshot of the cursor
     */
    Position snapshot() {
        return new Position(board, side, rights, enPassantTarget, halfmoveClock, fullmoveNumber);
    }

    /**
     * Returns the incrementally maintained board-state key.
     *
     * @return the current Zobrist key
     */
    long key() {
        return key;
    }

    /**
     * Applies one generated candidate. The caller must supply a pseudolegal move for the current board.
     *
     * @param move candidate to apply
     * @throws ArithmeticException if either result counter exceeds the supported range
     */
    void make(Move move) {
        Piece moving = Objects.requireNonNull(board.get(move.from()), "move origin");
        boolean pawn = moving.type() == PAWN;
        Square captureSquare = pawn && move.from().file() != move.to().file() && !board.containsKey(move.to())
                ? new Square(move.to().file(), move.from().rank()) : move.to();
        Piece captured = board.get(captureSquare);
        Castle castle = castleFor(move, moving);
        int nextHalfmove = pawn || captured != null ? 0 : Math.incrementExact(halfmoveClock);
        int nextFullmove = side == Side.BLACK ? Math.incrementExact(fullmoveNumber) : fullmoveNumber;
        Set<CastlingRight> nextRights = updateRights(move, moving, captureSquare, captured);
        Optional<Square> nextTarget = pawn && Math.abs(move.from().rank() - move.to().rank()) == 2
                ? Optional.of(new Square(move.from().file(), (move.from().rank() + move.to().rank()) / 2))
                : Optional.empty();

        history.push(new Undo(move, moving, captureSquare, captured, castle, rights,
                enPassantTarget, halfmoveClock, fullmoveNumber, key));
        key ^= Zobrist.state(side, rights, enPassantTarget);
        Piece arriving = move.promotion().map(type -> new Piece(side, type)).orElse(moving);
        board.remove(move.from());
        key ^= Zobrist.piece(move.from(), moving);
        if (captured != null) {
            board.remove(captureSquare);
            key ^= Zobrist.piece(captureSquare, captured);
        }
        board.put(move.to(), arriving);
        key ^= Zobrist.piece(move.to(), arriving);
        if (castle != null) {
            Piece rook = board.remove(castle.rookFrom());
            board.put(castle.rookTo(), rook);
            key ^= Zobrist.piece(castle.rookFrom(), rook) ^ Zobrist.piece(castle.rookTo(), rook);
        }
        side = side.opposite();
        rights = nextRights;
        enPassantTarget = nextTarget;
        halfmoveClock = nextHalfmove;
        fullmoveNumber = nextFullmove;
        key ^= Zobrist.state(side, rights, enPassantTarget);
    }

    /**
     * Reverses the latest candidate applied to this cursor.
     *
     * @throws java.util.NoSuchElementException if no move is available to undo
     */
    void unmake() {
        Undo undo = history.pop();
        board.remove(undo.move().to());
        board.put(undo.move().from(), undo.moving());
        if (undo.captured() != null) {
            board.put(undo.captureSquare(), undo.captured());
        }
        if (undo.castle() != null) {
            Castle castle = undo.castle();
            board.put(castle.rookFrom(), board.remove(castle.rookTo()));
        }
        side = undo.moving().side();
        rights = undo.rights();
        enPassantTarget = undo.enPassantTarget();
        halfmoveClock = undo.halfmoveClock();
        fullmoveNumber = undo.fullmoveNumber();
        key = undo.key();
    }

    /**
     * Interprets a standard king move as castling when it matches the home squares.
     *
     * @param move candidate to apply
     * @param moving piece at the origin
     * @return castling coordinates, or null for a regular move
     */
    static Castle castleFor(Move move, Piece moving) {
        if (moving.type() == KING && Math.abs(move.from().file() - move.to().file()) == 2) {
            for (Castle castle : Castle.values()) {
                if (castle.side() == moving.side() && castle.kingMove().equals(move)) {
                    return castle;
                }
            }
        }
        return null;
    }

    /**
     * Determines which castling rights survive the move and any capture.
     *
     * @param move candidate to apply
     * @param moving piece at the origin
     * @param captureSquare square of the captured piece, if any
     * @param captured captured piece or null
     * @return surviving rights
     */
    private Set<CastlingRight> updateRights(Move move, Piece moving, Square captureSquare, Piece captured) {
        var retained = EnumSet.noneOf(CastlingRight.class);
        retained.addAll(rights);
        for (Castle castle : Castle.values()) {
            boolean movedEligiblePiece = moving.side() == castle.side()
                    && (moving.type() == KING || moving.type() == ROOK && move.from().equals(castle.rookFrom()));
            boolean capturedEligibleRook = captured != null && captured.side() == castle.side()
                    && captured.type() == ROOK && captureSquare.equals(castle.rookFrom());
            if (movedEligiblePiece || capturedEligibleRook) {
                retained.remove(castle.right());
            }
        }
        return retained;
    }

    /**
     * Captures the state lost when one move overwrites squares or flags.
     *
     * @param move applied move
     * @param moving original piece before possible promotion
     * @param captureSquare square removed by a capture, including en passant
     * @param captured original occupant if captured, otherwise null
     * @param castle castling coordinates or null
     * @param rights previous castling rights
     * @param enPassantTarget previous raw target
     * @param halfmoveClock previous half-move clock
     * @param fullmoveNumber previous full-move number
     * @param key previous Zobrist key
     */
    private record Undo(Move move, Piece moving, Square captureSquare, Piece captured, Castle castle,
                        Set<CastlingRight> rights, Optional<Square> enPassantTarget, int halfmoveClock,
                        int fullmoveNumber, long key) {
    }
}
