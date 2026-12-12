package de.neitzel.chess.endgame;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.search.Negamax;
import de.neitzel.chess.Piece;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.Square;
import de.neitzel.chess.evaluation.PositionEvaluator;

import static de.neitzel.chess.PieceType.KING;
import static de.neitzel.chess.PieceType.PAWN;

/** Describes geometric pawn-endgame motifs and shows a searched continuation. */
public final class PawnEndgame {

    /** Utility class. */
    private PawnEndgame() {
    }

    /**
     * Finds teaching motifs in a king-and-pawn position.
     * The principal variation is a finite search result, independent of the pattern claims.
     *
     * @param history known path ending at the analyzed position
     * @param depth half-moves of conventional reference search for the illustrated continuation
     * @return detected motifs and one legal continuation
     */
    public static Report analyze(List<Position> history, int depth) {
        Position position = history.getLast();
        var pawns = position.pieces().entrySet().stream().filter(entry -> entry.getValue().type() == PAWN).toList();
        if (pawns.isEmpty() || position.pieces().values().stream().anyMatch(piece -> piece.type() != PAWN && piece.type() != KING)) {
            return new Report(List.of(), List.of());
        }
        Square whiteKing = king(position, Side.WHITE);
        Square blackKing = king(position, Side.BLACK);
        var motifs = new ArrayList<Motif>();
        motifs.add(new Motif(Kind.KING_ACTIVITY, Side.WHITE, List.of(whiteKing, new Square(3, 3)),
                "White king's distance to d4 is " + distance(whiteKing, new Square(3, 3))));
        motifs.add(new Motif(Kind.KING_ACTIVITY, Side.BLACK, List.of(blackKing, new Square(3, 4)),
                "Black king's distance to d5 is " + distance(blackKing, new Square(3, 4))));
        if ((whiteKing.file() == blackKing.file() || whiteKing.rank() == blackKing.rank())
                && distance(whiteKing, blackKing) == 2) {
            var gap = new Square((whiteKing.file() + blackKing.file()) / 2, (whiteKing.rank() + blackKing.rank()) / 2);
            Side holder = position.sideToMove().opposite();
            motifs.add(new Motif(Kind.OPPOSITION, holder, List.of(whiteKing, gap, blackKing),
                    "The side waiting to move holds direct opposition"));
            if (ChessRules.legalMoves(position).stream().allMatch(move -> position.pieces().get(move.from()).type() == KING)) {
                motifs.add(new Motif(Kind.ZUGZWANG_PRESSURE, position.sideToMove(), List.of(gap),
                        "The active king must move and has no spare pawn move. A game-theoretic result needs further proof."));
            }
        }
        for (var entry : pawns) {
            Square pawn = entry.getKey();
            Side side = entry.getValue().side();
            Square friendly = side == Side.WHITE ? whiteKing : blackKing;
            Square opponent = side == Side.WHITE ? blackKing : whiteKing;
            if (isPassed(position, pawn, side)) {
                motifs.add(new Motif(Kind.PASSED_PAWN, side, List.of(pawn),
                        "There is no opposing pawn ahead on this file or either neighboring file"));
                if (pawns.size() == 1) {
                    addKeySquares(pawn, side, motifs);
                    addRace(position, pawn, side, friendly, opponent, motifs);
                }
            }
        }
        var search = new Negamax(child -> PositionEvaluator.evaluate(child).activeScore());
        return new Report(motifs, search.search(history, depth).principalVariation());
    }

    /**
     * Checks the opposing pawns on the three forward files.
     *
     * @param position snapshot
     * @param pawn pawn location
     * @param side pawn side
     * @return whether the pawn is passed
     */
    private static boolean isPassed(Position position, Square pawn, Side side) {
        return position.pieces().entrySet().stream().noneMatch(entry -> entry.getValue().equals(new Piece(side.opposite(), PAWN))
                && Math.abs(entry.getKey().file() - pawn.file()) <= 1
                && forward(side) * (entry.getKey().rank() - pawn.rank()) > 0);
    }

    /**
     * Lists the customary three key squares for an isolated non-rook pawn.
     *
     * @param pawn pawn location
     * @param side pawn side
     * @param motifs output motifs
     */
    private static void addKeySquares(Square pawn, Side side, List<Motif> motifs) {
        int relativeRank = side == Side.WHITE ? pawn.rank() : 7 - pawn.rank();
        if (pawn.file() == 0 || pawn.file() == 7 || relativeRank < 1 || relativeRank > 5) {
            return;
        }
        int keyRank = pawn.rank() + forward(side) * (relativeRank >= 4 ? 1 : 2);
        motifs.add(new Motif(Kind.KEY_SQUARES, side,
                List.of(new Square(pawn.file() - 1, keyRank), new Square(pawn.file(), keyRank),
                        new Square(pawn.file() + 1, keyRank)),
                "These are the customary key squares for the non-rook pawn. Verify the legal approach."));
    }

    /**
     * Compares a straight pawn race with the defender's geometric distance.
     * Protected or occupied advance squares make the simple rule inconclusive.
     *
     * @param position snapshot
     * @param pawn pawn location
     * @param side side of the pawn
     * @param friendly attacking king
     * @param opponent defending king
     * @param motifs output motifs
     */
    private static void addRace(Position position, Square pawn, Side side, Square friendly, Square opponent,
                                List<Motif> motifs) {
        var path = new ArrayList<Square>();
        int step = forward(side);
        int promotionRank = side == Side.WHITE ? 7 : 0;
        for (int rank = pawn.rank() + step; rank >= 0 && rank <= 7; rank += step) {
            Square square = new Square(pawn.file(), rank);
            path.add(square);
            if (position.pieces().containsKey(square) || distance(friendly, square) <= 1) {
                motifs.add(new Motif(Kind.SQUARE_RULE_INCONCLUSIVE, side, path,
                        "A king blocks or protects the advance, so the geometric race is inconclusive"));
                return;
            }
        }
        int relativeRank = side == Side.WHITE ? pawn.rank() : 7 - pawn.rank();
        if (path.size() >= 2 && relativeRank == 1) {
            path.removeFirst();
        }
        if (path.isEmpty()) {
            return;
        }
        int defenderLead = position.sideToMove() == side ? 0 : 1;
        boolean reachable = false;
        for (int index = 0; index < path.size(); index++) {
            if (distance(opponent, path.get(index)) <= defenderLead + index + 1) {
                reachable = true;
                break;
            }
        }
        motifs.add(new Motif(reachable ? Kind.INSIDE_PAWN_SQUARE : Kind.OUTSIDE_PAWN_SQUARE,
                side, path, "The clear path to " + new Square(pawn.file(), promotionRank).notation()
                + " takes " + path.size() + " pawn moves under the geometric model."));
    }

    /**
     * Gets one king square in a standard position.
     *
     * @param position snapshot
     * @param side king side
     * @return king location
     */
    private static Square king(Position position, Side side) {
        return position.pieces().entrySet().stream().filter(entry -> entry.getValue().equals(new Piece(side, KING)))
                .map(java.util.Map.Entry::getKey).findFirst().orElseThrow();
    }

    /**
     * Measures orthogonal and diagonal king travel in the absence of obstructions.
     *
     * @param first origin
     * @param second destination
     * @return Chebyshev distance
     */
    private static int distance(Square first, Square second) {
        return Math.max(Math.abs(first.file() - second.file()), Math.abs(first.rank() - second.rank()));
    }

    /**
     * Gets the direction of advancing ranks.
     *
     * @param side pawn side
     * @return one for White or minus one for Black
     */
    private static int forward(Side side) {
        return side == Side.WHITE ? 1 : -1;
    }

    /** Separately addressable teaching patterns. */
    public enum Kind {
        /** Distance to a central square. */
        KING_ACTIVITY,
        /** Direct opposition between the kings. */
        OPPOSITION,
        /** Active king has no spare pawn move in the opposed position. */
        ZUGZWANG_PRESSURE,
        /** No opposing pawn can meet the runner along its forward files. */
        PASSED_PAWN,
        /** Conventional key squares of one non-rook pawn. */
        KEY_SQUARES,
        /** The defending king has enough time in the geometric model to meet the pawn. */
        INSIDE_PAWN_SQUARE,
        /** The defending king cannot reach any advance square in time in the geometric model. */
        OUTSIDE_PAWN_SQUARE,
        /** A king occupies or protects part of the pawn's path. */
        SQUARE_RULE_INCONCLUSIVE
    }

    /**
     * One explained pattern with its associated squares.
     *
     * @param kind detected pattern
     * @param side relevant side
     * @param squares related squares in explanation order
     * @param explanation brief condition for the pattern
     */
    public record Motif(Kind kind, Side side, List<Square> squares, String explanation) {

        /** Copies the related squares into an immutable list.
         * @param kind detected pattern
         * @param side relevant side
         * @param squares related squares in explanation order
         * @param explanation brief condition for the pattern
         */
        public Motif {
            squares = List.copyOf(squares);
        }
    }

    /**
     * Analytical motifs with one separately searched variation.
     *
     * @param motifs position patterns
     * @param variation finite-depth principal variation
     */
    public record Report(List<Motif> motifs, List<Move> variation) {

        /** Copies both result lists.
         * @param motifs position patterns
         * @param variation finite-depth principal variation
         */
        public Report {
            motifs = List.copyOf(motifs);
            variation = List.copyOf(variation);
        }

        /**
         * Finds a pattern of a given kind for a particular side.
         *
         * @param kind pattern to look up
         * @param side side to query
         * @return the first matching pattern
         */
        public Optional<Motif> find(Kind kind, Side side) {
            return motifs.stream().filter(motif -> motif.kind() == kind && motif.side() == side).findFirst();
        }
    }
}
