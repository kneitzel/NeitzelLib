package de.neitzel.chess;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.IntStream;

import static de.neitzel.chess.PieceType.BISHOP;
import static de.neitzel.chess.PieceType.KING;
import static de.neitzel.chess.PieceType.KNIGHT;
import static de.neitzel.chess.PieceType.PAWN;
import static de.neitzel.chess.PieceType.QUEEN;
import static de.neitzel.chess.PieceType.ROOK;

/** Generates geometric attacks and moves before checking king safety. */
public final class MoveGenerator {

    /** Squares in deterministic rank and file order. */
    private static final List<Square> SQUARES =
            IntStream.range(0, 64).mapToObj(index -> new Square(index % 8, index / 8)).toList();
    /** Horizontal and vertical directions. */
    private static final List<Offset> STRAIGHT =
            List.of(new Offset(1, 0), new Offset(-1, 0), new Offset(0, 1), new Offset(0, -1));
    /** Diagonal directions. */
    private static final List<Offset> DIAGONAL =
            List.of(new Offset(1, 1), new Offset(1, -1), new Offset(-1, 1), new Offset(-1, -1));
    /** The eight relative knight destinations. */
    private static final List<Offset> KNIGHT_STEPS = List.of(
            new Offset(1, 2), new Offset(2, 1), new Offset(-1, 2), new Offset(-2, 1),
            new Offset(1, -2), new Offset(2, -1), new Offset(-1, -2), new Offset(-2, -1));
    /** The target squares of an unobstructed knight on each origin square. */
    private static final List<List<Square>> KNIGHT_TARGETS = cacheTargets(from -> jumpTargets(from, KNIGHT_STEPS));
    /** The target squares of an unobstructed king on each origin square. */
    private static final List<List<Square>> KING_TARGETS = cacheTargets(from -> {
        List<Square> targets = new ArrayList<>(jumpTargets(from, STRAIGHT));
        targets.addAll(jumpTargets(from, DIAGONAL));
        return List.copyOf(targets);
    });
    /** The attack targets of a white pawn on each origin square. */
    private static final List<List<Square>> WHITE_PAWN_TARGETS =
            cacheTargets(from -> jumpTargets(from, List.of(new Offset(-1, 1), new Offset(1, 1))));
    /** The attack targets of a black pawn on each origin square. */
    private static final List<List<Square>> BLACK_PAWN_TARGETS =
            cacheTargets(from -> jumpTargets(from, List.of(new Offset(-1, -1), new Offset(1, -1))));
    /** The piece choices emitted for each promotion. */
    private static final List<PieceType> PROMOTIONS = List.of(QUEEN, ROOK, BISHOP, KNIGHT);

    /** Utility class. */
    private MoveGenerator() {
    }

    /**
     * Lists the squares attacked geometrically by the piece on the origin.
     *
     * @param position snapshot containing the piece and any blockers
     * @param origin square occupied by the attacker
     * @return the attacked squares, including the first blocker on each ray
     */
    public static List<Square> attackedSquares(Position position, Square origin) {
        return List.copyOf(attacks(position.pieces(), origin, position.pieceAt(origin).orElse(null)));
    }

    /**
     * Determines whether the given side geometrically attacks a square, including pinned pieces.
     *
     * @param position board snapshot
     * @param square square whose exposure is queried
     * @param attacker side to consider
     * @return whether the side attacks the square
     */
    public static boolean isAttacked(Position position, Square square, Side attacker) {
        Objects.requireNonNull(square, "square");
        Objects.requireNonNull(attacker, "attacker");
        return position.pieces().entrySet().stream()
                .filter(entry -> entry.getValue().side() == attacker)
                .anyMatch(entry -> attacks(position.pieces(), entry.getKey(), entry.getValue()).contains(square));
    }

    /**
     * Generates moves satisfying geometry and occupancy rules.
     * Castling rights and empty transit squares are required here. King safety is checked separately.
     *
     * @param position snapshot whose active side may move
     * @return an immutable list in deterministic traversal order
     */
    public static List<Move> pseudoLegalMoves(Position position) {
        List<Move> moves = new ArrayList<>();
        for (Square from : SQUARES) {
            Piece piece = position.pieces().get(from);
            if (piece == null || piece.side() != position.sideToMove()) {
                continue;
            }
            if (piece.type() == PAWN) {
                addPawnMoves(position, from, moves);
            } else {
                for (Square to : attacks(position.pieces(), from, piece)) {
                    Piece target = position.pieces().get(to);
                    if (target == null || target.side() != piece.side() && target.type() != KING) {
                        moves.add(new Move(from, to));
                    }
                }
            }
        }
        for (Castle castle : Castle.values()) {
            if (castle.side() == position.sideToMove() && castle.isAvailable(position)) {
                moves.add(castle.kingMove());
            }
        }
        return List.copyOf(moves);
    }

    /**
     * Computes geometric attacks for a piece, using lookup tables for fixed patterns.
     *
     * @param board occupied squares
     * @param from origin square
     * @param piece occupant of the origin or null when empty
     * @return targets including blockers
     */
    private static List<Square> attacks(Map<Square, Piece> board, Square from, Piece piece) {
        if (piece == null) {
            return List.of();
        }
        return switch (piece.type()) {
            case KING -> KING_TARGETS.get(index(from));
            case KNIGHT -> KNIGHT_TARGETS.get(index(from));
            case PAWN -> pawnTargets(from, piece.side());
            case ROOK -> rayTargets(board, from, STRAIGHT);
            case BISHOP -> rayTargets(board, from, DIAGONAL);
            case QUEEN -> {
                List<Square> targets = rayTargets(board, from, STRAIGHT);
                targets.addAll(rayTargets(board, from, DIAGONAL));
                yield targets;
            }
        };
    }

    /**
     * Lists diagonal pawn attacks regardless of occupancy.
     *
     * @param from origin square
     * @param side side of the pawn
     * @return bounded diagonal targets
     */
    private static List<Square> pawnTargets(Square from, Side side) {
        return (side == Side.WHITE ? WHITE_PAWN_TARGETS : BLACK_PAWN_TARGETS).get(index(from));
    }

    /**
     * Walks each ray through empty squares up to and including the first blocker.
     *
     * @param board occupied squares
     * @param from origin square
     * @param directions directions to scan
     * @return a mutable list of attacks
     */
    private static List<Square> rayTargets(Map<Square, Piece> board, Square from, List<Offset> directions) {
        List<Square> targets = new ArrayList<>();
        for (Offset direction : directions) {
            Square to = direction.step(from);
            while (to != null) {
                targets.add(to);
                if (board.containsKey(to)) {
                    break;
                }
                to = direction.step(to);
            }
        }
        return targets;
    }

    /**
     * Adds pawn advances, captures and en passant candidates.
     *
     * @param position board and raw en passant target
     * @param from origin square
     * @param moves output list
     */
    private static void addPawnMoves(Position position, Square from, List<Move> moves) {
        Side side = position.sideToMove();
        int forward = side == Side.WHITE ? 1 : -1;
        Offset step = new Offset(0, forward);
        Square one = step.step(from);
        if (one != null && !position.pieces().containsKey(one)) {
            addPawnMove(from, one, moves);
            if (from.rank() == (side == Side.WHITE ? 1 : 6)) {
                Square two = step.step(one);
                if (!position.pieces().containsKey(two)) {
                    moves.add(new Move(from, two));
                }
            }
        }

        for (Square to : pawnTargets(from, side)) {
            Piece target = position.pieces().get(to);
            if (target != null && target.side() != side && target.type() != KING) {
                addPawnMove(from, to, moves);
            } else if (target == null && from.rank() == (side == Side.WHITE ? 4 : 3)
                    && position.enPassantTarget().filter(to::equals).isPresent()
                    && new Piece(side.opposite(), PAWN).equals(position.pieces().get(new Square(to.file(), from.rank())))) {
                moves.add(new Move(from, to));
            }
        }
    }

    /**
     * Expands the four promotion choices on the last rank.
     *
     * @param from origin square
     * @param to destination square
     * @param moves output list
     */
    private static void addPawnMove(Square from, Square to, List<Move> moves) {
        if (to.rank() == 0 || to.rank() == 7) {
            for (PieceType type : PROMOTIONS) {
                moves.add(new Move(from, to, Optional.of(type)));
            }
        } else {
            moves.add(new Move(from, to));
        }
    }

    /**
     * Builds one immutable target list per origin.
     *
     * @param targets bounded calculation of the targets at one origin
     * @return target table in square order
     */
    private static List<List<Square>> cacheTargets(Function<Square, List<Square>> targets) {
        return SQUARES.stream().map(targets).toList();
    }

    /**
     * Computes bounded jump targets.
     *
     * @param from origin square
     * @param steps relative jumps
     * @return the destinations inside the board
     */
    private static List<Square> jumpTargets(Square from, List<Offset> steps) {
        return steps.stream().map(step -> step.step(from)).filter(Objects::nonNull).toList();
    }

    /**
     * Returns the index of a coordinate in the target tables.
     *
     * @param square lookup square
     * @return rank times eight plus file
     */
    private static int index(Square square) {
        return square.rank() * 8 + square.file();
    }

    /**
     * A displacement in board coordinates.
     *
     * @param fileDelta change in file
     * @param rankDelta change in rank
     */
    private record Offset(int fileDelta, int rankDelta) {

        /**
         * Applies the offset without wrapping across an edge.
         *
         * @param from starting square
         * @return destination, or null outside the board
         */
        private Square step(Square from) {
            int file = from.file() + fileDelta;
            int rank = from.rank() + rankDelta;
            return file >= 0 && file < 8 && rank >= 0 && rank < 8 ? SQUARES.get(rank * 8 + file) : null;
        }
    }
}
