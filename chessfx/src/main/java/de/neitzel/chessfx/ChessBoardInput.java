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
    /** All legal moves from the selected origin. */
    private List<Move> choices = List.of();
    /** A currently visible promotion dialog, if any. */
    private PromotionDialog promotion;
    /** Overlay and accessibility state observed by the skin. */
    private final ReadOnlyObjectWrapper<Decoration> decoration =
            new ReadOnlyObjectWrapper<>(new Decoration(null, null, Set.of()));

    /**
     * Installs one set of input handlers on the control.
     *
     * @param board owning control
     */
    ChessBoardInput(ChessBoard board) {
        this.board = board;
        board.addEventHandler(MouseEvent.MOUSE_PRESSED, this::press);
        board.addEventHandler(MouseEvent.MOUSE_RELEASED, this::release);
        board.addEventHandler(KeyEvent.KEY_PRESSED, this::key);
        board.positionProperty().addListener(observable -> clear());
        board.editableProperty().addListener(observable -> clear());
        board.disabledProperty().addListener(observable -> clear());
        board.focusedProperty().addListener(observable -> publish());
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
        if (enabled() && event.getButton() == MouseButton.PRIMARY) {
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
     * Treats a release at the press square as a click and a release elsewhere as a drag.
     *
     * @param event pointer release
     */
    private void release(MouseEvent event) {
        if (!enabled() || event.getButton() != MouseButton.PRIMARY || pressed == null) {
            return;
        }
        Square from = pressed;
        pressed = null;
        board.squareAt(event.getX(), event.getY()).ifPresent(target -> {
            focus = target;
            if (target.equals(from)) {
                activate(target);
            } else {
                select(from);
                requestDestination(target);
            }
            publish();
        });
        event.consume();
    }

    /**
     * Routes keyboard movement in screen coordinates and activates a model square.
     *
     * @param event key press
     */
    private void key(KeyEvent event) {
        if (!enabled() || promotion != null) {
            return;
        }
        switch (event.getCode()) {
            case LEFT -> step(-1, 0);
            case RIGHT -> step(1, 0);
            case UP -> step(0, 1);
            case DOWN -> step(0, -1);
            case HOME -> focus = board.getOrientation().squareAt(0, 7);
            case ENTER, SPACE -> activate(focus);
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
        if (promotion != null) {
            var dialog = promotion;
            promotion = null;
            dialog.close();
        }
        pressed = null;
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

    /** Publishes non-color cues and the keyboard cursor to the skin. */
    private void publish() {
        decoration.set(new Decoration(board.isFocused() && enabled() ? focus : null, selected,
                choices.stream().map(Move::to).collect(Collectors.toUnmodifiableSet())));
    }

    /**
     * Input-only overlays stored in model coordinates.
     *
     * @param focus keyboard cursor when visible, otherwise null
     * @param selected selected origin, otherwise null
     * @param destinations legal destinations from the selected origin
     */
    record Decoration(Square focus, Square selected, Set<Square> destinations) {
    }
}
