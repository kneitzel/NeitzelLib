package de.neitzel.chess.study;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import de.neitzel.chess.game.Game;
import de.neitzel.chess.game.GameClock;
import de.neitzel.chess.game.GameResult;
import de.neitzel.chess.Move;

/**
 * An independently saved game and variation document.
 *
 * @param id persistent document identity
 * @param tree annotated variation tree
 * @param cursor selected node identity
 * @param played original played line and clock state, if recorded
 * @param analysis retained engine evidence indexed by node identity
 */
public record GameDocument(UUID id, VariationTree tree, long cursor, Optional<PlayedGame> played,
                           Map<Long, AnalysisNote> analysis) {

    /** Copies the document and verifies its references.
     * @param id persistent document identity
     * @param tree annotated variation tree
     * @param cursor selected node identity
     * @param played original played line and clock state, if recorded
     * @param analysis retained engine evidence indexed by node identity
     */
    public GameDocument {
        Objects.requireNonNull(id, "id");
        tree = tree.copy();
        tree.node(cursor);
        analysis = Map.copyOf(analysis);
        for (Long node : analysis.keySet()) {
            tree.node(node);
        }
        if (played.isPresent()) {
            var game = played.orElseThrow();
            var replay = Game.restore(tree.node(VariationTree.ROOT).position(), game.moves(), game.outcome());
            if (replay.position().sideToMove() != game.clock().active()) {
                throw new IllegalArgumentException("The saved clock does not belong to the played line");
            }
        }
    }

    /**
     * Returns an independent copy of the full tree.
     *
     * @return editable snapshot
     */
    @Override
    public VariationTree tree() {
        return tree.copy();
    }

    /**
     * Chronology of the played game and its remaining times, separate from edited variations.
     *
     * @param moves chronological moves of the actual game
     * @param outcome termination result, if present
     * @param clock both remaining times and session clock state
     */
    public record PlayedGame(List<Move> moves, Optional<GameResult> outcome, GameClock.Snapshot clock) {

        /** Captures the chronological moves in an immutable list.
         * @param moves chronological moves of the actual game
         * @param outcome termination result, if present
         * @param clock both remaining times and session clock state
         */
        public PlayedGame {
            moves = List.copyOf(moves);
            Objects.requireNonNull(outcome, "outcome");
            Objects.requireNonNull(clock, "clock");
        }
    }

    /**
     * Saved analysis provenance and summary for one node.
     *
     * @param engine engine identifier or name
     * @param parameters search settings used for the evidence
     * @param depth completed depth in half-moves
     * @param dataVersion external dataset revision or blank for no external data
     * @param summary readable analysis result
     */
    public record AnalysisNote(String engine, Map<String, String> parameters, int depth, String dataVersion,
                               String summary) {

        /** Captures the parameters and checks the metadata.
         * @param engine engine identifier or name
         * @param parameters search settings used for the evidence
         * @param depth completed depth in half-moves
         * @param dataVersion external dataset revision or blank for no external data
         * @param summary readable analysis result
         */
        public AnalysisNote {
            Objects.requireNonNull(engine, "engine");
            parameters = Map.copyOf(parameters);
            Objects.requireNonNull(dataVersion, "dataVersion");
            Objects.requireNonNull(summary, "summary");
            if (depth < 0 || engine.isBlank()) {
                throw new IllegalArgumentException("Expected an engine and nonnegative search depth");
            }
        }
    }
}
