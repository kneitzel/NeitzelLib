package de.neitzel.chess.analysis;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.notation.UciMove;
import org.junit.jupiter.api.Test;

/** Checks the example in docs/modules/chess/training-goals.md. */
final class TrainingGoalsTest {
    /** Creates the fixture. */
    TrainingGoalsTest() {}

    /** One legal prefix creates exactly two immediate mates. */
    @Test
    void multipleSolutions() {
        var before = Fen.parse("6k1/8/6K1/5Q2/8/8/8/8 b - - 0 1");
        var prefix = List.of(UciMove.parse("g8h8"));
        var question = TrainingGoals.replay(before, prefix);
        assertEquals(List.of("f5c8", "f5f8"),
                TrainingGoals.mates(question).stream().map(UciMove::format).sorted().toList());
        assertThrows(IllegalArgumentException.class, () -> TrainingGoals.replay(question, prefix));
        assertTrue(TrainingGoals.mates(Fen.parse("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1")).isEmpty());
    }
}
