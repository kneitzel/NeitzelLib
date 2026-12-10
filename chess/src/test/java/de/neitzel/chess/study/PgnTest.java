package de.neitzel.chess.study;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayDeque;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies complete variation roundtrips and import diagnostics. */
class PgnTest {

    /** Creates the test instance. */
    PgnTest() {
    }

    /** Preserves tags, root notes, both comment positions, glyphs and recursive variations. */
    @Test
    void roundtripsAMultiGameDocumentWithVariations() {
        String input = """
                [Event "Übung"]
                [Custom_Label "Café"]
                [Result "*"]

                {Wurzel} 1.e4 {Hauptzug} 1...e5 (1...{Vorher} c5!? {Sizilianisch}
                2.Nf3 (2.c3 $7 {Alapin})) (1...e6 {Französisch}) 2.Nf3 *

                [SetUp "1"]
                [FEN "4k3/P7/8/8/8/8/8/4K3 w - - 0 42"]
                [Result "*"]

                42.a8=N {Unterverwandlung} *
                """;
        List<VariationTree> parsed = Pgn.parse(input);
        assertEquals(2, parsed.size());
        VariationTree first = parsed.getFirst();
        assertEquals("Café", first.tags().get("Custom_Label"));
        var root = first.node(VariationTree.ROOT);
        assertEquals(List.of("Wurzel"), root.annotations().afterMove());
        var e4 = first.node(root.children().getFirst());
        assertEquals(3, e4.children().size());
        var c5 = first.node(e4.children().get(1));
        assertEquals(List.of("Vorher"), c5.annotations().beforeMove());
        assertEquals(List.of("Sizilianisch"), c5.annotations().afterMove());
        assertEquals(List.of(5), c5.annotations().nags());
        assertEquals(List.of(7), first.node(c5.children().get(1)).annotations().nags());
        assertEquals(42, parsed.getLast().node(VariationTree.ROOT).position().fullmoveNumber());

        String exported = Pgn.format(first) + "\n" + Pgn.format(parsed.getLast());
        List<VariationTree> decoded = Pgn.parse(exported);
        assertEquals(2, decoded.size());
        for (int i = 0; i < decoded.size(); i++) {
            assertEquivalent(parsed.get(i), decoded.get(i));
        }
    }

    /** Reports the bad token in the second game while preserving a previously opened document. */
    @Test
    void reportsGameAndTokenWithoutReplacingExistingData() {
        VariationTree existing = Pgn.parse("1. e4 *").getFirst();
        String previous = Pgn.format(existing);
        var failure = assertThrows(IllegalArgumentException.class,
                () -> Pgn.parse(previous + "\n[Event \"Bad\"]\n\n1. e5 *"));
        assertTrue(failure.getMessage().contains("game 2"));
        assertTrue(failure.getMessage().contains("token 'e5'"));
        assertEquals(previous, Pgn.format(existing));
    }

    /**
     * Reports the overflowing move and resumes with the next PGN record.
     *
     * @throws IOException if reading the test input fails
     */
    @Test
    void recoversFromAMoveCounterOverflow() throws IOException {
        String input = """
                [SetUp "1"]
                [FEN "4k3/8/8/8/8/8/R7/4K3 b - - 0 2147483647"]

                2147483647... Kd7 *

                [Event "Valid"]

                1. e4 *
                """;
        var report = Pgn.importGames(new StringReader(input));
        assertEquals(1, report.problems().size());
        var problem = report.problems().getFirst();
        assertEquals(1, problem.number());
        assertTrue(problem.diagnostic().contains("token 'Kd7'"));
        assertEquals(1, report.games().size());
        assertEquals(2, report.games().getFirst().number());
        assertEquals("Valid", report.games().getFirst().tree().tags().get("Event"));
        assertEquals(problem.diagnostic(), assertThrows(IllegalArgumentException.class, () -> Pgn.parse(input)).getMessage());
    }

    /** Preserves a tag with an escaped quote and backslash and a comment ending with a brace. */
    @Test
    void roundtripsEscapedAndLineCommentContent() {
        VariationTree document = Pgn.parse("[Event \"A \\\"quoted\\\" \\\\ name\"]\n1. e4 ;line }\n*").getFirst();
        assertEquals("A \"quoted\" \\ name", document.tags().get("Event"));
        var node = document.node(document.node(VariationTree.ROOT).children().getFirst());
        assertEquals(List.of("line }"), node.annotations().afterMove());
        assertEquivalent(document, Pgn.parse(Pgn.format(document)).getFirst());
    }

    /**
     * Compares two documents by structure and values, allowing regenerated node identities.
     *
     * @param expected source document
     * @param actual decoded document
     */
    private static void assertEquivalent(VariationTree expected, VariationTree actual) {
        assertEquals(expected.tags(), actual.tags());
        var left = new ArrayDeque<Long>();
        var right = new ArrayDeque<Long>();
        left.push(VariationTree.ROOT);
        right.push(VariationTree.ROOT);
        while (!left.isEmpty()) {
            var a = expected.node(left.pop());
            var b = actual.node(right.pop());
            assertEquals(a.position(), b.position());
            assertEquals(a.move(), b.move());
            assertEquals(a.annotations(), b.annotations());
            assertEquals(a.children().size(), b.children().size());
            left.addAll(a.children());
            right.addAll(b.children());
        }
        assertTrue(right.isEmpty());
    }
}
