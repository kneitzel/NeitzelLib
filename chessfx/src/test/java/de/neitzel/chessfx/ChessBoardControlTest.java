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
import javafx.event.EventType;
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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Checks the real chess control through rendered nodes and emitted move requests. */
@FxTest
final class ChessBoardControlTest {

    /** Creates the test suite. */
    ChessBoardControlTest() {
    }

    /**
     * Drawing is independent of play and engine evidence, even while reviewing.
     *
     * @param fx application thread fixture
     * @throws Exception if the scene action fails
     */
    @Tag("BOARD-04")
    @Test
    void personalMarksStaySeparateFromEngineHints(FxFixture fx) throws Exception {
        fx.run(() -> {
            var board = showBoard();
            board.setEditable(false);
            board.drawingEnabledProperty().set(true);
            board.setOnMoveRequested(move -> fail("Drawing requested a move"));
            var hint = new BoardMarkings(Optional.empty(), Map.of(Square.parse("e4"), "target"),
                    List.of(new BoardMarkings.Arrow(Square.parse("e2"), Square.parse("e4"), "engine")));
            board.setMarkings(hint);
            for (BoardOrientation orientation : BoardOrientation.values()) {
                board.setOrientation(orientation);
                secondary(board, MouseEvent.MOUSE_PRESSED, "e4");
                secondary(board, MouseEvent.MOUSE_RELEASED, "e4");
                secondary(board, MouseEvent.MOUSE_PRESSED, "e2");
                secondary(board, MouseEvent.MOUSE_RELEASED, "e4");
                board.applyCss();
                assertTrue(cell(board, "e4").getAccessibleText().contains("personal ring"));
                assertTrue(board.getAccessibleText().contains("personal arrow e2 to e4"));
                assertEquals(2, board.lookupAll(".chess-arrow-shaft").size());
                var shaft = (Line) board.lookup(".chess-sketch .chess-arrow-shaft");
                assertFalse(shaft.getStrokeDashArray().isEmpty());
                assertEquals(orientation == BoardOrientation.WHITE, shaft.getStartY() > shaft.getEndY());
                key(board, KeyCode.DELETE);
                assertEquals(BoardMarkings.EMPTY, board.drawingsProperty().get());
                assertEquals(hint, board.getMarkings());
                key(board, KeyCode.HOME);
                key(board, KeyCode.M);
                key(board, KeyCode.A);
                key(board, KeyCode.UP);
                key(board, KeyCode.A);
                var arrow = board.drawingsProperty().get().arrows().getFirst();
                assertEquals(orientation.squareAt(0, 7), arrow.from());
                assertEquals(orientation.squareAt(0, 6), arrow.to());
                board.setOrientation(orientation == BoardOrientation.WHITE ? BoardOrientation.BLACK : BoardOrientation.WHITE);
                assertTrue(cell(board, arrow.from().notation()).getAccessibleText().contains("personal ring"));
                board.clearDrawings();
            }
            secondary(board, MouseEvent.MOUSE_PRESSED, "e2");
            key(board, KeyCode.ESCAPE);
            secondary(board, MouseEvent.MOUSE_RELEASED, "e4");
            assertEquals(BoardMarkings.EMPTY, board.drawingsProperty().get());
            key(board, KeyCode.M);
            board.setPosition(ChessRules.play(board.getPosition(), UciMove.parse("e2e4")));
            assertEquals(BoardMarkings.EMPTY, board.drawingsProperty().get());
        });
    }

    /**
     * A reduced motion drag still requests a legal move without moving the artwork.
     *
     * @param fx application thread fixture
     * @throws Exception if the scene action fails
     */
    @Test
    void reducedMotionKeepsDropTargets(FxFixture fx) throws Exception {
        fx.run(() -> {
            var board = showBoard();
            var requests = new ArrayList<Move>();
            board.setOnMoveRequested(requests::add);
            board.reducedMotionProperty().set(true);
            drag(board, "e2", "e4");
            assertNull(board.lookup(".chess-drag-preview"));
            assertTrue(cell(board, "e4").getAccessibleText().contains("legal destination"));
            pointer(board, MouseEvent.MOUSE_RELEASED, center(board, "e4"));
            assertEquals(List.of(UciMove.parse("e2e4")), requests);
        });
    }

    /**
     * Sends one endpoint of a personal drawing.
     *
     * @param board displayed control
     * @param phase secondary press or release
     * @param square logical square name
     */
    private static void secondary(ChessBoard board, EventType<MouseEvent> phase, String square) {
        var point = center(board, square);
        Event.fireEvent(board, new MouseEvent(phase, point.getX(), point.getY(), point.getX(), point.getY(),
                MouseButton.SECONDARY, 1, false, false, false, false, false, false,
                phase == MouseEvent.MOUSE_PRESSED, false, false, true, new PickResult(board, point.getX(), point.getY())));
    }

    /**
     * Mouse and keyboard use the same squares even when the board is reversed.
     *
     * @param fx JavaFX fixture
     * @throws Exception if a scene action fails
     */
    @Tag("BOARD-02")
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
     * Verifies the pointer center, legal cues and accessible labels in transformed boards.
     *
     * @param fx JavaFX fixture
     * @throws Exception if a scene action fails
     */
    @Test
    void dragFollowsPointerAtEitherOrientation(FxFixture fx) throws Exception {
        fx.run(() -> {
            var board = showBoard();
            var requests = new ArrayList<Move>();
            board.setOnMoveRequested(requests::add);
            var position = board.getPosition();
            for (BoardOrientation orientation : BoardOrientation.values()) {
                board.setOrientation(orientation);
                board.setScaleX(0.75);
                board.setScaleY(0.75);
                board.setTranslateX(12);
                drag(board, "e2", "e3");
                var preview = (ChessPieceGraphic) board.lookup(".chess-drag-preview");
                assertNotNull(preview);
                assertTrue(preview.isMouseTransparent());
                assertEquals("e2, white pawn, selected, dragging", cell(board, "e2").getAccessibleText());
                assertEquals("e4, empty, legal destination", cell(board, "e4").getAccessibleText());
                assertEquals(2, board.lookupAll(".chess-destination").stream().filter(Node::isVisible).count());
                var point = center(board, "e4").add(6, -4);
                pointer(board, MouseEvent.MOUSE_DRAGGED, point);
                assertSame(preview, board.lookup(".chess-drag-preview"));
                assertEquals(60, preview.getWidth(), 0.01);
                var actual = preview.localToScene(preview.getWidth() / 2, preview.getHeight() / 2);
                assertEquals(0, actual.distance(point), 0.01);
                assertSame(position, board.getPosition());
                assertTrue(requests.isEmpty());
                pointer(board, MouseEvent.MOUSE_RELEASED, point);
                assertEquals(List.of(UciMove.parse("e2e4")), requests);
                assertSame(position, board.getPosition());
                assertNull(board.lookup(".chess-drag-preview"));
                assertEquals("e2, white pawn", cell(board, "e2").getAccessibleText());
                requests.clear();
            }
        });
    }

    /**
     * A stale release after cancellation must never play the original legal move.
     *
     * @param fx JavaFX fixture
     * @throws Exception if a scene action fails
     */
    @Test
    void cancellationDiscardsThePress(FxFixture fx) throws Exception {
        fx.run(() -> {
            var board = showBoard();
            var requests = new ArrayList<Move>();
            board.setOnMoveRequested(requests::add);
            var initial = board.getPosition();
            for (Runnable cancel : List.<Runnable>of(
                    () -> key(board, KeyCode.ESCAPE),
                    () -> board.getScene().getRoot().requestFocus(),
                    () -> board.setEditable(false),
                    () -> board.setDisable(true),
                    () -> board.setOrientation(BoardOrientation.BLACK),
                    () -> board.setPosition(ChessRules.play(initial, UciMove.parse("d2d4"))))) {
                drag(board, "e2", "e4");
                assertNotNull(board.lookup(".chess-drag-preview"));
                cancel.run();
                assertNull(board.lookup(".chess-drag-preview"));
                board.setDisable(false);
                board.setEditable(true);
                board.setOrientation(BoardOrientation.WHITE);
                var current = board.getPosition();
                pointer(board, MouseEvent.MOUSE_RELEASED, center(board, "e4"));
                assertSame(current, board.getPosition());
                assertEquals("e2, white pawn", cell(board, "e2").getAccessibleText());
                assertTrue(requests.isEmpty());
                board.setPosition(initial);
            }
        });
    }

    /**
     * Empty squares, opponents, illegal endpoints and the surrounding margin cannot play a move.
     *
     * @param fx JavaFX fixture
     * @throws Exception if a scene action fails
     */
    @Test
    void rejectsInvalidDragsAndRestoresKeyboardInput(FxFixture fx) throws Exception {
        fx.run(() -> {
            var board = showBoard();
            var requests = new ArrayList<Move>();
            board.setOnMoveRequested(requests::add);
            board.resize(480, 320);
            board.layout();
            for (String from : List.of("e3", "e7", "a1")) {
                drag(board, from, "e4");
                assertNull(board.lookup(".chess-drag-preview"));
                pointer(board, MouseEvent.MOUSE_RELEASED, center(board, "e4"));
            }
            for (var point : List.of(center(board, "e5"), center(board, "e2"),
                    board.localToScene(10, 160), board.localToScene(-20, 200))) {
                drag(board, "e2", "e4");
                pointer(board, MouseEvent.MOUSE_DRAGGED, point);
                assertEquals(40, ((ChessPieceGraphic) board.lookup(".chess-drag-preview")).getWidth(), 0.01);
                pointer(board, MouseEvent.MOUSE_RELEASED, point);
                assertNull(board.lookup(".chess-drag-preview"));
                assertEquals("e2, white pawn", cell(board, "e2").getAccessibleText());
            }
            assertTrue(requests.isEmpty());
            key(board, KeyCode.SPACE);
            key(board, KeyCode.UP);
            key(board, KeyCode.ENTER);
            assertEquals(List.of(UciMove.parse("e2e3")), requests);
        });
    }

    /**
     * The preview vanishes before the promotion dialog and only the chosen move is sent.
     *
     * @param fx JavaFX fixture
     * @throws Exception if a scene action fails
     */
    @Tag("BOARD-03")
    @Test
    void draggedPromotionWaitsForChoice(FxFixture fx) throws Exception {
        fx.run(() -> {
            var board = showBoard();
            var position = Fen.parse("7k/P7/8/8/8/8/8/4K3 w - - 0 1");
            board.setPosition(position);
            var requests = new ArrayList<Move>();
            board.setOnMoveRequested(requests::add);
            for (var choice : List.of(KeyCode.ESCAPE, KeyCode.N)) {
                drag(board, "a7", "a8");
                pointer(board, MouseEvent.MOUSE_RELEASED, center(board, "a8"));
                assertNull(board.lookup(".chess-drag-preview"));
                assertTrue(requests.isEmpty());
                key(promotion(), choice);
                pointer(board, MouseEvent.MOUSE_RELEASED, center(board, "a8"));
            }
            assertSame(position, board.getPosition());
            assertEquals(List.of(UciMove.parse("a7a8n")), requests);
        });
    }

    /**
     * The promotion choice produces a single move and cancellation produces none.
     *
     * @param fx JavaFX fixture
     * @throws Exception if a scene action fails
     */
    @Tag("BOARD-03")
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
        var point = center(board, square);
        pointer(board, MouseEvent.MOUSE_PRESSED, point);
        pointer(board, MouseEvent.MOUSE_RELEASED, point);
    }

    /**
     * Starts a primary drag without releasing the pointer.
     *
     * @param board displayed control
     * @param from logical source
     * @param to logical hover square
     */
    private static void drag(ChessBoard board, String from, String to) {
        pointer(board, MouseEvent.MOUSE_PRESSED, center(board, from));
        pointer(board, MouseEvent.MOUSE_DRAGGED, center(board, to));
    }

    /**
     * Locates the center of the actual rendered square.
     *
     * @param board displayed control
     * @param square square notation
     * @return center in scene coordinates
     */
    private static Point2D center(ChessBoard board, String square) {
        var cell = cell(board, square);
        var bounds = cell.getLayoutBounds();
        return cell.localToScene(bounds.getCenterX(), bounds.getCenterY());
    }

    /**
     * Dispatches one pointer event through the rendered scene.
     *
     * @param board displayed control
     * @param type pointer phase
     * @param point pointer in scene units
     */
    private static void pointer(ChessBoard board, EventType<MouseEvent> type, Point2D point) {
        Event.fireEvent(board, new MouseEvent(type, point.getX(), point.getY(), point.getX(), point.getY(),
                MouseButton.PRIMARY, 1, false, false, false, false, type != MouseEvent.MOUSE_RELEASED,
                false, false, false, false, type != MouseEvent.MOUSE_DRAGGED,
                new PickResult(board, point.getX(), point.getY())));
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
