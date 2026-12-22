package de.neitzel.chess.study;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.StringReader;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Checks recovery without modifying the strict PGN parser contract. */
final class PgnRecoveryTest {

    /** Creates the test suite. */
    PgnRecoveryTest() {
    }

    /**
     * Keeps a valid setup game after an unfinished nested variation or an invalid setup.
     *
     * @throws IOException if a test document cannot be read
     */
    @Test
    void recoversFromNestedVariationAndSetupFailures() throws IOException {
        String valid = """
                [Event "Valid setup"]
                [SetUp "1"]
                [FEN "4k3/8/8/8/8/8/8/R3K3 w - - 0 42"]
                42. Ra8+ *
                """;
        for (String invalid : List.of(
                "[Event \"Unfinished\"]\n1. e4 (1. d4 (1. c4) *\n",
                "[Event \"No starting position\"]\n[SetUp \"1\"]\n1. e4 *\n")) {
            var report = Pgn.importGames(new StringReader(invalid + valid));
            assertEquals(1, report.problems().size());
            assertEquals(1, report.problems().getFirst().number());
            var failure = assertThrows(IllegalArgumentException.class, () -> Pgn.parse(invalid + valid));
            assertEquals(report.problems().getFirst().diagnostic(), failure.getMessage());
            assertTrue(failure.getMessage().contains(invalid.contains("SetUp")
                    ? "SetUp requires a FEN tag" : "Unfinished variation"));
            var imported = report.games().getFirst();
            assertEquals(2, imported.number());
            assertEquals(42, imported.tree().node(VariationTree.ROOT).position().fullmoveNumber());
        }
    }

    /**
     * Keeps games on either side of damaged records and retains source positions.
     *
     * @throws IOException if the test data could not be read
     */
    @Tag("CHESS-04")
    @Test
    void reportsBadGamesSeparately() throws IOException {
        String source = """
                [Event "One"]
                1. e4 *
                [Event "Broken move"]
                1. e5 *
                [Event "Missing result"]
                1. c4
                [Event "Four"]
                1. d4 *
                """;
        var report = Pgn.importGames(new StringReader(source));
        assertEquals(List.of(1, 4), report.games().stream().map(Pgn.ImportedGame::number).toList());
        assertEquals(List.of(2, 3), report.problems().stream().map(Pgn.ImportProblem::number).toList());
        assertEquals("Four", report.games().getLast().tree().tags().get("Event"));
        assertTrue(report.problems().getLast().diagnostic().contains("Missing movetext result marker"));
        assertThrows(IllegalArgumentException.class, () -> Pgn.parse(source));
    }
}
