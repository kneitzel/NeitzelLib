package de.neitzel.chess.game;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.Square;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.notation.UciMove;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies automatic endings, draw claims and path-dependent identity. */
class GameTest {

    /** Return of the black kingside knight to its initial square. */
    private static final Move BLACK_RETURN = new Move(new Square(5, 5), new Square(6, 7));

    /** Creates the test instance. */
    GameTest() {
    }

    /** Rejects generated moves bound to a position other than the end of the history. */
    @Test
    void requiresLegalMovesForThePositionBeingAdjudicated() {
        Position root = Position.initial();
        Position child = ChessRules.play(root, UciMove.parse("e2e4"));
        var rootMoves = ChessRules.legalMoveSet(root);
        assertThrows(IllegalArgumentException.class, () -> GameRules.automaticResult(List.of(root, child), rootMoves));
        assertEquals(GameRules.automaticResult(List.of(root)), GameRules.automaticResult(List.of(root), rootMoves));
    }

    /** Keeps the game intact if the next position cannot be adjudicated. */
    @Test
    void preservesGameWhenAutomaticResultCalculationFails() {
        Position start = Fen.parse("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 2147483647");
        Game game = new Game(start);
        Move move = UciMove.parse("e2e4");
        assertEquals(Side.BLACK, ChessRules.play(start, move).sideToMove());
        assertThrows(ArithmeticException.class, () -> game.play(move));
        assertEquals(start, game.position());
        assertEquals(List.of(start), game.positions());
        assertTrue(game.moves().isEmpty());
        assertTrue(game.result().isEmpty());
    }

    /** Differentiates an announced third occurrence from an automatic fifth one. */
    @Tag("CHESS-02")
    @Test
    void distinguishesClaimFromAutomaticRepetition() {
        var claimGame = new Game(Position.initial());
        playKnightCycle(claimGame, true);
        playKnightCycle(claimGame, false);
        assertFalse(claimGame.claimDraw(DrawClaim.THREEFOLD_REPETITION, Optional.empty()));
        assertTrue(claimGame.claimDraw(DrawClaim.THREEFOLD_REPETITION, Optional.of(BLACK_RETURN)));
        assertReason(GameResult.Reason.THREEFOLD_REPETITION, claimGame);
        assertEquals(7, claimGame.moves().size());

        var automaticGame = new Game(Position.initial());
        for (int i = 0; i < 3; i++) {
            playKnightCycle(automaticGame, true);
            assertTrue(automaticGame.result().isEmpty());
        }
        playKnightCycle(automaticGame, true);
        assertReason(GameResult.Reason.FIVEFOLD_REPETITION, automaticGame);
        assertEquals(1, GameRules.occurrences(List.of(automaticGame.position()), automaticGame.position()));
    }

    /** Identifies legal en passant as part of repetition identity and discards an exposed-king capture. */
    @Test
    void comparesOnlyUsableEnPassantRights() {
        Position pinned = Fen.parse("4k3/8/8/r4pPK/8/8/8/8 w - f6 0 2");
        Position pinnedWithout = Fen.parse("4k3/8/8/r4pPK/8/8/8/8 w - - 0 2");
        assertEquals(2, GameRules.occurrences(List.of(pinned, pinnedWithout), pinned));

        Position free = Fen.parse("4k3/8/8/5pP1/8/8/8/4K3 w - f6 0 2");
        Position freeWithout = Fen.parse("4k3/8/8/5pP1/8/8/8/4K3 w - - 0 2");
        assertEquals(1, GameRules.occurrences(List.of(free, freeWithout), free));
    }

    /** Applies the two move-count thresholds while giving checkmate priority. */
    @Test
    void distinguishesMoveCountRulesAndMatePriority() {
        Move wait = new Move(new Square(0, 0), new Square(0, 1));
        var claimGame = new Game(Fen.parse("4k3/8/8/8/8/8/8/R3K3 w - - 99 60"));
        assertTrue(claimGame.claimDraw(DrawClaim.FIFTY_MOVE_RULE, Optional.of(wait)));
        assertEquals(99, claimGame.position().halfmoveClock());
        assertReason(GameResult.Reason.FIFTY_MOVE_RULE, claimGame);

        var limitGame = new Game(Fen.parse("4k3/8/8/8/8/8/8/R3K3 w - - 149 80"));
        limitGame.play(wait);
        assertReason(GameResult.Reason.SEVENTY_FIVE_MOVE_RULE, limitGame);

        var mateGame = new Game(Fen.parse("7k/8/5KQ1/8/8/8/8/8 w - - 149 80"));
        mateGame.play(new Move(new Square(6, 5), new Square(6, 6)));
        assertEquals(150, mateGame.position().halfmoveClock());
        assertReason(GameResult.Reason.CHECKMATE, mateGame);
        assertEquals(Optional.of(Side.WHITE), mateGame.result().orElseThrow().winner());
    }

    /** Detects stalemate and proven dead positions, including a sealed pawn structure. */
    @Test
    void provesDeadPositionsWithoutDeclaringTwoKnightsDead() {
        assertReason(GameResult.Reason.STALEMATE, new Game(Fen.parse("7k/5K2/6Q1/8/8/8/8/8 b - - 0 1")));
        assertReason(GameResult.Reason.DEAD_POSITION, new Game(Fen.parse("4k3/8/8/8/8/8/8/1N2K3 w - - 0 1")));
        assertReason(GameResult.Reason.DEAD_POSITION, new Game(Fen.parse(
                "4k3/8/8/p1p1p1p1/P1P1P1P1/1p1p1p1p/1P1P1P1P/4K3 w - - 0 1")));
        assertTrue(new Game(Fen.parse("4k3/8/8/8/8/8/8/1NN1K3 w - - 0 1")).result().isEmpty());
        assertTrue(new Game(Fen.parse("4k3/8/8/8/8/8/P7/4K3 w - - 0 1")).result().isEmpty());
    }

    /** Records decisive events and draws without mutating the last board. */
    @Test
    void handlesResignationAgreementAndTimeForfeit() {
        var resign = new Game(Position.initial());
        resign.resign(Side.WHITE);
        assertReason(GameResult.Reason.RESIGNATION, resign);
        assertEquals(Optional.of(Side.BLACK), resign.result().orElseThrow().winner());
        assertThrows(IllegalStateException.class, resign::agreeDraw);

        var draw = new Game(Position.initial());
        draw.agreeDraw();
        assertReason(GameResult.Reason.DRAW_AGREEMENT, draw);
        assertEquals(Position.initial(), draw.position());

        var flag = new Game(Fen.parse("4k3/8/8/8/8/8/8/R3K3 w - - 0 1"));
        flag.flagFell(Side.WHITE);
        assertReason(GameResult.Reason.TIME_FORFEIT_DRAW, flag);

        var winOnTime = new Game(Position.initial());
        winOnTime.flagFell(Side.BLACK);
        assertReason(GameResult.Reason.TIME_FORFEIT, winOnTime);
        assertEquals(Optional.of(Side.WHITE), winOnTime.result().orElseThrow().winner());
    }

    /**
     * Plays three or four half-moves of the opening knight repetition.
     *
     * @param game game at the standard starting arrangement
     * @param finish whether the final knight returns
     */
    private static void playKnightCycle(Game game, boolean finish) {
        game.play(new Move(new Square(6, 0), new Square(5, 2)));
        game.play(new Move(new Square(6, 7), new Square(5, 5)));
        game.play(new Move(new Square(5, 2), new Square(6, 0)));
        if (finish) {
            game.play(BLACK_RETURN);
        }
    }

    /**
     * Checks the recorded reason of a finished game.
     *
     * @param reason expected termination reason
     * @param game finished game to inspect
     */
    private static void assertReason(GameResult.Reason reason, Game game) {
        assertEquals(reason, game.result().orElseThrow().reason());
    }
}
