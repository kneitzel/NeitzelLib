package de.neitzel.chessfx;

import static org.junit.jupiter.api.Assertions.*;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.Square;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.notation.UciMove;
import de.neitzel.fx.test.FxFixture;
import de.neitzel.fx.test.FxTest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javafx.event.Event;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Line;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.Test;

/** Checks the real chess control through rendered nodes and emitted move requests. */
@FxTest
final class ChessBoardControlTest {

    /** Creates the test suite. */
    ChessBoardControlTest() {
    }

    /**
     * Mouse and keyboard use the same squares even when the board is reversed.
     *
     * @param fx JavaFX fixture
     * @throws Exception if a scene action fails
     */
    @Test
    void mouseAndKeyboardRequestTheSameMove(FxFixture fx) throws Exception {
        fx.run(() -> {
            var board = showBoard();
            var requests = new ArrayList<Move>();
            board.setOnMoveRequested(requests::add);
            for (BoardOrientation orientation : BoardOrientation.values()) {
                board.setOrientation(orientation);
                click(board, "e2");
                assertTrue(cell(board, "e2").getAccessibleText().contains("selected"));
                click(board, "e4");
                assertEquals(List.of(UciMove.parse("e2e4")), requests);
                requests.clear();

                key(board, KeyCode.HOME);
                for (int file = 0; file < (orientation == BoardOrientation.WHITE ? 4 : 3); file++) {
                    key(board, KeyCode.RIGHT);
                }
                for (int rank = 0; rank < (orientation == BoardOrientation.WHITE ? 1 : 6); rank++) {
                    key(board, KeyCode.UP);
                }
                key(board, KeyCode.ENTER);
                KeyCode direction = orientation == BoardOrientation.WHITE ? KeyCode.UP : KeyCode.DOWN;
                key(board, direction);
                key(board, direction);
                key(board, KeyCode.ENTER);
                assertEquals(List.of(UciMove.parse("e2e4")), requests);
                requests.clear();
            }
            click(board, "e2");
            key(board, KeyCode.ESCAPE);
            assertFalse(cell(board, "e2").getAccessibleText().contains("selected"));
            click(board, "e4");
            click(board, "e2");
            click(board, "e5");
            assertFalse(cell(board, "e2").getAccessibleText().contains("selected"));
            assertTrue(requests.isEmpty());
        });
    }

    /**
     * The promotion choice produces a single move and cancellation produces none.
     *
     * @param fx JavaFX fixture
     * @throws Exception if a scene action fails
     */
    @Test
    void promotionRequestsOnlyTheChosenPiece(FxFixture fx) throws Exception {
        fx.run(() -> {
            var board = showBoard();
            board.setPosition(Fen.parse("7k/P7/8/8/8/8/8/4K3 w - - 0 1"));
            var requests = new ArrayList<Move>();
            board.setOnMoveRequested(requests::add);
            click(board, "a7");
            click(board, "a8");
            key(promotion(), KeyCode.N);
            assertEquals(List.of(UciMove.parse("a7a8n")), requests);
            click(board, "a7");
            click(board, "a8");
            ((Button) promotion().lookupButton(ButtonType.CANCEL)).fire();
            assertEquals(List.of(UciMove.parse("a7a8n")), requests);
            assertFalse(cell(board, "a7").getAccessibleText().contains("selected"));
        });
    }

    /**
     * Renders an updated position and moves annotated overlays with the logical squares.
     *
     * @param fx JavaFX fixture
     * @throws Exception if a scene action fails
     */
    @Test
    void redrawsPiecesAndReanchorsAnnotations(FxFixture fx) throws Exception {
        fx.run(() -> {
            var board = showBoard();
            assertEquals(64, board.lookupAll(".chess-square").size());
            assertEquals("e2, white pawn", cell(board, "e2").getAccessibleText());
            var move = UciMove.parse("e2e4");
            var from = Square.parse("e2");
            var to = Square.parse("e4");
            board.showPosition(ChessRules.play(Position.initial(), move),
                    new BoardMarkings(Optional.of(move), Map.of(to, "pawn advance"),
                            List.of(new BoardMarkings.Arrow(from, to, "plan"))));
            assertTrue(cell(board, "e2").getAccessibleText().startsWith("e2, empty"));
            assertTrue(cell(board, "e4").getAccessibleText().contains("white pawn"));
            assertTrue(cell(board, "e4").getAccessibleText().contains("marked pawn advance"));
            var arrow = (Line) board.lookup(".chess-arrow-shaft");
            assertTrue(arrow.getStartY() > arrow.getEndY());

            board.setOrientation(BoardOrientation.BLACK);
            assertTrue(cell(board, "e4").getAccessibleText().contains("marked pawn advance"));
            arrow = (Line) board.lookup(".chess-arrow-shaft");
            assertTrue(arrow.getStartY() < arrow.getEndY());

            board.setMarkings(new BoardMarkings(Optional.empty(), Map.of(from, "replacement"), List.of()));
            assertNull(board.lookup(".chess-arrow-shaft"));
            assertFalse(cell(board, "e4").getAccessibleText().contains("marked"));
            assertTrue(cell(board, "e2").getAccessibleText().contains("marked replacement"));
            board.setMarkings(BoardMarkings.EMPTY);
            assertFalse(cell(board, "e2").getAccessibleText().contains("marked"));
        });
    }

    /**
     * Opens a laid-out board in a window owned by the test fixture.
     *
     * @return displayed control
     */
    private static ChessBoard showBoard() {
        var board = new ChessBoard();
        board.setEditable(true);
        var root = new StackPane(board);
        var stage = new Stage();
        stage.setScene(new Scene(root, 480, 480));
        stage.show();
        root.applyCss();
        root.layout();
        return board;
    }

    /**
     * Finds the displayed cell using the publicly exposed accessible name.
     *
     * @param board displayed board
     * @param square square notation
     * @return displayed cell
     */
    private static Node cell(ChessBoard board, String square) {
        return board.lookupAll(".chess-square").stream()
                .filter(node -> node.getAccessibleText().startsWith(square + ", ")).findFirst().orElseThrow();
    }

    /**
     * Clicks at the center of the displayed cell through the scene event API.
     *
     * @param board displayed control
     * @param square square notation
     */
    private static void click(ChessBoard board, String square) {
        var cell = cell(board, square);
        var bounds = cell.getBoundsInLocal();
        Point2D point = cell.localToScene(bounds.getCenterX(), bounds.getCenterY());
        for (var type : List.of(MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED)) {
            Event.fireEvent(board, new MouseEvent(type, point.getX(), point.getY(), point.getX(), point.getY(),
                    MouseButton.PRIMARY, 1, false, false, false, false, type == MouseEvent.MOUSE_PRESSED,
                    false, false, false, false, true, new PickResult(board, point.getX(), point.getY())));
        }
    }

    /**
     * Dispatches a keyboard action to a scene node.
     *
     * @param target event target
     * @param code pressed key
     */
    private static void key(Node target, KeyCode code) {
        Event.fireEvent(target, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, false, false));
    }

    /**
     * Finds the displayed promotion dialog.
     *
     * @return live dialog pane
     */
    private static DialogPane promotion() {
        return Window.getWindows().stream().filter(Window::isShowing).map(window -> window.getScene().getRoot())
                .filter(DialogPane.class::isInstance).map(DialogPane.class::cast).findFirst().orElseThrow();
    }
}
