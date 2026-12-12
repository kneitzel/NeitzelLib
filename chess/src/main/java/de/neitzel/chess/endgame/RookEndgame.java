package de.neitzel.chess.endgame;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.Move;
import de.neitzel.chess.Piece;
import de.neitzel.chess.PieceType;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.Square;
import de.neitzel.chess.notation.UciMove;

import static de.neitzel.chess.PieceType.KING;
import static de.neitzel.chess.PieceType.PAWN;
import static de.neitzel.chess.PieceType.ROOK;

/** Detects constrained Lucena and Philidor teaching patterns in rook and pawn endgames. */
public final class RookEndgame {

    /** Verified Lucena teaching example, normalized for the pawn side. */
    private static final Example LUCENA = new Example(
            "6K1/4k1P1/8/8/8/7r/8/5R2 w - - 0 1",
            "f1e1 e7d7 e1e4 h3h1 g8f7 h1f1 f7g6 f1g1 g6f6 g1f1 f6g5 f1g1 e4g4",
            Outcome.PAWN_SIDE_WIN);

    /** Verified Philidor teaching example, normalized for the pawn side. */
    private static final Example PHILIDOR = new Example(
            "1r2k3/R7/8/4PK2/8/8/8/8 b - - 0 1",
            "b8b6 e5e6 b6b1 f5f6 b1f1 f6g5 f1g1",
            Outcome.DRAW);

    /** Utility class. */
    private RookEndgame() {
    }

    /**
     * Describes a supported rook-endgame pattern and supplies the verified example where applicable.
     *
     * @param position snapshot containing one pawn, two rooks and two kings
     * @return detected pattern, absent outside the supported families
     */
    public static Optional<Plan> analyze(Position position) {
        if (position.pieces().size() != 5 || !position.castlingRights().isEmpty()) {
            return Optional.empty();
        }
        var pawns = position.pieces().entrySet().stream().filter(entry -> entry.getValue().type() == PAWN).toList();
        if (pawns.size() != 1) {
            return Optional.empty();
        }
        var pawnEntry = pawns.getFirst();
        Side strong = pawnEntry.getValue().side();
        var board = new Normalization(strong, pawnEntry.getKey().file() < 4);
        Position normalized = board.normalize(position);
        Square pawn = board.translate(pawnEntry.getKey());
        if (pawn.file() == 7) {
            return Optional.empty();
        }
        Optional<Square> strongKing = locate(normalized, Side.WHITE, KING);
        Optional<Square> weakKing = locate(normalized, Side.BLACK, KING);
        Optional<Square> strongRook = locate(normalized, Side.WHITE, ROOK);
        Optional<Square> weakRook = locate(normalized, Side.BLACK, ROOK);
        if (strongKing.isEmpty() || weakKing.isEmpty() || strongRook.isEmpty() || weakRook.isEmpty()) {
            return Optional.empty();
        }
        Square promotion = new Square(pawn.file(), 7);
        if (pawn.rank() == 6 && strongKing.orElseThrow().equals(promotion)
                && pawn.file() - weakKing.orElseThrow().file() >= 2
                && strongRook.orElseThrow().file() > weakKing.orElseThrow().file()
                && strongRook.orElseThrow().file() < pawn.file() && weakRook.orElseThrow().file() > pawn.file()) {
            Square bridge = new Square(pawn.file(), 3);
            return Optional.of(new Plan(Kind.LUCENA, strong, List.of(board.translate(promotion), board.translate(bridge),
                    board.translate(strongRook.orElseThrow())),
                    reference(position, normalized, board, LUCENA),
                    "Cut off the other king, then prepare a rook block on the fourth rank"));
        }
        Square barrier = new Square(weakRook.orElseThrow().file(), 5);
        boolean availableBarrier = weakRook.orElseThrow().equals(barrier)
                || normalized.sideToMove() == Side.BLACK
                && ChessRules.isLegal(normalized, new Move(weakRook.orElseThrow(), barrier));
        if (pawn.rank() >= 3 && pawn.rank() <= 4 && weakKing.orElseThrow().equals(promotion)
                && strongKing.orElseThrow().rank() <= 4 && availableBarrier) {
            Square rearCheck = new Square(weakRook.orElseThrow().file(), 0);
            return Optional.of(new Plan(Kind.PHILIDOR, strong,
                    List.of(board.translate(promotion), board.translate(barrier), board.translate(rearCheck)),
                    reference(position, normalized, board, PHILIDOR),
                    "Hold the defender's third rank and move behind the pawn after it advances"));
        }
        return Optional.empty();
    }

    /**
     * Recognizes one of the tested boards and replays its verified continuation.
     *
     * @param original actual board before translating coordinates
     * @param normalized board in reference orientation
     * @param board coordinate transform
     * @param example verified example data
     * @return evidence for this exact starting arrangement
     */
    private static Optional<Evidence> reference(Position original, Position normalized, Normalization board, Example example) {
        if (original.halfmoveClock() != 0 || !Fen.format(normalized).equals(example.fen())) {
            return Optional.empty();
        }
        var line = new ArrayList<Move>();
        Position cursor = original;
        for (String token : example.coordinates().split(" ")) {
            Move move = UciMove.parse(token);
            Move translated = new Move(board.translate(move.from()), board.translate(move.to()), move.promotion());
            cursor = ChessRules.play(cursor, translated);
            line.add(translated);
        }
        return Optional.of(new Evidence(example.outcome(), line));
    }

    /**
     * Locates a piece by role.
     *
     * @param position normalized snapshot
     * @param side piece side
     * @param type piece category
     * @return square if present
     */
    private static Optional<Square> locate(Position position, Side side, PieceType type) {
        return position.pieces().entrySet().stream().filter(entry -> entry.getValue().equals(new Piece(side, type)))
                .map(java.util.Map.Entry::getKey).findFirst();
    }

    /** Teaching patterns recognized by the geometric tests. */
    public enum Kind {
        /** Attacking rook prepares a bridge against lateral checks. */
        LUCENA,
        /** Defending rook blocks advancement of the king on the third rank. */
        PHILIDOR
    }

    /** Verified outcome of a specific example. */
    public enum Outcome {
        /** The side with the pawn can win. */
        PAWN_SIDE_WIN,
        /** Accurate defense draws the example. */
        DRAW
    }

    /**
     * Verified line of a specific rook ending.
     *
     * @param outcome reference outcome
     * @param line legal illustrative continuation preserving the outcome
     */
    public record Evidence(Outcome outcome, List<Move> line) {

        /** Captures the line in an immutable list.
         * @param outcome reference outcome
         * @param line legal illustrative continuation preserving the outcome
         */
        public Evidence {
            line = List.copyOf(line);
        }
    }

    /**
     * Geometric plan with optional exact-position evidence.
     *
     * @param kind detected pattern
     * @param pawnSide side trying to promote
     * @param keySquares promotion, bridge or defense targets in actual board coordinates
     * @param evidence present on a verified example, absent for just a geometric match
     * @param idea teaching text for the position
     */
    public record Plan(Kind kind, Side pawnSide, List<Square> keySquares, Optional<Evidence> evidence, String idea) {

        /** Captures the marked fields in an immutable list.
         * @param kind detected pattern
         * @param pawnSide side trying to promote
         * @param keySquares promotion, bridge or defense targets in actual board coordinates
         * @param evidence present on a verified example, absent for just a geometric match
         * @param idea teaching text for the position
         */
        public Plan {
            keySquares = List.copyOf(keySquares);
        }
    }

    /**
     * One arrangement and its independently verified line.
     *
     * @param fen canonical start position
     * @param coordinates legal UCI continuation
     * @param outcome verified result
     */
    private record Example(String fen, String coordinates, Outcome outcome) {
    }

    /**
     * An involutive transform putting the strong side at the bottom and its pawn on the right half.
     *
     * @param strong actual attacker side
     * @param mirrorFiles whether the files must be reflected
     */
    private record Normalization(Side strong, boolean mirrorFiles) {

        /**
         * Converts between reference and actual coordinates.
         *
         * @param square square in either coordinate system
         * @return transformed coordinate
         */
        private Square translate(Square square) {
            return new Square(mirrorFiles ? 7 - square.file() : square.file(),
                    strong == Side.BLACK ? 7 - square.rank() : square.rank());
        }

        /**
         * Produces a clock-independent snapshot with the pawn side represented as White.
         *
         * @param position original snapshot
         * @return normalized snapshot
         */
        private Position normalize(Position position) {
            var pieces = new HashMap<Square, Piece>();
            position.pieces().forEach((square, piece) -> pieces.put(translate(square),
                    new Piece(piece.side() == strong ? Side.WHITE : Side.BLACK, piece.type())));
            return new Position(pieces, position.sideToMove() == strong ? Side.WHITE : Side.BLACK,
                    Set.of(), Optional.empty(), 0, 1);
        }
    }
}
