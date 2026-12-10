package de.neitzel.chess.study;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.neitzel.chess.game.GameClock;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.notation.UciMove;

/** Checks native roundtrips, rebuildable archive searches and writing failures. */
final class GameDocumentsTest {

    /** Creates the test suite. */
    GameDocumentsTest() {
    }

    /**
     * Reopens a branched document, including unequal clocks, stable IDs and engine metadata.
     *
     * @param directory temporary test directory
     * @throws IOException if the native file could not be written or read
     */
    @Test
    void roundTripsACompleteDocument(@TempDir Path directory) throws IOException {
        var tree = new VariationTree(Position.initial());
        Move e4 = UciMove.parse("e2e4");
        long main = tree.append(0, e4).id();
        long alternative = tree.append(0, UciMove.parse("d2d4")).id();
        long nested = tree.append(alternative, UciMove.parse("d7d5")).id();
        tree.reorder(0, List.of(alternative, main));
        var notes = new NodeAnnotations(List.of("Vor dem Zug"), List.of("Mit } und einem Zeilenumbruch\n"), List.of(1, 14));
        tree.annotate(nested, notes);
        tree.setTags(Map.of("White", "Ada", "Black", "Grace", "Date", "2026.12.09", "Result", "*"));
        var timing = new GameClock.Settings(Duration.ofMinutes(5), Duration.ofSeconds(2));
        var clock = new GameClock.Snapshot(timing, Side.BLACK, Duration.ofSeconds(278), Duration.ofSeconds(296), false, false);
        var played = new GameDocument.PlayedGame(List.of(e4), Optional.empty(), clock);
        var evidence = new GameDocument.AnalysisNote("Reference", Map.of("nodes", "1000"), 3, "local-v1", "Close score");
        UUID id = UUID.randomUUID();
        var original = new GameDocument(id, tree, nested, Optional.of(played), Map.of(nested, evidence));
        Path file = directory.resolve("roundtrip.nchess");
        GameDocuments.write(file, original);
        var actual = GameDocuments.read(file);
        assertEquals(id, actual.id());
        assertEquals(nested, actual.cursor());
        assertEquals(tree.tags(), actual.tree().tags());
        assertEquals(List.of(alternative, main), actual.tree().node(0).children());
        assertEquals(notes, actual.tree().node(nested).annotations());
        assertEquals(played, actual.played().orElseThrow());
        assertEquals(evidence, actual.analysis().get(nested));
        assertTrue(actual.tree().append(0, UciMove.parse("c2c4")).id() > nested);
    }

    /**
     * Rebuilds the index without relying on filename conventions for player names.
     *
     * @param directory temporary collection directory
     * @throws IOException if archive IO fails
     */
    @Test
    void indexesSameNameGamesByIdentity(@TempDir Path directory) throws IOException {
        var archive = new GameArchive(directory);
        var first = new VariationTree(Position.initial());
        first.setTags(Map.of("White", "Ada", "Black", "Grace", "Date", "2026.12.09", "ECO", "A10", "Result", "1-0"));
        var second = first.copy();
        second.setTags(Map.of("White", "Ada", "Black", "Grace", "Date", "2026.12.10", "ECO", "C20", "Result", "0-1"));
        UUID one = UUID.randomUUID();
        UUID two = UUID.randomUUID();
        archive.save(new GameDocument(one, first, 0, Optional.empty(), Map.of()));
        archive.save(new GameDocument(two, second, 0, Optional.empty(), Map.of()));
        Files.writeString(directory.resolve("broken.nchess"), "version=9");
        var index = new GameArchive(directory).rebuild();
        assertEquals(2, index.search(new GameArchive.Query("ada", "", "", "")).size());
        assertEquals(List.of(two), index.search(new GameArchive.Query("GRACE", "2026.12", "0-1", "c20"))
                .stream().map(GameArchive.Entry::id).toList());
        assertEquals("C20", archive.open(two).tree().tags().get("ECO"));
        assertEquals(1, index.unreadable().size());
    }

    /**
     * Rejects an invalid replacement while keeping the saved native file readable.
     *
     * @param directory temporary directory for the original game
     * @throws IOException if saving the original file fails
     */
    @Test
    void keepsLastReadableFileOnRejectedSave(@TempDir Path directory) throws IOException {
        UUID id = UUID.randomUUID();
        var original = new VariationTree(Position.initial());
        Path file = directory.resolve("safe.nchess");
        GameDocuments.write(file, new GameDocument(id, original, 0, Optional.empty(), Map.of()));
        var oversized = new LinkedHashMap<String, String>();
        for (int index = 0; index <= 100_000; index++) {
            oversized.put("Tag" + index, "value");
        }
        original.setTags(oversized);
        assertThrows(IllegalArgumentException.class, () ->
                GameDocuments.write(file, new GameDocument(id, original, 0, Optional.empty(), Map.of())));
        assertEquals(id, GameDocuments.read(file).id());
        assertTrue(GameDocuments.read(file).tree().tags().isEmpty());
    }
}
