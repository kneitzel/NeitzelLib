package de.neitzel.chess.opening;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.notation.San;
import de.neitzel.chess.opening.Repertoire.Choice;
import de.neitzel.chess.opening.Repertoire.Kind;
import de.neitzel.chess.opening.Repertoire.Plan;
import de.neitzel.chess.opening.Repertoire.Route;
import org.junit.jupiter.api.Test;

/** Executable examples for docs/modules/chess/repertoire.md. */
final class RepertoireTest {
    /** Creates the fixture. */
    RepertoireTest() {}

    /**
     * Replays SAN from the initial position.
     * @param line space-separated moves
     * @return route annotated with its own line
     */
    private static Route route(String line) {
        var p = Position.initial();
        var moves = new ArrayList<Move>();
        for (String token : line.split(" ")) {
            var move = San.parse(p, token);
            moves.add(move);
            p = ChessRules.play(p, move);
        }
        return new Route(Position.initial(), moves, line);
    }

    /** Three paths share one black decision without mixing their annotations. */
    @Test
    void transposes() {
        var first = route("e4 e5 Nf3 Nc6 Bc4 Bc5 c3 Nf6 d3");
        var second = route("e4 e5 Nf3 Nc6 Bc4 Nf6 d3 Bc5 c3");
        var third = route("e4 e5 Nf3 Nc6 Bc4 Bc5 d3 Nf6 c3");
        var p = first.end();
        var move = San.parse(p, "d6");
        var reply = San.parse(ChessRules.play(p, move), "O-O");
        var plan = new Plan(List.of(first, second), "Complete development",
                List.of(new Choice(move, "Support e5", List.of(reply)),
                        new Choice(San.parse(p, "O-O"), "Castle", List.of())));
        var repertoire = new Repertoire(List.of(plan));
        assertFalse(repertoire.find(first).orElseThrow().transposed());
        var match = repertoire.find(second).orElseThrow();
        assertSame(plan, match.plan());
        assertTrue(match.transposed());
        assertEquals(second.comment(), match.comment());
        assertEquals("", repertoire.find(third).orElseThrow().comment());
        assertEquals(Kind.MAIN, plan.assess(move).kind());
        assertEquals(Kind.ALTERNATIVE, plan.assess(San.parse(p, "O-O")).kind());
        assertEquals(Kind.UNREVIEWED, plan.assess(San.parse(p, "a6")).kind());
        assertTrue(repertoire.find(route("e4")).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> new Repertoire(List.of(plan, plan)));
        assertThrows(IllegalArgumentException.class, () ->
                new Plan(List.of(first, route("d4")), plan.goal(), plan.choices()));
        assertThrows(IllegalArgumentException.class, () ->
                new Plan(List.of(first), plan.goal(), List.of(new Choice(move, "Wrong side", List.of(move)))));
    }

    /** A possible trap is distinct from an unavoidable checkmate in one after the move. */
    @Test
    void requiresEvidence() {
        var path = route("f3 e5");
        var p = path.end();
        var plan = new Plan(List.of(path), "King safety",
                List.of(new Choice(San.parse(p, "e4"), "Open a flight square", List.of())));
        var move = San.parse(p, "g4");
        var result = plan.assess(move);
        assertEquals(Kind.ERROR, result.kind());
        assertEquals("Qh4#", San.format(ChessRules.play(p, move), result.refutation().orElseThrow()));
        assertTrue(plan.assess(San.parse(p, "d3")).refutation().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> plan.assess(path.moves().getFirst()));
    }
}
