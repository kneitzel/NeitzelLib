package de.neitzel.chessfx;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.Square;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;

/** Converts mouse and keyboard gestures into a legal move request. */
final class ChessBoardInput {

    /** Control owning the displayed snapshot and receiving input events. */
    private final ChessBoard board;
    /** Cursor in logical square coordinates. */
    private Square focus = Square.parse("a1");
    /** Selected origin or null before a selection. */
    private Square selected;
    /** Source of the current primary-button press, if it started on the board. */
    private Square pressed;
    /** Secondary pointer press or first keyboard arrow endpoint. */
    private Square anchor;
    /** Whether the unfinished arrow was started with the keyboard. */
    private boolean keyboardArrow;
    /** Pointer in board coordinates, independent of the less frequent square changes. */
    private final ReadOnlyObjectWrapper<Drag> pointer = new ReadOnlyObjectWrapper<>();
    /** All legal moves from the selected origin. */
    private List<Move> choices = List.of();
    /** A currently visible promotion dialog, if any. */
    private PromotionDialog promotion;
    /** Overlay and accessibility state observed by the skin. */
    private final ReadOnlyObjectWrapper<Decoration> decoration =
            new ReadOnlyObjectWrapper<>(new Decoration(null, null, Set.of(), false, null));

    /**
     * Installs one set of input handlers on the control.
     *
     * @param board owning control
     */
    ChessBoardInput(ChessBoard board) {
        this.board = board;
        board.addEventHandler(MouseEvent.MOUSE_PRESSED, this::press);
        board.addEventHandler(MouseEvent.MOUSE_DRAGGED, this::drag);
        board.addEventHandler(MouseEvent.MOUSE_RELEASED, this::release);
        board.addEventHandler(KeyEvent.KEY_PRESSED, this::key);
        board.positionProperty().addListener(observable -> clear());
        board.editableProperty().addListener(observable -> clear());
        board.disabledProperty().addListener(observable -> clear());
        board.orientationProperty().addListener(observable -> clear());
        board.sceneProperty().addListener(observable -> clear());
        board.drawingEnabledProperty().addListener(observable -> clear());
        board.reducedMotionProperty().addListener(observable -> clear());
        board.focusedProperty().addListener(observable -> {
            if (!board.isFocused()) {
                cancelDrawing();
            }
            if (!board.isFocused() && pressed != null) {
                clear();
            } else {
                publish();
            }
        });
    }

    /**
     * Returns the decoration state shared with the skin.
     *
     * @return observable view of the current decoration snapshot
     */
    ReadOnlyObjectProperty<Decoration> visuals() {
        return decoration.getReadOnlyProperty();
    }

    /**
     * Remembers the pressed source and transfers focus to the board.
     *
     * @param event pointer press
     */
    private void press(MouseEvent event) {
        if (drawing() && event.getButton() == MouseButton.SECONDARY && pressed == null) {
            clear();
            anchor = board.squareAt(event.getX(), event.getY()).orElse(null);
            if (anchor != null) {
                focus = anchor;
                board.requestFocus();
                publish();
                event.consume();
            }
            return;
        }
        if (enabled() && promotion == null && event.getButton() == MouseButton.PRIMARY) {
            cancelDrawing();
            pressed = board.squareAt(event.getX(), event.getY()).orElse(null);
            if (pressed != null) {
                focus = pressed;
                board.requestFocus();
                publish();
                event.consume();
            }
        }
    }

    /**
     * Exposes the local center of the floating piece to the skin.
     *
     * @return pointer position in board units, null outside a legal drag
     */
    ReadOnlyObjectProperty<Drag> dragPreview() {
        return pointer.getReadOnlyProperty();
    }

    /**
     * Starts a preview only after the platform's click tolerance is exceeded.
     *
     * @param event pointer movement while the primary button is down
     */
    private void drag(MouseEvent event) {
        if (pressed == null || !event.isPrimaryButtonDown() || !enabled()) {
            return;
        }
        event.consume();
        boolean starting = pointer.get() == null;
        if (starting) {
            if (event.isStillSincePress()) {
                return;
            }
            select(pressed);
            if (selected == null) {
                clear();
                return;
            }
        }
        pointer.set(new Drag(pressed, event.getX(), event.getY()));
        Square target = board.squareAt(event.getX(), event.getY()).orElse(pressed);
        if (starting || !focus.equals(target)) {
            focus = target;
            publish();
        }
    }

    /**
     * Ends the preview before any dialog or callback can change the position.
     *
     * @param event pointer release
     */
    private void release(MouseEvent event) {
        if (event.getButton() == MouseButton.SECONDARY && drawing() && anchor != null && !keyboardArrow) {
            Square origin = anchor;
            cancelDrawing();
            board.squareAt(event.getX(), event.getY()).ifPresent(target -> board.draw(origin, target));
            event.consume();
            return;
        }
        if (!enabled() || event.getButton() != MouseButton.PRIMARY || pressed == null) {
            return;
        }
        event.consume();
        Square from = pressed;
        pressed = null;
        boolean dragged = pointer.get() != null;
        pointer.set(null);
        Square target = board.squareAt(event.getX(), event.getY()).orElse(null);
        if (target == null) {
            focus = from;
            clear();
            return;
        }
        focus = target;
        if (!dragged && target.equals(from)) {
            activate(target);
        } else {
            if (!dragged) {
                select(from);
            }
            if (!requestDestination(target)) {
                focus = from;
                clear();
                return;
            }
        }
        publish();
    }

    /**
     * Routes keyboard movement in screen coordinates and activates a model square.
     *
     * @param event key press
     */
    private void key(KeyEvent event) {
        if ((!enabled() && !drawing()) || promotion != null || event.isShortcutDown() || event.isAltDown()) {
            return;
        }
        if (pressed != null && event.getCode() != KeyCode.ESCAPE) {
            return;
        }
        switch (event.getCode()) {
            case LEFT -> step(-1, 0);
            case RIGHT -> step(1, 0);
            case UP -> step(0, 1);
            case DOWN -> step(0, -1);
            case HOME -> focus = board.getOrientation().squareAt(0, 7);
            case ENTER, SPACE -> {
                if (!enabled()) {
                    return;
                }
                cancelDrawing();
                activate(focus);
            }
            case M, A, DELETE, BACK_SPACE -> {
                if (!drawing()) {
                    return;
                }
                sketchKey(event.getCode());
            }
            case ESCAPE -> clear();
            default -> {
                return;
            }
        }
        publish();
        event.consume();
    }

    /**
     * Moves the logical cursor in the indicated screen direction.
     *
     * @param horizontal step towards the right edge
     * @param vertical step towards the top edge
     */
    private void step(int horizontal, int vertical) {
        int sign = board.getOrientation() == BoardOrientation.WHITE ? 1 : -1;
        focus = new Square(Math.clamp(focus.file() + sign * horizontal, 0, 7),
                Math.clamp(focus.rank() + sign * vertical, 0, 7));
    }

    /**
     * Tries the selected move before treating a square as a new origin.
     *
     * @param square activated square
     */
    private void activate(Square square) {
        if (!requestDestination(square)) {
            select(square.equals(selected) ? null : square);
        }
    }

    /**
     * Caches legal moves from the chosen origin, clearing an invalid selection.
     *
     * @param from requested origin, possibly null to clear
     */
    private void select(Square from) {
        choices = from == null ? List.of() : ChessRules.legalMoves(board.getPosition()).stream()
                .filter(move -> move.from().equals(from)).toList();
        selected = choices.isEmpty() ? null : from;
    }

    /**
     * Matches the destination against the legal move list.
     *
     * @param target requested destination
     * @return whether at least one move matched
     */
    private boolean requestDestination(Square target) {
        List<Move> matching = choices.stream().filter(move -> move.to().equals(target)).toList();
        if (matching.size() == 1) {
            complete(matching.getFirst());
        } else if (matching.size() > 1) {
            choosePromotion(matching);
        }
        return !matching.isEmpty();
    }

    /**
     * Offers each legal promotion and checks the snapshot again after dismissal.
     *
     * @param matching legal moves with distinct promotion pieces
     */
    private void choosePromotion(List<Move> matching) {
        if (promotion != null || board.getScene() == null || board.getScene().getWindow() == null) {
            return;
        }
        Position snapshot = board.getPosition();
        var dialog = new PromotionDialog(board.getScene().getWindow(), matching);
        promotion = dialog;
        dialog.setOnHidden(event -> {
            if (promotion != dialog) {
                return;
            }
            promotion = null;
            board.requestFocus();
            if (dialog.getResult() != null && snapshot.equals(board.getPosition()) && enabled()) {
                complete(dialog.getResult());
            } else {
                clear();
            }
        });
        dialog.show();
    }

    /**
     * Emits a move for the current snapshot and leaves the board ready for the next request.
     *
     * @param move chosen legal move
     */
    private void complete(Move move) {
        clear();
        board.requestMove(move);
    }

    /** Clears transient state without altering the immutable position. */
    private void clear() {
        cancelDrawing();
        if (promotion != null) {
            var dialog = promotion;
            promotion = null;
            dialog.close();
        }
        if (pressed != null) {
            focus = pressed;
        }
        pressed = null;
        pointer.set(null);
        selected = null;
        choices = List.of();
        publish();
    }

    /**
     * Checks whether gestures can request a move.
     *
     * @return whether the application allows input and neither the board nor a parent disables it
     */
    private boolean enabled() {
        return board.isEditable() && !board.isDisabled();
    }

    /**
     * Checks whether the application allows personal drawings.
     *
     * @return true while the board accepts drawing gestures
     */
    private boolean drawing() {
        return board.drawingEnabledProperty().get() && !board.isDisabled() && promotion == null;
    }

    /** Drops the pending endpoint without touching committed marks. */
    void cancelDrawing() {
        anchor = null;
        if (keyboardArrow) {
            keyboardArrow = false;
            publish();
        }
    }

    /**
     * Completes keyboard drawings in the same model coordinates as pointer gestures.
     *
     * @param code mark, arrow or erase key
     */
    private void sketchKey(KeyCode code) {
        Square start = keyboardArrow ? anchor : null;
        clear();
        if (code == KeyCode.M) {
            board.draw(focus, focus);
        } else if (code == KeyCode.A) {
            if (start == null) {
                anchor = focus;
                keyboardArrow = true;
            } else if (!start.equals(focus)) {
                board.draw(start, focus);
            }
        } else {
            board.clearDrawings();
        }
    }

    /** Publishes non-color cues and the keyboard cursor to the skin. */
    private void publish() {
        decoration.set(new Decoration(board.isFocused() && (enabled() || drawing()) ? focus : null, selected,
                choices.stream().map(Move::to).collect(Collectors.toUnmodifiableSet()),
                pointer.get() != null && !board.reducedMotionProperty().get(), keyboardArrow ? anchor : null));
    }

    /**
     * Floating piece anchored to the current local pointer location.
     *
     * @param origin logical square whose piece is being dragged
     * @param x horizontal center in board units
     * @param y vertical center in board units
     */
    record Drag(Square origin, double x, double y) {
    }

    /**
     * Input-only overlays stored in model coordinates.
     *
     * @param focus keyboard cursor when visible, otherwise null
     * @param selected selected origin, otherwise null
     * @param destinations legal destinations from the selected origin
     * @param dragging whether a movable piece follows the pointer
     * @param arrowStart pending keyboard origin, if any
     */
    record Decoration(Square focus, Square selected, Set<Square> destinations, boolean dragging, Square arrowStart) {
    }
}
