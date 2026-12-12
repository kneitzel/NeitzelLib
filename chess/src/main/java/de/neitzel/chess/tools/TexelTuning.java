package de.neitzel.chess.tools;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.SplittableRandom;

import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.evaluation.Evaluation;
import de.neitzel.chess.evaluation.EvaluationFeature;
import de.neitzel.chess.evaluation.PositionEvaluator;
import de.neitzel.chess.study.VariationTree;

/** Fits classical feature multipliers offline using the Texel result-prediction objective. */
public final class TexelTuning {

    /** Logistic scaling in centipawns. */
    private static final double LOGISTIC_SCALE = 400;
    /** Search steps for bounded deterministic coordinate descent. */
    private static final List<Double> STEPS = List.of(0.5, 0.25, 0.125, 0.0625);

    /** Utility class. */
    private TexelTuning() {
    }

    /**
     * Fits feature weights with game-level holdout and deterministic ordering.
     *
     * @param games independently identified training sources
     * @param dataVersion version of the source corpus
     * @param seed shuffle seed
     * @return reproducible weights, split and prediction errors
     */
    public static Report fit(List<TrainingGame> games, String dataVersion, long seed) {
        if (games.size() < 2 || new HashSet<>(games.stream().map(TrainingGame::id).toList()).size() != games.size()) {
            throw new IllegalArgumentException("Expected at least two uniquely identified games");
        }
        var shuffled = new ArrayList<>(games);
        shuffled.sort(Comparator.comparing(TrainingGame::id));
        var random = new SplittableRandom(seed);
        for (int index = shuffled.size() - 1; index > 0; index--) {
            Collections.swap(shuffled, index, random.nextInt(index + 1));
        }
        int boundary = Math.clamp(shuffled.size() * 3 / 4, 1, shuffled.size() - 1);
        var training = shuffled.subList(0, boundary);
        var heldOut = shuffled.subList(boundary, shuffled.size());
        var trainRows = rows(training);
        var heldRows = rows(heldOut);
        double[] factors = new double[EvaluationFeature.values().length];
        java.util.Arrays.fill(factors, 1);
        double beforeTrain = error(trainRows, factors);
        double beforeHeld = error(heldRows, factors);
        for (double step : STEPS) {
            for (int index = 0; index < factors.length; index++) {
                improve(trainRows, factors, index, step);
            }
        }
        var fitted = new EnumMap<EvaluationFeature, Double>(EvaluationFeature.class);
        for (EvaluationFeature feature : EvaluationFeature.values()) {
            fitted.put(feature, factors[feature.ordinal()]);
        }
        var weights = new Weights(dataVersion, seed, fitted);
        return new Report(weights, training.stream().map(TrainingGame::id).toList(),
                heldOut.stream().map(TrainingGame::id).toList(), beforeTrain, error(trainRows, factors),
                beforeHeld, error(heldRows, factors));
    }

    /**
     * Records the partitionable samples along one annotated game's main path.
     *
     * @param id stable game identity in the corpus
     * @param game legal PGN-derived tree with a finished result tag
     * @param stride take one position every given number of half-moves
     * @return labeled positions from the chosen game
     */
    public static TrainingGame fromGame(String id, VariationTree game, int stride) {
        if (stride < 1) {
            throw new IllegalArgumentException("Expected a positive sampling stride");
        }
        double target = switch (game.tags().getOrDefault("Result", "*")) {
            case "1-0" -> 1;
            case "1/2-1/2" -> 0.5;
            case "0-1" -> 0;
            default -> throw new IllegalArgumentException("A finished result is required for tuning");
        };
        var positions = new ArrayList<Position>();
        var node = game.node(VariationTree.ROOT);
        int ply = 0;
        while (!node.children().isEmpty()) {
            if (ply % stride == 0) {
                positions.add(node.position());
            }
            node = game.node(node.children().getFirst());
            ply++;
        }
        return new TrainingGame(id, positions, target);
    }

    /**
     * Flattens the unchanged evaluator's signed phase-weighted features into a vector.
     *
     * @param position sampled board position
     * @return one centipawn component per evaluation feature
     */
    private static double[] features(Position position) {
        Evaluation evaluation = PositionEvaluator.evaluate(position);
        double[] result = new double[EvaluationFeature.values().length];
        for (var term : evaluation.contributions()) {
            result[term.feature().ordinal()] += (term.middleGame() * evaluation.middleGameWeight()
                    + term.endgame() * evaluation.endgameWeight()) / 24.0;
        }
        return result;
    }

    /**
     * Precomputes immutable feature rows for one partition.
     *
     * @param games complete games in that partition
     * @return sampled feature rows with normalized sample weight
     */
    private static List<Row> rows(List<TrainingGame> games) {
        var rows = new ArrayList<Row>();
        for (TrainingGame game : games) {
            double sampleWeight = 1.0 / game.positions().size() / games.size();
            for (Position position : game.positions()) {
                rows.add(new Row(features(position), game.whiteResult(), sampleWeight));
            }
        }
        return rows;
    }

    /**
     * Tries both directions of one feature adjustment and keeps the lower training loss.
     *
     * @param rows training vectors
     * @param factors mutable feature multipliers
     * @param index feature coordinate to test
     * @param step absolute candidate adjustment
     */
    private static void improve(List<Row> rows, double[] factors, int index, double step) {
        double base = factors[index];
        double best = base;
        double bestError = error(rows, factors);
        for (double direction : new double[] {-1, 1}) {
            factors[index] = Math.clamp(base + direction * step, 0, 3);
            double candidate = error(rows, factors);
            if (candidate + 1e-12 < bestError) {
                best = factors[index];
                bestError = candidate;
            }
        }
        factors[index] = best;
    }

    /**
     * Calculates weighted squared error between game results and expected White scores.
     *
     * @param rows fixed feature vectors
     * @param factors tested multipliers
     * @return mean squared prediction error with equal game weighting
     */
    private static double error(List<Row> rows, double[] factors) {
        double result = 0;
        for (Row row : rows) {
            double score = 0;
            for (int index = 0; index < factors.length; index++) {
                score += row.features()[index] * factors[index];
            }
            double prediction = 1 / (1 + Math.pow(10, -score / LOGISTIC_SCALE));
            double difference = prediction - row.target();
            result += row.weight() * difference * difference;
        }
        return result;
    }

    /**
     * One complete game identifier and labeled position sample.
     *
     * @param id stable unique game identity used for splitting
     * @param positions sampled positions, independent of side to move
     * @param whiteResult tournament result from White's perspective
     */
    public record TrainingGame(String id, List<Position> positions, double whiteResult) {

        /** Copies sample positions and validates permitted game outcome labels.
         * @param id stable unique game identity used for splitting
         * @param positions sampled positions, independent of side to move
         * @param whiteResult tournament result from White's perspective
         */
        public TrainingGame {
            positions = List.copyOf(positions);
            if (id.isBlank() || positions.isEmpty() || whiteResult != 0 && whiteResult != 0.5 && whiteResult != 1) {
                throw new IllegalArgumentException("Expected a named game with positions and a finished result");
            }
        }
    }

    /**
     * Fitted weights with their corpus version and seed.
     *
     * @param dataVersion training corpus identifier
     * @param seed game split seed
     * @param factors multiplier per feature, with missing entries using one
     */
    public record Weights(String dataVersion, long seed, Map<EvaluationFeature, Double> factors) {

        /** Copies and validates all learned factors.
         * @param dataVersion training corpus identifier
         * @param seed game split seed
         * @param factors multiplier per feature, with missing entries using one
         */
        public Weights {
            factors = Map.copyOf(factors);
            if (dataVersion.isBlank() || factors.values().stream().anyMatch(value -> !Double.isFinite(value)
                    || value < 0 || value > 3)) {
                throw new IllegalArgumentException("Expected a corpus version and factors within zero and three");
            }
        }

        /**
         * Produces a named theme breakdown using the tuned weights.
         *
         * @param position analyzed position snapshot
         * @return signed phase-weighted theme values, positive for White
         */
        public Map<EvaluationFeature, Double> contributions(Position position) {
            var features = features(position);
            var result = new EnumMap<EvaluationFeature, Double>(EvaluationFeature.class);
            for (EvaluationFeature feature : EvaluationFeature.values()) {
                result.put(feature, factors.getOrDefault(feature, 1.0) * features[feature.ordinal()]);
            }
            return Collections.unmodifiableMap(result);
        }

        /**
         * Supplies a drop-in search evaluator without changing the classical default.
         *
         * @param position analyzed position
         * @return active-side score in centipawns
         */
        public int activeScore(Position position) {
            double total = contributions(position).values().stream().mapToDouble(Double::doubleValue).sum();
            int score = (int) Math.clamp(total, -90_000.0, 90_000.0);
            return position.sideToMove() == Side.WHITE ? score : -score;
        }

        /**
         * Writes the versioned experimental weights.
         *
         * @param file weights output path
         * @throws IOException if the file cannot be saved
         */
        public void write(Path file) throws IOException {
            var values = new Properties();
            values.setProperty("format", "texel-feature-factors-v1");
            values.setProperty("dataVersion", dataVersion);
            values.setProperty("seed", Long.toString(seed));
            factors.forEach((name, value) -> values.setProperty(name.name(), Double.toString(value)));
            try (var writer = Files.newBufferedWriter(file)) {
                values.store(writer, "NeitzelLib experimental evaluation weights");
            }
        }

        /**
         * Reopens a compatible fitted configuration.
         *
         * @param file previously exported weights
         * @return validated model
         * @throws IOException if unreadable or incompatible
         */
        public static Weights read(Path file) throws IOException {
            try (var reader = Files.newBufferedReader(file)) {
                var values = new Properties();
                values.load(reader);
                if (!"texel-feature-factors-v1".equals(values.getProperty("format"))) {
                    throw new IllegalArgumentException("Unknown tuning model format");
                }
                var factors = new EnumMap<EvaluationFeature, Double>(EvaluationFeature.class);
                for (EvaluationFeature feature : EvaluationFeature.values()) {
                    if (values.containsKey(feature.name())) {
                        factors.put(feature, Double.parseDouble(values.getProperty(feature.name())));
                    }
                }
                return new Weights(values.getProperty("dataVersion", ""), Long.parseLong(values.getProperty("seed")), factors);
            } catch (IllegalArgumentException invalid) {
                throw new IOException("Malformed tuning weights", invalid);
            }
        }
    }

    /**
     * Prediction metrics for the experiment.
     *
     * @param weights reproducible trained weights
     * @param training game IDs used during optimization
     * @param heldOut disjoint game IDs reserved for assessment
     * @param baselineTraining untuned training loss
     * @param fittedTraining fitted training loss
     * @param baselineHeldOut untuned holdout loss
     * @param fittedHeldOut fitted holdout loss
     */
    public record Report(Weights weights, List<String> training, List<String> heldOut, double baselineTraining,
                         double fittedTraining, double baselineHeldOut, double fittedHeldOut) {

        /** Captures the exact split before returning it to the caller.
         * @param weights reproducible trained weights
         * @param training game IDs used during optimization
         * @param heldOut disjoint game IDs reserved for assessment
         * @param baselineTraining untuned training loss
         * @param fittedTraining fitted training loss
         * @param baselineHeldOut untuned holdout loss
         * @param fittedHeldOut fitted holdout loss
         */
        public Report {
            training = List.copyOf(training);
            heldOut = List.copyOf(heldOut);
        }
    }

    /**
     * Internal precomputed row for coordinate descent.
     *
     * @param features phase-blended feature terms
     * @param target final White score
     * @param weight contribution to total loss
     */
    private record Row(double[] features, double target, double weight) {
    }
}
