package de.neitzel.chess.opening;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.Zobrist;
import de.neitzel.chess.game.GameRules;
import de.neitzel.chess.search.IterativeSearch;
import de.neitzel.chess.search.SearchLimits;
import de.neitzel.chess.search.SearchReport;

/** Selects a legal book move or delegates the decision to regular search. */
public final class BookPlayer {

    /** Source whose statistics may recommend a move. */
    private final Source source;
    /** Search used outside the configured book coverage. */
    private final IterativeSearch search;

    /**
     * Combines an opening dataset with the existing search.
     *
     * @param source loaded, absent or rejected opening dataset
     * @param search regular search to use as fallback
     */
    public BookPlayer(Source source, IterativeSearch search) {
        this.source = Objects.requireNonNull(source, "source");
        this.search = Objects.requireNonNull(search, "search");
    }

    /**
     * Chooses from the legal, sampled book candidates or invokes the fallback.
     *
     * @param history known positions ending at the current position
     * @param settings opening strategy, coverage and threshold
     * @param limits budget for the fallback search
     * @param cancelled signal from the caller
     * @param progress consumer of completed fallback iterations
     * @return move decision and its provenance
     */
    public Decision choose(List<Position> history, Settings settings, SearchLimits limits, BooleanSupplier cancelled,
                           Consumer<SearchReport> progress) {
        Position root = history.getLast();
        var legal = ChessRules.legalMoveSet(root);
        Optional<String> version = source.book().map(book -> book.metadata().version());
        long played = Math.max(history.size() - 1L, (root.fullmoveNumber() - 1L) * 2
                + (root.sideToMove() == Side.BLACK ? 1 : 0));
        List<OpeningBook.Statistics> candidates = List.of();
        String reason;
        if (settings.strategy() == Strategy.DISABLED) {
            reason = "Opening book disabled";
        } else if (cancelled.getAsBoolean() || GameRules.automaticResult(history, legal).isPresent()) {
            reason = "Search must process cancellation or a terminal position";
        } else if (played >= settings.maximumPly()) {
            reason = "Outside opening book depth";
        } else if (source.book().isEmpty()) {
            reason = source.error().orElse("No opening book configured");
        } else {
            var book = source.book().orElseThrow();
            candidates = book.lookup(root).map(OpeningBook.Entry::candidates).orElse(List.of()).stream()
                    .filter(item -> item.samples() >= settings.minimumSamples() && legal.moves().contains(item.move())).toList();
            if (!candidates.isEmpty()) {
                OpeningBook.Statistics chosen = settings.strategy() == Strategy.MOST_OBSERVED
                        ? candidates.getFirst() : weighted(candidates, root, settings.seed());
                reason = settings.strategy() == Strategy.MOST_OBSERVED ? "Most observations" : "Seeded weighted choice";
                return new Decision(Optional.of(chosen.move()), candidates, version, reason, Optional.empty());
            }
            reason = "No legal book candidate meets the sampling threshold";
        }
        SearchReport result = search.search(history, limits, cancelled, progress);
        return new Decision(result.bestMove(), candidates, version, reason, Optional.of(result));
    }

    /**
     * Chooses by square-root sample weights to retain variation among observed moves.
     *
     * @param candidates nonempty legal candidates above the threshold
     * @param root position used to seed the draw
     * @param seed caller-specified repeatability seed
     * @return selected observation
     */
    private static OpeningBook.Statistics weighted(List<OpeningBook.Statistics> candidates, Position root, long seed) {
        double total = candidates.stream().mapToDouble(candidate -> Math.sqrt(candidate.samples())).sum();
        double ticket = new SplittableRandom(seed ^ Zobrist.key(root)).nextDouble(total);
        for (OpeningBook.Statistics candidate : candidates) {
            ticket -= Math.sqrt(candidate.samples());
            if (ticket < 0) {
                return candidate;
            }
        }
        return candidates.getLast();
    }

    /** Available policies for choosing from recorded opening moves. */
    public enum Strategy {
        /** Always use regular search. */
        DISABLED,
        /** Choose the most frequently observed move with a stable tie break. */
        MOST_OBSERVED,
        /** Use a position-specific seeded draw based on sample counts. */
        WEIGHTED
    }

    /**
     * Opening-book options for a move request.
     *
     * @param strategy selection mode
     * @param maximumPly first half-move at which the book is disabled
     * @param minimumSamples required observations per candidate
     * @param seed repeatability seed for weighted mode
     */
    public record Settings(Strategy strategy, int maximumPly, long minimumSamples, long seed) {

        /**
         * Validates the positive sample requirement and depth range.
         *
         * @param strategy selection mode
         * @param maximumPly first half-move at which the book is disabled
         * @param minimumSamples required observations per candidate
         * @param seed repeatability seed for weighted mode
         * @throws IllegalArgumentException if the settings are invalid
         */
        public Settings {
            if (strategy == null || maximumPly < 0 || minimumSamples < 1) {
                throw new IllegalArgumentException("Expected a strategy, nonnegative depth and positive sample threshold");
            }
        }
    }

    /**
     * Result of loading optional opening data.
     *
     * @param book validated dataset when available
     * @param error reason the configured dataset could not load, if applicable
     */
    public record Source(Optional<OpeningBook> book, Optional<String> error) {

        /**
         * Loads an opening index and records incompatible or corrupt files as unavailable.
         *
         * @param path configured index file
         * @return source for book decisions and regular fallback
         */
        public static Source load(Path path) {
            try {
                return new Source(Optional.of(OpeningBookFiles.read(path)), Optional.empty());
            } catch (IOException failure) {
                return new Source(Optional.empty(), Optional.of(failure.getMessage()));
            }
        }
    }

    /**
     * Chosen action and supporting data for a request.
     *
     * @param move chosen move if one is available
     * @param candidates eligible book candidates
     * @param version book revision when loaded
     * @param reason policy or reason for leaving the book
     * @param searchResult fallback search report when search was used
     */
    public record Decision(Optional<Move> move, List<OpeningBook.Statistics> candidates, Optional<String> version,
                           String reason, Optional<SearchReport> searchResult) {

        /** Copies the candidate list to keep the explanation immutable.
         * @param move chosen move if one is available
         * @param candidates eligible book candidates
         * @param version book revision when loaded
         * @param reason policy or reason for leaving the book
         * @param searchResult fallback search report when search was used
         */
        public Decision {
            candidates = List.copyOf(candidates);
        }
    }
}
