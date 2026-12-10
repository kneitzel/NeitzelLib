package de.neitzel.chessfx;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.imageio.ImageIO;

import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.Square;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.notation.UciMove;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.event.EventType;
import javafx.geometry.Point3D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.DialogPane;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Line;
import javafx.stage.Stage;

/** Standalone board example and optional display smoke test. */
public final class ChessBoardDemo {

    /** Entry-point class only. */
    private ChessBoardDemo() {
    }

    /**
     * Opens a live board or performs a display smoke test.
     *
     * @param arguments optionally --verify followed by an optional image output path
     */
    public static void main(String[] arguments) {
        Application.launch(Window.class, arguments);
    }

    /** Executable display example for a single reusable control. */
    public static final class Window extends Application {

        /** Required public JavaFX entry constructor. */
        public Window() {
        }

        /**
         * Shows a board in a rectangular scene with the default stylesheet.
         *
         * @param stage JavaFX stage
         * @throws IOException if a requested snapshot cannot be written
         */
        @Override
        public void start(Stage stage) throws IOException {
            var board = new ChessBoard();
            var root = new StackPane(board);
            root.setStyle("-fx-background-color: #efebe1; -fx-padding: 16;");
            stage.setTitle("ChessBoard demo");
            stage.setScene(new Scene(root, 640, 480));
            stage.show();
            if (getParameters().getRaw().contains("--verify")) {
                root.applyCss();
                root.layout();
                verify(board);
                verifyInput(board);
                verifyMarkings(board);
                root.requestLayout();
                root.layout();
                if (getParameters().getRaw().size() == 2) {
                    snapshot(board, Path.of(getParameters().getRaw().get(1)));
                }
                Platform.exit();
            }
        }

        /**
         * Tests actual applied CSS, layout and coordinate updates.
         *
         * @param board live styled control
         */
        private static void verify(ChessBoard board) {
            var squares = board.lookupAll(".chess-square");
            if (squares.size() != 64 || board.lookupAll(".piece-shape").isEmpty()
                    || board.lookupAll(".chess-coordinate").size() != 16) {
                throw new AssertionError("The live board did not create its pieces and coordinates");
            }
            var corner = squares.stream().filter(cell -> cell.getAccessibleText().startsWith("a8,")).findFirst()
                    .orElseThrow();
            var bounds = corner.getBoundsInParent();
            if (bounds.getWidth() != bounds.getHeight()) {
                throw new AssertionError("Expected square cells in a rectangular window");
            }
            double x = bounds.getMinX() + bounds.getWidth() / 2;
            double y = bounds.getMinY() + bounds.getHeight() / 2;
            if (!board.squareAt(x, y).orElseThrow().notation().equals("a8")) {
                throw new AssertionError("White orientation hit test failed");
            }
            board.setOrientation(BoardOrientation.BLACK);
            if (!corner.getAccessibleText().startsWith("h1,")
                    || !board.squareAt(x, y).orElseThrow().notation().equals("h1")) {
                throw new AssertionError("Black orientation hit test failed");
            }
            board.setOrientation(BoardOrientation.WHITE);
        }

        /**
         * Exercises click, drag, keyboard, rotated input, locking and promotion in the live skin.
         *
         * @param board live styled control
         */
        private static void verifyInput(ChessBoard board) {
            var moves = new ArrayList<Move>();
            board.setOnMoveRequested(moves::add);
            board.setEditable(true);
            click(board, "e2");
            click(board, "e5");
            requireMoves(moves);
            click(board, "e2");
            click(board, "e4");
            requireMoves(moves, "e2e4");
            board.setOrientation(BoardOrientation.BLACK);
            pointer(board, "g1", MouseEvent.MOUSE_PRESSED);
            pointer(board, "f3", MouseEvent.MOUSE_RELEASED);
            requireMoves(moves, "e2e4", "g1f3");
            board.setEditable(false);
            click(board, "e2");
            click(board, "e4");
            pointer(board, "g1", MouseEvent.MOUSE_PRESSED);
            pointer(board, "f3", MouseEvent.MOUSE_RELEASED);
            key(board, KeyCode.HOME);
            key(board, KeyCode.SPACE);
            requireMoves(moves, "e2e4", "g1f3");

            Position promotion = Fen.parse("7k/P7/8/8/8/8/8/4K3 w - - 0 1");
            board.setPosition(promotion);
            board.setOrientation(BoardOrientation.WHITE);
            board.setEditable(true);
            openPromotion(board);
            key(promotionPane(), KeyCode.ESCAPE);
            requireMoves(moves, "e2e4", "g1f3");
            openPromotion(board);
            key(promotionPane(), KeyCode.N);
            requireMoves(moves, "e2e4", "g1f3", "a7a8n");
            if (!board.getPosition().equals(promotion)) {
                throw new AssertionError("A move request changed the published snapshot");
            }
            board.setEditable(false);
            board.setPosition(Position.initial());
        }

        /**
         * Opens the promotion dialog using only keyboard gestures.
         *
         * @param board live board displaying a white pawn at a7
         */
        private static void openPromotion(ChessBoard board) {
            key(board, KeyCode.HOME);
            for (int step = 0; step < 6; step++) {
                key(board, KeyCode.UP);
            }
            key(board, KeyCode.SPACE);
            key(board, KeyCode.UP);
            key(board, KeyCode.ENTER);
        }

        /**
         * Locates the showing promotion dialog.
         *
         * @return dialog pane accepting keyboard input
         */
        private static DialogPane promotionPane() {
            return javafx.stage.Window.getWindows().stream().filter(window -> window.isShowing())
                    .map(window -> window.getScene().getRoot())
                    .filter(DialogPane.class::isInstance).map(DialogPane.class::cast).findFirst().orElseThrow();
        }

        /**
         * Fires a key press at the board or a promotion dialog.
         *
         * @param target JavaFX keyboard target
         * @param code requested key
         */
        private static void key(Node target, KeyCode code) {
            Event.fireEvent(target, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, false, false));
        }

        /**
         * Clicks a logical square via its current rendered cell.
         *
         * @param board live board
         * @param square algebraic coordinate
         */
        private static void click(ChessBoard board, String square) {
            pointer(board, square, MouseEvent.MOUSE_PRESSED);
            pointer(board, square, MouseEvent.MOUSE_RELEASED);
        }

        /**
         * Fires a mouse event from the displayed cell in the current orientation.
         *
         * @param board live board
         * @param square algebraic coordinate
         * @param type press or release
         */
        private static void pointer(ChessBoard board, String square, EventType<MouseEvent> type) {
            Node cell = board.lookupAll(".chess-square").stream()
                    .filter(node -> node.getAccessibleText().startsWith(square + ",")).findFirst().orElseThrow();
            var bounds = cell.getBoundsInLocal();
            double x = (bounds.getMinX() + bounds.getMaxX()) / 2;
            double y = (bounds.getMinY() + bounds.getMaxY()) / 2;
            var point = cell.localToScene(x, y);
            Event.fireEvent(cell, new MouseEvent(type, point.getX(), point.getY(), point.getX(), point.getY(),
                    MouseButton.PRIMARY, 1, false, false, false, false, type == MouseEvent.MOUSE_PRESSED,
                    false, false, false, false, false, new PickResult(cell, new Point3D(x, y, 0), 0)));
        }

        /**
         * Checks the exact sequence of committed requests seen by the application.
         *
         * @param actual callback moves
         * @param expected expected coordinates
         */
        private static void requireMoves(List<Move> actual, String... expected) {
            if (!actual.stream().map(UciMove::format).toList().equals(List.of(expected))) {
                throw new AssertionError("Unexpected move requests: " + actual);
            }
        }

        /**
         * Checks simultaneous rule and analysis overlays, including reorientation and a same-position node change.
         *
         * @param board live styled control
         */
        private static void verifyMarkings(ChessBoard board) {
            Position check = Fen.parse("4k3/8/8/8/8/8/4R3/K7 b - - 0 1");
            var marked = new BoardMarkings(Optional.of(UciMove.parse("e1e2")),
                    Map.of(Square.parse("e7"), "approach square"),
                    List.of(new BoardMarkings.Arrow(Square.parse("e2"), Square.parse("e7"), "rook approach")));
            board.showPosition(check, marked);
            board.applyCss();
            board.layout();
            requireVisible(board, ".chess-in-check", 1);
            requireVisible(board, ".chess-last-move", 2);
            requireVisible(board, ".chess-marked", 1);
            if (!board.getAccessibleText().contains("e2 to e7, rook approach")
                    || board.lookupAll(".chess-square").stream().noneMatch(node ->
                            node.getAccessibleText().equals("e8, black king, king in check"))) {
                throw new AssertionError("Expected a text alternative for the marks");
            }
            Line shaft = (Line) board.lookup(".chess-arrow-shaft");
            double originalLength = Math.abs(shaft.getStartY() - shaft.getEndY());
            if (shaft.getStartY() <= shaft.getEndY()) {
                throw new AssertionError("Invalid white arrow direction");
            }
            board.setOrientation(BoardOrientation.BLACK);
            board.resize(320, 220);
            board.applyCss();
            board.layout();
            shaft = (Line) board.lookup(".chess-arrow-shaft");
            if (shaft.getStartY() >= shaft.getEndY() || shaft.getEndY() - shaft.getStartY() >= originalLength) {
                throw new AssertionError("Arrow did not follow orientation and new cell size");
            }
            board.showPosition(check, BoardMarkings.EMPTY);
            requireVisible(board, ".chess-arrow-shaft", 0);
            requireVisible(board, ".chess-marked", 0);
            requireVisible(board, ".chess-in-check", 1);
            board.setPosition(Position.initial());
            board.setOrientation(BoardOrientation.WHITE);
        }

        /**
         * Checks the count of visible nodes for one overlay class.
         *
         * @param board live control
         * @param style selector for the overlay
         * @param expected expected count
         */
        private static void requireVisible(ChessBoard board, String style, long expected) {
            long count = board.lookupAll(style).stream().filter(Node::isVisible).count();
            if (expected != count) {
                throw new AssertionError("Expected " + expected + " visible nodes for " + style + ", found " + count);
            }
        }

        /**
         * Writes an optional board snapshot for visual inspection.
         *
         * @param board live board
         * @param output PNG path
         * @throws IOException if writing fails
         */
        private static void snapshot(ChessBoard board, Path output) throws IOException {
            var source = board.snapshot(null, null);
            int width = (int) source.getWidth();
            int height = (int) source.getHeight();
            var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    image.setRGB(x, y, source.getPixelReader().getArgb(x, y));
                }
            }
            ImageIO.write(image, "png", output.toFile());
        }
    }
}
