package de.neitzel.chess.study;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.StringReader;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Checks recovery without modifying the strict PGN parser contract. */
final class PgnRecoveryTest {

    /** Creates the test suite. */
    PgnRecoveryTest() {
    }

    /**
     * Keeps games on either side of damaged records and retains source positions.
     *
     * @throws IOException if the test data could not be read
     */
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
