package de.neitzel.chess.endgame;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.game.Game;
import de.neitzel.chess.game.GameResult;
import de.neitzel.chess.game.GameRules;
import de.neitzel.chess.Position;
import de.neitzel.chess.notation.UciMove;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Replays mating plans through the independent normal move and adjudication paths. */
class ElementaryMateTest {

    /** Creates the test instance. */
    ElementaryMateTest() {
    }

    /**
     * Verifies legal forced distances and mate through several arrangements.
     *
     * @param fen endgame starting snapshot
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "7k/8/8/8/8/8/8/R3K3 w - - 0 1",
            "8/8/8/8/4k3/8/8/2Q4K w - - 0 1",
            "r3k3/8/8/8/8/8/8/7K b - - 0 1",
            "8/8/8/3k4/8/8/q7/7K b - - 0 1"
    })
    void deliversMateAgainstTheLongestDefense(String fen) {
        Position start = Fen.parse(fen);
        var plan = ElementaryMate.plan(start).orElseThrow();
        assertTrue(plan.distance() > 0 && plan.distance() < 100);
        assertEquals(plan.distance(), plan.steps().size());
        var game = new Game(start);
        int expected = plan.distance();
        for (var step : plan.steps()) {
            assertEquals(--expected, step.remaining());
            game.play(step.move());
        }
        var result = game.result().orElseThrow();
        assertEquals(GameResult.Reason.CHECKMATE, result.reason());
        assertEquals(plan.winner(), result.winner().orElseThrow());
        assertEquals(ElementaryMate.Reason.MATE, plan.steps().getLast().reason());
    }

    /** Rejects a hanging extra piece, stale position and a mate outside the claim allowance. */
    @Test
    void separatesDrawsFromMatingPlans() {
        Position hanging = Fen.parse("7k/6R1/8/8/8/8/8/4K3 b - - 0 1");
        assertTrue(ChessRules.isLegal(hanging, UciMove.parse("h8g7")));
        assertTrue(ElementaryMate.plan(hanging).isEmpty());

        Position stale = Fen.parse("7k/5K2/6Q1/8/8/8/8/8 b - - 0 1");
        assertEquals(GameResult.Reason.STALEMATE, GameRules.automaticResult(List.of(stale)).orElseThrow().reason());
        assertTrue(ElementaryMate.plan(stale).isEmpty());
        assertTrue(ElementaryMate.plan(Fen.parse("7k/8/8/8/8/8/8/R3K3 w - - 99 60")).isEmpty());
    }
}
