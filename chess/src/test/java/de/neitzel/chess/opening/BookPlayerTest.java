package de.neitzel.chess.opening;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.neitzel.chess.Position;
import de.neitzel.chess.notation.UciMove;
import de.neitzel.chess.search.IterativeSearch;
import de.neitzel.chess.search.Negamax;
import de.neitzel.chess.search.SearchLimits;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies legal book choices and the transition back to regular search. */
class BookPlayerTest {

    /** Stable provenance for synthetic test data. */
    private static final OpeningBook.Metadata METADATA =
            new OpeningBook.Metadata("test-2", URI.create("urn:chess:synthetic"));

    /** Creates the test instance. */
    BookPlayerTest() {
    }

    /** Predetermined choices expose version, candidates and selection mode. */
    @Test
    void weightedChoiceRepeatsAndIgnoresInsufficientOrIllegalMoves() {
        Position root = Position.initial();
        OpeningBook book = new OpeningBook(METADATA, Map.of(OpeningBook.key(root), new OpeningBook.Entry(List.of(), List.of(
                new OpeningBook.Statistics(UciMove.parse("e2e4"), 7, 0, 0),
                new OpeningBook.Statistics(UciMove.parse("d2d4"), 3, 0, 0),
                new OpeningBook.Statistics(UciMove.parse("c2c4"), 1, 0, 0),
                new OpeningBook.Statistics(UciMove.parse("e2e5"), 100, 0, 0)
        ))));
        var player = player(new BookPlayer.Source(Optional.of(book), Optional.empty()));
        var weighted = new BookPlayer.Settings(BookPlayer.Strategy.WEIGHTED, 8, 2, 17);
        var first = choose(player, root, weighted);
        assertEquals(first, choose(player, root, weighted));
        assertEquals(2, first.candidates().size());
        assertEquals(Optional.of("test-2"), first.version());
        assertTrue(first.searchResult().isEmpty());
        var frequent = new BookPlayer.Settings(BookPlayer.Strategy.MOST_OBSERVED, 8, 2, 0);
        assertEquals(Optional.of(UciMove.parse("e2e4")), choose(player, root, frequent).move());
    }

    /**
     * Invalid or stale datasets, uncovered positions and disabled book settings use regular search.
     *
     * @param temporary output directory
     * @throws IOException if the test data cannot be written
     */
    @Test
    void fallsBackForUnavailableAndUnusableBooks(@TempDir Path temporary) throws IOException {
        var settings = new BookPlayer.Settings(BookPlayer.Strategy.MOST_OBSERVED, 8, 1, 0);
        Position root = Position.initial();
        Path corrupt = temporary.resolve("bad.tsv");
        Files.writeString(corrupt, "nchess-opening-book-0\tinvalid");
        var bad = choose(player(BookPlayer.Source.load(corrupt)), root, settings);
        assertTrue(bad.searchResult().isPresent());
        assertTrue(bad.reason().contains("Unsupported"));

        var empty = player(new BookPlayer.Source(Optional.of(new OpeningBook(METADATA, Map.of())), Optional.empty()));
        assertTrue(choose(empty, root, settings).searchResult().isPresent());
        assertTrue(choose(empty, root, new BookPlayer.Settings(BookPlayer.Strategy.DISABLED, 8, 1, 0))
                .reason().contains("disabled"));
        assertTrue(choose(empty, root, new BookPlayer.Settings(BookPlayer.Strategy.MOST_OBSERVED, 0, 1, 0))
                .reason().contains("depth"));
    }

    /**
     * Creates a book player with a deterministic fallback search.
     *
     * @param source book or failure to use
     * @return ready player
     */
    private static BookPlayer player(BookPlayer.Source source) {
        return new BookPlayer(source, new IterativeSearch(new Negamax(position -> 0)));
    }

    /**
     * Obtains a move decision for testing.
     *
     * @param player player to use
     * @param root active position
     * @param settings book policy
     * @return decision with its provenance
     */
    private static BookPlayer.Decision choose(BookPlayer player, Position root, BookPlayer.Settings settings) {
        return player.choose(List.of(root), settings, SearchLimits.depth(1), () -> false, report -> { });
    }
}
