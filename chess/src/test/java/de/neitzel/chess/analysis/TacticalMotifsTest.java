package de.neitzel.chess.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.Square;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.notation.UciMove;

/** Checks replayable evidence and distinguishes geometry from a proven follow-up. */
final class TacticalMotifsTest {

    /** Creates the test suite. */
    TacticalMotifsTest() {
    }

    /** Records a legal defense against an apparent knight fork. */
    @Tag("CHESS-10")
    @Test
    void explainsRefutableForkAsAThreat() {
        var fork = explain("k3q3/8/8/7r/4N3/8/8/K7 w - - 0 1", "e4f6", TacticalMotifs.Kind.FORK);
        assertEquals(TacticalMotifs.Certainty.THREAT, fork.certainty());
        assertEquals(2, fork.variation().size());
        assertTrue(fork.squares().containsAll(List.of(Square.parse("f6"), Square.parse("e8"), Square.parse("h5"))));
    }

    /** Identifies an absolute pin, a king skewer, and a discovered rook attack. */
    @Test
    void findsThePiecesOnBothRays() {
        var pin = explain("4k3/4n3/8/8/8/8/3R4/K7 w - - 0 1", "d2e2", TacticalMotifs.Kind.PIN);
        var skewer = explain("4q3/4k3/8/8/8/8/3R4/K7 w - - 0 1", "d2e2", TacticalMotifs.Kind.SKEWER);
        var discovered = explain("4q2k/8/8/8/4B3/8/8/K3R3 w - - 0 1", "e4d5", TacticalMotifs.Kind.DISCOVERED_ATTACK);
        assertEquals(List.of(Square.parse("e2"), Square.parse("e7"), Square.parse("e8")), pin.squares());
        assertEquals(pin.squares(), skewer.squares());
        assertEquals(List.of(Square.parse("e1"), Square.parse("e4"), Square.parse("e8")), discovered.squares());
    }

    /** Checks all real replies to a quiet mating threat and validates the three-ply witness. */
    @Test
    void confirmsQuietMateThreat() {
        var threat = explain("7k/8/5K2/4Q3/8/8/8/8 w - - 0 1", "e5g5", TacticalMotifs.Kind.MATE_THREAT);
        assertEquals(TacticalMotifs.Certainty.CONFIRMED, threat.certainty());
        assertEquals(List.of("e5g5", "h8h7", "g5g7"), threat.variation().stream().map(UciMove::format).toList());
        assertTrue(TacticalMotifs.explain(Position.initial(), UciMove.parse("e2e4")).isEmpty());
    }

    /**
     * Finds a desired motif and replays all of its evidence through the rules.
     *
     * @param fen starting board
     * @param move candidate to explain
     * @param kind required motif
     * @return matching motif with legal replay
     */
    private static TacticalMotifs.Evidence explain(String fen, String move, TacticalMotifs.Kind kind) {
        Position root = Fen.parse(fen);
        var evidence = TacticalMotifs.explain(root, UciMove.parse(move)).stream()
                .filter(item -> item.kind() == kind).findFirst().orElseThrow();
        Position position = root;
        for (Move witness : evidence.variation()) {
            position = ChessRules.play(position, witness);
        }
        return evidence;
    }
}
