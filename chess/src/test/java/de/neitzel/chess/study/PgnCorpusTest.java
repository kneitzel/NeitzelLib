package de.neitzel.chess.study;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.concurrent.CancellationException;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies the source filter, repeatable output and atomic publication. */
class PgnCorpusTest {

    /** Provenance for the independently authored corpus fixture. */
    private static final PgnCorpus.Options OPTIONS =
            new PgnCorpus.Options(URI.create("urn:neitzellib:chess:corpus-fixture"), "MIT", 1200);

    /** Creates the test instance. */
    PgnCorpusTest() {
    }

    /**
     * Rebuilds the same archive twice and compares the manifests and bytes.
     *
     * @param temporary directory allocated for the test
     * @throws IOException if a test file cannot be accessed
     */
    @Test
    void producesDeterministicFilteredArchives(@TempDir Path temporary) throws IOException {
        Path input = fixture(temporary);
        Path output = temporary.resolve("games.zip");
        var first = PgnCorpus.build(input, output, OPTIONS, () -> false);
        var secondFile = temporary.resolve("second.zip");
        var second = PgnCorpus.build(input, secondFile, OPTIONS, () -> false);
        assertEquals(first, second);
        assertArrayEquals(Files.readAllBytes(output), Files.readAllBytes(secondFile));
        assertEquals(1, first.accepted());
        assertEquals(1, first.duplicates());
        assertEquals(2, first.filtered());
        assertEquals(64, first.sourceSha256().length());
        assertEquals(64, first.gamesSha256().length());
        assertEquals(OPTIONS, first.options());
        var games = new ArrayList<VariationTree>();
        PgnCorpus.readGames(output, games::add);
        assertEquals(1, games.size());
        assertEquals("Fixture A", games.getFirst().tags().get("White"));
    }

    /**
     * Attempts a broken and a cancelled rebuild over a valid archive.
     *
     * @param temporary directory allocated for the test
     * @throws IOException if a test file cannot be accessed
     */
    @Tag("CHESS-08")
    @Test
    void retainsExistingArchiveAfterABadOrAbortedImport(@TempDir Path temporary) throws IOException {
        Path input = fixture(temporary);
        Path output = temporary.resolve("games.zip");
        PgnCorpus.build(input, output, OPTIONS, () -> false);
        byte[] before = Files.readAllBytes(output);
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        assertThrows(CancellationException.class,
                () -> PgnCorpus.build(input, output, OPTIONS, () -> calls.incrementAndGet() >= 3));
        assertArrayEquals(before, Files.readAllBytes(output));

        Files.writeString(input, Files.readString(input) + "\n1.e5 *\n");
        var failure = assertThrows(IllegalArgumentException.class, () -> PgnCorpus.build(input, output, OPTIONS, () -> false));
        assertTrue(failure.getMessage().contains("game 5"));
        assertArrayEquals(before, Files.readAllBytes(output));
    }

    /**
     * Copies the small example input to an editable file.
     *
     * @param directory destination directory
     * @return the input path
     * @throws IOException if the fixture cannot be read or copied
     */
    private static Path fixture(Path directory) throws IOException {
        Path input = directory.resolve("fixture.pgn");
        try (var source = PgnCorpusTest.class.getResourceAsStream("corpus.pgn")) {
            Files.copy(source, input);
        }
        return input;
    }
}
