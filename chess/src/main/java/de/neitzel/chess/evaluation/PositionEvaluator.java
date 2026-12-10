package de.neitzel.chess.evaluation;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import de.neitzel.chess.Piece;
import de.neitzel.chess.PieceType;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.Square;

import static de.neitzel.chess.evaluation.EvaluationFeature.MATERIAL;
import static de.neitzel.chess.evaluation.EvaluationFeature.PIECE_SQUARE;

/** Evaluates material and own piece-square tables with a continuous phase blend. */
public final class PositionEvaluator {

    /** Standard starting weight derived from the starting non-pawn material. */
    private static final int PHASE_MAX = 24;

    /** Utility class. */
    private PositionEvaluator() {
    }

    /**
     * Evaluates a position using all built-in features.
     *
     * @param position snapshot to evaluate
     * @return the score and its individual terms
     */
    public static Evaluation evaluate(Position position) {
        return evaluate(position, EnumSet.allOf(EvaluationFeature.class));
    }

    /**
     * Evaluates only the chosen features, allowing a material-only reference.
     *
     * @param position snapshot to evaluate
     * @param features selected feature set
     * @return the score and contributions
     */
    public static Evaluation evaluate(Position position, Set<EvaluationFeature> features) {
        List<Evaluation.Contribution> contributions = new ArrayList<>();
        int weight = 0;
        var positional = EnumSet.noneOf(EvaluationFeature.class);
        positional.addAll(features);
        positional.remove(MATERIAL);
        positional.remove(PIECE_SQUARE);
        for (int rank = 0; rank < 8; rank++) {
            for (int file = 0; file < 8; file++) {
                Square square = new Square(file, rank);
                Piece piece = position.pieces().get(square);
                if (piece == null) {
                    continue;
                }
                weight += phaseUnits(piece.type());
                int sign = piece.side() == Side.WHITE ? 1 : -1;
                if (features.contains(MATERIAL)) {
                    int material = sign * material(piece.type());
                    contributions.add(new Evaluation.Contribution(MATERIAL, square, piece, material, material));
                }
                if (features.contains(PIECE_SQUARE)) {
                    FieldBonus bonus = fieldBonus(piece, square);
                    contributions.add(new Evaluation.Contribution(PIECE_SQUARE, square, piece,
                            sign * bonus.middleGame(), sign * bonus.endgame()));
                }
                if (!positional.isEmpty()) {
                    MiddlegameFeatures.collect(position, square, piece, positional, contributions);
                }
            }
        }
        int middleGameWeight = Math.min(weight, PHASE_MAX);
        int endgameWeight = PHASE_MAX - middleGameWeight;
        long middleGame = contributions.stream().mapToLong(Evaluation.Contribution::middleGame).sum();
        long endgame = contributions.stream().mapToLong(Evaluation.Contribution::endgame).sum();
        int white = Math.toIntExact((middleGame * middleGameWeight + endgame * endgameWeight) / PHASE_MAX);
        return new Evaluation(white, position.sideToMove() == Side.WHITE ? white : -white,
                middleGameWeight, endgameWeight, contributions);
    }

    /**
     * Gives the fixed material value of a piece.
     *
     * @param type piece category
     * @return material in centipawns, with king outcomes handled outside static evaluation
     */
    public static int material(PieceType type) {
        return switch (type) {
            case PAWN -> 100;
            case KNIGHT -> 320;
            case BISHOP -> 330;
            case ROOK -> 500;
            case QUEEN -> 900;
            case KING -> 0;
        };
    }

    /**
     * Computes non-pawn material units for the phase blend.
     *
     * @param type piece category
     * @return units contributed to the middle-game weight
     */
    private static int phaseUnits(PieceType type) {
        return switch (type) {
            case KNIGHT, BISHOP -> 1;
            case ROOK -> 2;
            case QUEEN -> 4;
            case KING, PAWN -> 0;
        };
    }

    /**
     * Derives piece-square bonuses from center distance and progress from home.
     * Both colors share the same formula after mirroring Black's rank.
     *
     * @param piece active piece
     * @param square occupied square
     * @return the pair of bonuses from the piece owner's perspective
     */
    private static FieldBonus fieldBonus(Piece piece, Square square) {
        int relativeRank = piece.side() == Side.WHITE ? square.rank() : 7 - square.rank();
        int center = 7 - (Math.abs(2 * square.file() - 7) + Math.abs(2 * relativeRank - 7)) / 2;
        return switch (piece.type()) {
            case PAWN -> new FieldBonus(2 * relativeRank, 6 * relativeRank);
            case KNIGHT -> new FieldBonus(4 * center, 3 * center);
            case BISHOP -> new FieldBonus(3 * center, 2 * center);
            case ROOK -> new FieldBonus(2 * relativeRank, 2 * center);
            case QUEEN -> new FieldBonus(center, 2 * center);
            case KING -> new FieldBonus(-4 * center, 5 * center);
        };
    }

    /**
     * Bonuses for one occupied square in the two phases.
     *
     * @param middleGame bonus at full middle-game weight
     * @param endgame bonus at full endgame weight
     */
    private record FieldBonus(int middleGame, int endgame) {
    }
}
