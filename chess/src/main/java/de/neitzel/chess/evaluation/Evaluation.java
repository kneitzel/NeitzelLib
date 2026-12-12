package de.neitzel.chess.evaluation;

import java.util.List;

import de.neitzel.chess.Piece;
import de.neitzel.chess.Square;

/**
 * An explainable static score and the inputs to its phase interpolation.
 *
 * @param whiteScore score in centipawns, positive for White
 * @param activeScore score in centipawns, positive for the side to move
 * @param middleGameWeight opening and middle-game share from 0 to 24
 * @param endgameWeight endgame share from 0 to 24
 * @param contributions individual terms before phase weighting
 */
public record Evaluation(int whiteScore, int activeScore, int middleGameWeight, int endgameWeight,
                         List<Contribution> contributions) {

    /** Captures the scoring contributions without exposing the accumulation list.
     * @param whiteScore score in centipawns, positive for White
     * @param activeScore score in centipawns, positive for the side to move
     * @param middleGameWeight opening and middle-game share from 0 to 24
     * @param endgameWeight endgame share from 0 to 24
     * @param contributions individual terms before phase weighting
     */
    public Evaluation {
        contributions = List.copyOf(contributions);
    }

    /**
     * A signed contribution from one piece and its location.
     *
     * @param feature selected feature producing the term
     * @param square location of the piece
     * @param piece contributing piece
     * @param relatedSquares attacked, supporting or blocking squares used by the term
     * @param middleGame signed middle-game points from White's perspective
     * @param endgame signed endgame points from White's perspective
     */
    public record Contribution(EvaluationFeature feature, Square square, Piece piece, List<Square> relatedSquares,
                               int middleGame, int endgame) {

        /** Captures the supporting squares without exposing the original list.
         * @param feature selected feature producing the term
         * @param square location of the piece
         * @param piece contributing piece
         * @param relatedSquares attacked, supporting or blocking squares used by the term
         * @param middleGame signed middle-game points from White's perspective
         * @param endgame signed endgame points from White's perspective
         */
        public Contribution {
            relatedSquares = List.copyOf(relatedSquares);
        }

        /**
         * Captures a term depending only on the originating square.
         *
         * @param feature selected feature
         * @param square piece location
         * @param piece contributing piece
         * @param middleGame signed middle-game points
         * @param endgame signed endgame points
         */
        public Contribution(EvaluationFeature feature, Square square, Piece piece, int middleGame, int endgame) {
            this(feature, square, piece, List.of(), middleGame, endgame);
        }
    }
}
