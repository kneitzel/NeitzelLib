package de.neitzel.chess.game;

import java.util.List;
import java.util.Optional;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.PieceType;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.Square;

/** Determines results and draw rights from the positions along one game path. */
public final class GameRules {

    /** Utility class. */
    private GameRules() {
    }

    /**
     * Finds an automatic game ending at the last known position.
     *
     * @param path nonempty list including the starting position and each played half-move
     * @return the forced result, if present
     */
    public static Optional<GameResult> automaticResult(List<Position> path) {
        return automaticResult(path, ChessRules.legalMoveSet(path.getLast()));
    }

    /**
     * Reuses an already generated list of legal moves at the last position.
     *
     * @param path nonempty position history ending at the searched node
     * @param legal all legal moves generated at that node
     * @return the forced result, if present
     * @throws IllegalArgumentException if the generated moves belong to another position
     */
    public static Optional<GameResult> automaticResult(List<Position> path, ChessRules.LegalMoves legal) {
        Position position = path.getLast();
        if (!position.equals(legal.position())) {
            throw new IllegalArgumentException("Expected legal moves for the last position in the history");
        }
        Side active = position.sideToMove();
        if (legal.moves().isEmpty()) {
            return Optional.of(ChessRules.isInCheck(position, active)
                    ? new GameResult(Optional.of(active.opposite()), GameResult.Reason.CHECKMATE)
                    : draw(GameResult.Reason.STALEMATE));
        }
        if (DeadPosition.isProven(position)) {
            return Optional.of(draw(GameResult.Reason.DEAD_POSITION));
        }
        if (position.halfmoveClock() >= 150) {
            return Optional.of(draw(GameResult.Reason.SEVENTY_FIVE_MOVE_RULE));
        }
        if (occurrences(path, position) >= 5) {
            return Optional.of(draw(GameResult.Reason.FIVEFOLD_REPETITION));
        }
        return Optional.empty();
    }

    /**
     * Counts occurrences of a position, ignoring counters and unusable en passant targets.
     *
     * @param path known positions along one game path
     * @param position candidate identity
     * @return occurrence count, including the last position if it matches
     */
    public static long occurrences(List<Position> path, Position position) {
        Optional<Square> target = ChessRules.legalEnPassantTarget(position);
        return path.stream().filter(previous -> previous.sideToMove() == position.sideToMove()
                && previous.castlingRights().equals(position.castlingRights())
                && previous.pieces().equals(position.pieces())
                && ChessRules.legalEnPassantTarget(previous).equals(target)).count();
    }

    /**
     * Tests a draw claim in the current position or after an announced legal move.
     * The announced move is never added to the path.
     *
     * @param path known positions including the current position
     * @param claim requested draw rule
     * @param announcedMove announced move, or empty to claim on the current position
     * @return whether the claim is available
     */
    public static boolean canClaim(List<Position> path, DrawClaim claim, Optional<Move> announcedMove) {
        Position position = path.getLast();
        if (announcedMove.isPresent() && !ChessRules.isLegal(position, announcedMove.get())) {
            return false;
        }
        Position candidate = announcedMove.map(move -> ChessRules.play(position, move)).orElse(position);
        return switch (claim) {
            case FIFTY_MOVE_RULE -> candidate.halfmoveClock() >= 100;
            case THREEFOLD_REPETITION -> occurrences(path, candidate) + (announcedMove.isPresent() ? 1 : 0) >= 3;
        };
    }

    /**
     * Applies the no-possible-mate exception for proven dead positions and a bare opposing king.
     *
     * @param position last position reached before the flag fell
     * @param flagged side whose time ran out
     * @return the time-forfeit result under the supported proof rules
     */
    public static GameResult timeForfeit(Position position, Side flagged) {
        Side opponent = flagged.opposite();
        if (cannotMate(position, opponent)) {
            return draw(GameResult.Reason.TIME_FORFEIT_DRAW);
        }
        return new GameResult(Optional.of(opponent), GameResult.Reason.TIME_FORFEIT);
    }

    /**
     * Checks the supported proofs that a given side cannot mate.
     *
     * @param position current snapshot
     * @param side side that would have to deliver mate
     * @return whether a mate is proven impossible
     */
    static boolean cannotMate(Position position, Side side) {
        boolean bareKing = position.pieces().values().stream()
                .noneMatch(piece -> piece.side() == side && piece.type() != PieceType.KING);
        return bareKing || DeadPosition.isProven(position);
    }

    /**
     * Creates a draw with its termination rule.
     *
     * @param reason rule or action that produced the draw
     * @return a result without a winner
     */
    static GameResult draw(GameResult.Reason reason) {
        return new GameResult(Optional.empty(), reason);
    }
}
