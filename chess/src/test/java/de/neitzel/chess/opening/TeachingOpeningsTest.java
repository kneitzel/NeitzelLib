package de.neitzel.chess.opening;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Position;
import de.neitzel.chess.notation.San;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Checks the packaged teaching sample and its exported index. */
final class TeachingOpeningsTest {

    /** Creates the test suite. */
    TeachingOpeningsTest() {
    }

    /**
     * Finds the Sicilian example through both library and command-line entry points.
     *
     * @param directory destination for the exported index
     * @throws IOException if the book cannot be rebuilt or read
     */
    @Test
    void rebuildsAndExportsThePackagedBook(@TempDir Path directory) throws IOException {
        var initial = Position.initial();
        var e4 = ChessRules.play(initial, San.parse(initial, "e4"));
        var sicilian = ChessRules.play(e4, San.parse(e4, "c5"));
        var destination = directory.resolve("openings.tsv");
        TeachingOpenings.main(new String[] {destination.toString()});
        for (var book : List.of(TeachingOpenings.build(), OpeningBookFiles.read(destination))) {
            var name = book.identify(List.of(initial, e4, sicilian)).orElseThrow();
            assertEquals("B20", name.eco());
            assertEquals("Sicilian Defense", name.title());
            var candidates = book.lookup(e4).orElseThrow().candidates();
            assertTrue(candidates.stream().anyMatch(candidate -> candidate.move().equals(San.parse(e4, "c5"))));
            assertTrue(candidates.stream().allMatch(candidate -> ChessRules.legalMoves(e4).contains(candidate.move())));
        }
    }

    /** Requires exactly one output path. */
    @Test
    void rejectsMissingOutputPath() {
        assertThrows(IllegalArgumentException.class, () -> TeachingOpenings.main(new String[0]));
    }
}
