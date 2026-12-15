package de.neitzel.chess.study;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;

import de.neitzel.chess.Position;
import de.neitzel.chess.notation.San;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Uses only constructed local games. */
final class PositionIndexTest {
    /** Test fixture. */
    PositionIndexTest() {}

    /**
     * Writes an independently annotated original.
     * @param path local path
     * @param moves SAN prefix
     * @return last position
     * @throws IOException on write failure
     */
    private static Position game(Path path, String moves) throws IOException {
        var tree = new VariationTree(Position.initial());
        var node = tree.node(0);
        for (String token : moves.split(" ")) {
            node = tree.append(node.id(), San.parse(node.position(), token));
        }
        tree.annotate(node.id(), new NodeAnnotations(List.of(), List.of(path.getFileName().toString()), List.of()));
        tree.setTags(Map.of("Date", "2026.12.14", "TimeControl", "300+2"));
        GameDocuments.write(path, new GameDocument(UUID.randomUUID(), tree, 0, Optional.empty(), Map.of()));
        return node.position();
    }

    /**
     * Validates indexed results, cancellation, private removal and stale handles.
     * @param dir isolated storage
     * @throws IOException on test failure
     */
    @Test
    void lifecycle(@TempDir Path dir) throws IOException {
        var folder = Files.createDirectory(dir.resolve("games"));
        var index = new PositionIndex(folder, dir.resolve("test.positions"));
        var a = folder.resolve("a.nchess");
        var b = folder.resolve("b.nchess");
        var board = game(a, "Nf3 d5 d4 Nf6");
        game(b, "d4 Nf6 Nf3 d5");
        game(folder.resolve("c.nchess"), "Nf3 d5 d4 Nf6");
        var q = new PositionIndex.Query(board, true, true, true, true, "2026", "300+2", PositionIndex.Motif.ANY);
        var direct = index.search(q, false, false, () -> false);
        assertEquals(3, direct.size());
        for (var hit : direct) {
            var doc = hit.open();
            assertEquals(List.of(hit.file().getFileName().toString()),
                    doc.tree().node(doc.cursor()).annotations().afterMove());
        }
        assertEquals(direct, index.search(q, true, false, () -> false));
        var bytes = Files.readAllBytes(index.cache());
        assertEquals(direct, index.search(q, true, false, () -> false));
        var stop = new AtomicInteger();
        assertThrows(CancellationException.class, () -> index.search(q, true, true, () -> stop.incrementAndGet() > 7));
        assertArrayEquals(bytes, Files.readAllBytes(index.cache()));
        bytes[bytes.length - 1] ^= 1;
        Files.write(index.cache(), bytes);
        assertEquals(direct, index.search(q, true, false, () -> false));
        assertFalse(java.util.Arrays.equals(bytes, Files.readAllBytes(index.cache())));
        Files.delete(a);
        assertThrows(IOException.class, direct.getFirst()::open);
        assertEquals(2, index.search(q, true, false, () -> false).size());
        Files.delete(index.cache());
        assertTrue(Files.exists(b));
    }

    /**
     * Compares all motif filters and empty metadata matches against direct replay.
     * @param dir isolated storage
     * @throws IOException on test failure
     */
    @Test
    void filters(@TempDir Path dir) throws IOException {
        var folder = Files.createDirectory(dir.resolve("games"));
        var index = new PositionIndex(folder, dir.resolve("test.positions"));
        game(folder.resolve("a.nchess"), "e4 a6 e5 d5 exd6");
        game(folder.resolve("b.nchess"), "e4 e5 Nf3 Nc6 Bc4 Nf6 O-O");
        game(folder.resolve("c.nchess"), "e4 e5 Bc4 Nc6 Qh5 d6 Qxf7#");
        for (var motif : PositionIndex.Motif.values()) {
            var q = new PositionIndex.Query(Position.initial(), false, false, false, false, "", "", motif);
            var expected = index.search(q, false, false, () -> false);
            assertEquals(expected, index.search(q, true, false, () -> false));
            assertEquals(switch (motif) {
                case ANY -> 22;
                case CAPTURE -> 2;
                case CHECK, CASTLE -> 1;
                case PROMOTION -> 0;
            }, expected.size());
        }
        var absent = new PositionIndex.Query(Position.initial(), false, false, false, false, "", "60", PositionIndex.Motif.ANY);
        assertTrue(index.search(absent, true, false, () -> false).isEmpty());
    }
}
