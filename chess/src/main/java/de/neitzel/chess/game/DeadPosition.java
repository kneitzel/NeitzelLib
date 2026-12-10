package de.neitzel.chess.game;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.MoveGenerator;
import de.neitzel.chess.Piece;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.Square;

import static de.neitzel.chess.PieceType.BISHOP;
import static de.neitzel.chess.PieceType.KING;
import static de.neitzel.chess.PieceType.KNIGHT;
import static de.neitzel.chess.PieceType.PAWN;

/** Proves that no legal continuation can reach mate for supported position families. */
final class DeadPosition {

    /** Utility class. */
    private DeadPosition() {
    }

    /**
     * Checks proven material cases and sealed pawn positions.
     * Other cases may need deeper analysis.
     *
     * @param position snapshot to inspect
     * @return whether the position is proven dead
     */
    static boolean isProven(Position position) {
        var pieces = position.pieces().entrySet().stream()
                .filter(entry -> entry.getValue().type() != KING).toList();
        if (pieces.isEmpty()) {
            return true;
        }
        if (pieces.size() == 1 && pieces.getFirst().getValue().type() == KNIGHT) {
            return true;
        }
        int firstColor = (pieces.getFirst().getKey().file() + pieces.getFirst().getKey().rank()) % 2;
        if (pieces.stream().allMatch(entry -> entry.getValue().type() == BISHOP
                && (entry.getKey().file() + entry.getKey().rank()) % 2 == firstColor)) {
            return true;
        }
        return pieces.stream().allMatch(entry -> entry.getValue().type() == PAWN)
                && hasFixedPawns(position)
                && !ChessRules.isInCheck(position, Side.WHITE)
                && !ChessRules.isInCheck(position, Side.BLACK)
                && !kingCanReachPawn(position, Side.WHITE)
                && !kingCanReachPawn(position, Side.BLACK);
    }

    /**
     * Checks that each pawn is blocked by a pawn and that no pawn capture is available.
     *
     * @param position king-and-pawn position
     * @return whether the pawns can only be removed by king capture
     */
    private static boolean hasFixedPawns(Position position) {
        if (position.enPassantTarget().isPresent()) {
            return false;
        }
        for (var entry : position.pieces().entrySet()) {
            if (entry.getValue().type() != PAWN) {
                continue;
            }
            Square from = entry.getKey();
            Side side = entry.getValue().side();
            int nextRank = from.rank() + (side == Side.WHITE ? 1 : -1);
            if (nextRank < 0 || nextRank >= 8) {
                return false;
            }
            Piece blocker = position.pieces().get(new Square(from.file(), nextRank));
            if (blocker == null || blocker.type() != PAWN) {
                return false;
            }
            for (Square target : MoveGenerator.attackedSquares(position, from)) {
                Piece victim = position.pieces().get(target);
                if (victim != null && victim.type() == PAWN && victim.side() != side) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Checks reachability of an opposing pawn while ignoring the other king.
     * Ignoring its attacks admits additional destinations, which makes the proof conservative.
     *
     * @param position snapshot with fixed pawns
     * @param side side of the king to traverse
     * @return whether this relaxed traversal reaches an enemy pawn
     */
    private static boolean kingCanReachPawn(Position position, Side side) {
        Set<Square> unsafe = new HashSet<>();
        Square origin = null;
        for (var entry : position.pieces().entrySet()) {
            Piece piece = entry.getValue();
            if (piece.type() == PAWN && piece.side() != side) {
                unsafe.addAll(MoveGenerator.attackedSquares(position, entry.getKey()));
            } else if (piece.equals(new Piece(side, KING))) {
                origin = entry.getKey();
            }
        }
        var pending = new ArrayDeque<Square>();
        Set<Square> seen = new HashSet<>();
        pending.add(origin);
        seen.add(origin);
        while (!pending.isEmpty()) {
            Square current = pending.remove();
            for (int file = Math.max(0, current.file() - 1); file <= Math.min(7, current.file() + 1); file++) {
                for (int rank = Math.max(0, current.rank() - 1); rank <= Math.min(7, current.rank() + 1); rank++) {
                    Square target = new Square(file, rank);
                    if (unsafe.contains(target) || !seen.add(target)) {
                        continue;
                    }
                    Piece piece = position.pieces().get(target);
                    if (piece != null && piece.type() == PAWN) {
                        if (piece.side() != side) {
                            return true;
                        }
                    } else {
                        pending.add(target);
                    }
                }
            }
        }
        return false;
    }
}
