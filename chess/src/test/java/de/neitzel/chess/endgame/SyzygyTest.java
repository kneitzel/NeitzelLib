package de.neitzel.chess.endgame;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.search.IterativeSearch;
import de.neitzel.chess.search.Negamax;
import de.neitzel.chess.Position;
import de.neitzel.chess.search.SearchLimits;
import de.neitzel.chess.notation.UciMove;
import de.neitzel.chess.evaluation.PositionEvaluator;

/** Checks the small independently probed KQvK examples and the search fallback. */
final class SyzygyTest {

    /** White can immediately mate with Qg7. */
    private static final Position WIN = Fen.parse("7k/8/5KQ1/8/8/8/8/8 w - - 0 1");
    /** Black moves in a lost position. */
    private static final Position LOSS = Fen.parse("7k/8/4K3/5Q2/8/8/8/8 b - - 0 1");
    /** Black can take the queen and leave bare kings. */
    private static final Position DRAW = Fen.parse("7k/6Q1/8/8/8/8/8/4K3 b - - 0 1");

    /** Creates the test suite. */
    SyzygyTest() {
    }

    /** Retains the five outcomes and decodes each move from the correct perspective. */
    @Test
    void decodesSideToMoveAndDtz() {
        assertProbe(WIN, "Win", 1, "1. Qg7#", Syzygy.Wdl.WIN, "g6g7");
        assertProbe(LOSS, "Loss", 6, "1... Kg7", Syzygy.Wdl.LOSS, "h8g7");
        assertProbe(DRAW, "Draw", 0, "1... Kxg7", Syzygy.Wdl.DRAW, "h8g7");
        assertProbe(WIN, "CursedWin", 101, "1. Qg7#", Syzygy.Wdl.CURSED_WIN, "g6g7");
        assertProbe(LOSS, "BlessedLoss", 102, "1... Kg7", Syzygy.Wdl.BLESSED_LOSS, "h8g7");
    }

    /** Rejects incompatible sources and routes the move request to regular search. */
    @Tag("CHESS-09")
    @Test
    void usesSearchForMissingAndUnsupportedSources() {
        var source = new Syzygy(Path.of("missing-fathom-test-binary"), Path.of("."), Duration.ofSeconds(1));
        assertEquals(Syzygy.Status.MISSING_SOURCE, source.probe(WIN).status());
        assertEquals(Syzygy.Status.UNSUPPORTED_POSITION, source.probe(Position.initial()).status());
        var decision = source.choose(List.of(WIN), new IterativeSearch(new Negamax(position -> PositionEvaluator.evaluate(position).activeScore())), SearchLimits.depth(1),
                () -> false, report -> { });
        assertTrue(decision.search().isPresent());
        assertEquals("g6g7", UciMove.format(decision.move().orElseThrow()));
    }

    /** Rejects an illegal principal move even with known WDL and DTZ tags. */
    @Test
    void rejectsIllegalVariant() {
        assertEquals(Syzygy.Status.INVALID_OUTPUT, Syzygy.decode(WIN,
                "[WDL \"Win\"]\n[DTZ \"1\"]\n\n1. Qg8#").status());
    }

    /**
     * Checks the header, ply magnitude and legal first move decoded from a reply.
     *
     * @param position probe root
     * @param header outcome spelling in the reply
     * @param distance distance magnitude
     * @param variation leading move number and move
     * @param expected expected outcome from the active player's perspective
     * @param coordinate expected first move in UCI notation
     */
    private static void assertProbe(Position position, String header, int distance, String variation,
                                    Syzygy.Wdl expected, String coordinate) {
        var probe = Syzygy.decode(position, "[WDL \"" + header + "\"]\n[DTZ \"" + distance + "\"]\n\n" + variation);
        assertEquals(Syzygy.Status.KNOWN, probe.status());
        assertEquals(expected, probe.wdl().orElseThrow());
        assertEquals(distance, probe.dtz().orElseThrow());
        assertEquals(coordinate, UciMove.format(probe.move().orElseThrow()));
    }
}
