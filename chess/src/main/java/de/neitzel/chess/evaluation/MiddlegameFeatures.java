package de.neitzel.chess.evaluation;

import java.util.Comparator;
import java.util.List;
import java.util.Set;

import de.neitzel.chess.MoveGenerator;
import de.neitzel.chess.Piece;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.Square;

import static de.neitzel.chess.evaluation.EvaluationFeature.*;
import static de.neitzel.chess.PieceType.*;

/** Collects explainable positional terms independently of the material base. */
final class MiddlegameFeatures {

    /** The four innermost squares. */
    private static final Set<Square> CENTER =
            Set.of(new Square(3, 3), new Square(3, 4), new Square(4, 3), new Square(4, 4));

    /** Stable board order for presenting supporting pieces. */
    private static final Comparator<Square> SQUARE_ORDER =
            Comparator.comparingInt(Square::rank).thenComparingInt(Square::file);

    /** Utility class. */
    private MiddlegameFeatures() {
    }

    /**
     * Adds the selected positional contributors for one piece.
     *
     * @param position snapshot being scored
     * @param square origin square
     * @param piece piece at the origin
     * @param features selected terms
     * @param terms output contribution list
     */
    static void collect(Position position, Square square, Piece piece, Set<EvaluationFeature> features,
                        List<Evaluation.Contribution> terms) {
        Side side = piece.side();
        List<Square> attacks = MoveGenerator.attackedSquares(position, square);
        if (features.contains(MOBILITY) && piece.type() != PAWN && piece.type() != KING) {
            List<Square> targets = attacks.stream().filter(target -> {
                Piece occupant = position.pieces().get(target);
                return occupant == null || occupant.side() != side && occupant.type() != KING;
            }).toList();
            add(terms, MOBILITY, square, piece, targets, 2 * targets.size(), targets.size());
        }
        if (features.contains(CENTER_CONTROL)) {
            List<Square> central = attacks.stream().filter(CENTER::contains).toList();
            add(terms, CENTER_CONTROL, square, piece, central, 5 * central.size(), 2 * central.size());
        }
        if (features.contains(KING_ATTACK) && piece.type() != KING) {
            List<Square> zone = position.pieces().entrySet().stream()
                    .filter(entry -> entry.getValue().equals(new Piece(side.opposite(), KING)))
                    .flatMap(entry -> attacks.stream().filter(target -> distance(target, entry.getKey()) <= 1))
                    .distinct().toList();
            add(terms, KING_ATTACK, square, piece, zone, 6 * zone.size(), zone.size());
        }

        switch (piece.type()) {
            case KING -> {
                if (features.contains(PAWN_SHIELD)) {
                    shield(position, square, piece, terms);
                }
            }
            case KNIGHT, BISHOP -> {
                if (features.contains(DEVELOPMENT)) {
                    int relativeRank = side == Side.WHITE ? square.rank() : 7 - square.rank();
                    boolean homeFile = piece.type() == KNIGHT ? square.file() == 1 || square.file() == 6
                            : square.file() == 2 || square.file() == 5;
                    if (relativeRank != 0 || !homeFile) {
                        add(terms, DEVELOPMENT, square, piece, List.of(), 12, 0);
                    }
                }
                if (features.contains(BISHOP_PAIR) && piece.type() == BISHOP) {
                    bishopPair(position, square, piece, terms);
                }
            }
            case ROOK -> {
                if (features.contains(ROOK_FILE)) {
                    rookFile(position, square, piece, terms);
                }
            }
            case PAWN -> pawnStructure(position, square, piece, features, terms);
            case QUEEN -> {
                // All queen terms are shared with other active pieces.
            }
        }
    }

    /**
     * Finds shielding pawns across the king's file and neighboring files.
     *
     * @param position board snapshot
     * @param king king square
     * @param piece king
     * @param terms output contributions
     */
    private static void shield(Position position, Square king, Piece piece, List<Evaluation.Contribution> terms) {
        int front = king.rank() + (piece.side() == Side.WHITE ? 1 : -1);
        List<Square> shield = pawnSquares(position, piece.side()).stream()
                .filter(pawn -> pawn.rank() == front && Math.abs(king.file() - pawn.file()) <= 1).toList();
        add(terms, PAWN_SHIELD, king, piece, shield, 10 * shield.size(), 0);
    }

    /**
     * Awards one bonus when the side controls bishops of both square colors.
     *
     * @param position board snapshot
     * @param square candidate anchor bishop
     * @param bishop piece on the anchor
     * @param terms output contributions
     */
    private static void bishopPair(Position position, Square square, Piece bishop, List<Evaluation.Contribution> terms) {
        List<Square> bishops = position.pieces().entrySet().stream().filter(entry -> entry.getValue().equals(bishop))
                .map(java.util.Map.Entry::getKey).sorted(SQUARE_ORDER).toList();
        if (bishops.getFirst().equals(square)) {
            bishops.stream().filter(other -> (distanceParity(other) != distanceParity(square))).findFirst()
                    .ifPresent(other -> add(terms, BISHOP_PAIR, square, bishop, List.of(other), 24, 32));
        }
    }

    /**
     * Determines whether the rook's file is open or half-open.
     *
     * @param position board snapshot
     * @param square rook location
     * @param rook piece on the file
     * @param terms output contributions
     */
    private static void rookFile(Position position, Square square, Piece rook, List<Evaluation.Contribution> terms) {
        if (pawnSquares(position, rook.side()).stream().noneMatch(pawn -> pawn.file() == square.file())) {
            List<Square> enemy = pawnSquares(position, rook.side().opposite()).stream()
                    .filter(pawn -> pawn.file() == square.file()).toList();
            add(terms, ROOK_FILE, square, rook, enemy, enemy.isEmpty() ? 16 : 8, enemy.isEmpty() ? 12 : 6);
        }
    }

    /**
     * Examines isolation, doubled pawns and the path of a passed pawn.
     *
     * @param position board snapshot
     * @param square pawn location
     * @param pawn rated pawn
     * @param features selected terms
     * @param terms output contributions
     */
    private static void pawnStructure(Position position, Square square, Piece pawn, Set<EvaluationFeature> features,
                                      List<Evaluation.Contribution> terms) {
        List<Square> friendly = pawnSquares(position, pawn.side());
        if (features.contains(ISOLATED_PAWN)
                && friendly.stream().noneMatch(other -> Math.abs(other.file() - square.file()) == 1)) {
            add(terms, ISOLATED_PAWN, square, pawn, List.of(), -12, -9);
        }
        if (features.contains(DOUBLED_PAWN)) {
            friendly.stream().filter(other -> other.file() == square.file() && ahead(other, square, pawn.side()))
                    .findFirst().ifPresent(other -> add(terms, DOUBLED_PAWN, square, pawn, List.of(other), -14, -18));
        }
        if (features.contains(PASSED_PAWN) && pawnSquares(position, pawn.side().opposite()).stream()
                .noneMatch(other -> Math.abs(other.file() - square.file()) <= 1 && ahead(other, square, pawn.side()))) {
            int progress = pawn.side() == Side.WHITE ? square.rank() : 7 - square.rank();
            if (progress < 7) {
                Square advance = new Square(square.file(), square.rank() + (pawn.side() == Side.WHITE ? 1 : -1));
                boolean blocked = position.pieces().containsKey(advance);
                add(terms, PASSED_PAWN, square, pawn, List.of(advance),
                        progress * (blocked ? 2 : 4), progress * (blocked ? 5 : 10));
            }
        }
    }

    /**
     * Lists the pawns of one side in board order.
     *
     * @param position board snapshot
     * @param side side of the pawns
     * @return the occupied squares
     */
    private static List<Square> pawnSquares(Position position, Side side) {
        Piece pawn = new Piece(side, PAWN);
        return position.pieces().entrySet().stream().filter(entry -> entry.getValue().equals(pawn))
                .map(java.util.Map.Entry::getKey).sorted(SQUARE_ORDER).toList();
    }

    /**
     * Compares ranks in a pawn's movement direction.
     *
     * @param candidate square to examine
     * @param origin original pawn square
     * @param side side of the pawn
     * @return whether the candidate is ahead
     */
    private static boolean ahead(Square candidate, Square origin, Side side) {
        return side == Side.WHITE ? candidate.rank() > origin.rank() : candidate.rank() < origin.rank();
    }

    /**
     * Gets square color as coordinate parity.
     *
     * @param square square to compare
     * @return parity of its file and rank
     */
    private static int distanceParity(Square square) {
        return (square.file() + square.rank()) % 2;
    }

    /**
     * Measures distance by king moves.
     *
     * @param first starting coordinate
     * @param second destination
     * @return largest distance in either coordinate
     */
    private static int distance(Square first, Square second) {
        return Math.max(Math.abs(first.file() - second.file()), Math.abs(first.rank() - second.rank()));
    }

    /**
     * Adds a nonzero term with a sign determined by its owning side.
     *
     * @param terms output list
     * @param feature feature being scored
     * @param square origin
     * @param piece origin piece
     * @param related supporting or affected squares
     * @param middle middle-game bonus or penalty
     * @param end endgame bonus or penalty
     */
    private static void add(List<Evaluation.Contribution> terms, EvaluationFeature feature, Square square, Piece piece,
                            List<Square> related, int middle, int end) {
        if (middle != 0 || end != 0) {
            int sign = piece.side() == Side.WHITE ? 1 : -1;
            terms.add(new Evaluation.Contribution(feature, square, piece, related, sign * middle, sign * end));
        }
    }
}
