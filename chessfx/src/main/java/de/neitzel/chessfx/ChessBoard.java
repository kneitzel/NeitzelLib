package de.neitzel.chessfx;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.Square;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.AccessibleRole;
import javafx.scene.control.Control;
import javafx.scene.control.Skin;

/** Resizable standard chessboard with a snapshot model and CSS styling. */
public final class ChessBoard extends Control {

    /** Storage for the immutable snapshot shown by the skin. */
    private final ObjectProperty<Position> displayedPosition = new SimpleObjectProperty<>(this, "position", Position.initial());
    /** Storage for the side shown at the bottom. */
    private final ObjectProperty<BoardOrientation> displayOrientation =
            new SimpleObjectProperty<>(this, "orientation", BoardOrientation.WHITE);
    /** Application overlays associated with the displayed node. */
    private final ReadOnlyObjectWrapper<BoardMarkings> visibleMarkings =
            new ReadOnlyObjectWrapper<>(this, "markings", BoardMarkings.EMPTY);
    /** Determines whether user gestures may request moves. */
    private final BooleanProperty editingEnabled = new SimpleBooleanProperty(this, "editable", false);
    /** Handles all input gestures on this control. */
    private final ChessBoardInput input;
    /** Allows drawing without enabling play. */
    private final BooleanProperty sketchEnabled = new SimpleBooleanProperty(this, "drawingEnabled", false);
    /** Suppresses floating pieces without changing drag selection. */
    private final BooleanProperty still = new SimpleBooleanProperty(this, "reducedMotion", false);
    /** Personal marks on this board only. */
    private final BoardSketch sketch = new BoardSketch();
    /** Callback invoked on the JavaFX thread for the currently legal requested move. */
    private Consumer<Move> moveRequested = move -> { };

    /** Creates a chessboard displaying the initial position from White's side. */
    public ChessBoard() {
        getStyleClass().add("chess-board");
        setAccessibleRole(AccessibleRole.PARENT);
        setAccessibleText("Chessboard");
        focusTraversableProperty().bind(editingEnabled.or(sketchEnabled));
        sketchEnabled.addListener(observable -> clearDrawings());
        displayedPosition.addListener((observable, old, position) -> clearDrawings());
        input = new ChessBoardInput(this);
        displayedPosition.addListener(observable -> setMarkings(BoardMarkings.EMPTY));
    }

    /**
     * Returns the current snapshot.
     *
     * @return displayed position
     */
    public Position getPosition() {
        return displayedPosition.get();
    }

    /**
     * Publishes a new snapshot on the JavaFX application thread.
     *
     * @param snapshot nonnull position to show
     */
    public void setPosition(Position snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        setMarkings(BoardMarkings.EMPTY);
        displayedPosition.set(snapshot);
    }

    /**
     * Exposes a bindable property for the nonnull position snapshot.
     *
     * @return position property
     */
    public ObjectProperty<Position> positionProperty() {
        return displayedPosition;
    }

    /**
     * Returns the current orientation.
     *
     * @return side shown at the bottom
     */
    public BoardOrientation getOrientation() {
        return displayOrientation.get();
    }

    /**
     * Changes the board orientation without changing the model.
     *
     * @param side side to show at the bottom
     */
    public void setOrientation(BoardOrientation side) {
        displayOrientation.set(Objects.requireNonNull(side, "side"));
    }

    /**
     * Exposes a bindable property for the nonnull orientation.
     *
     * @return orientation property
     */
    public ObjectProperty<BoardOrientation> orientationProperty() {
        return displayOrientation;
    }

    /**
     * Shows a node with its own overlays, replacing the previous node's annotations.
     *
     * @param snapshot position of the node
     * @param markings overlays attached to the node
     */
    public void showPosition(Position snapshot, BoardMarkings markings) {
        Objects.requireNonNull(markings, "markings");
        setPosition(snapshot);
        setMarkings(markings);
    }

    /**
     * Returns the overlays associated with the displayed node.
     *
     * @return current markings
     */
    public BoardMarkings getMarkings() {
        return visibleMarkings.get();
    }

    /**
     * Changes the overlays for the current node.
     *
     * @param markings immutable overlay snapshot
     */
    public void setMarkings(BoardMarkings markings) {
        visibleMarkings.set(Objects.requireNonNull(markings, "markings"));
    }

    /**
     * Exposes observable overlay data for consumers.
     *
     * @return current markings property
     */
    public ReadOnlyObjectProperty<BoardMarkings> markingsProperty() {
        return visibleMarkings.getReadOnlyProperty();
    }

    /**
     * Checks whether the input gestures are enabled.
     *
     * @return whether the board may request a move
     */
    public boolean isEditable() {
        return editingEnabled.get();
    }

    /**
     * Enables or locks move input.
     *
     * @param editable whether the user may request moves
     */
    public void setEditable(boolean editable) {
        editingEnabled.set(editable);
    }

    /**
     * Exposes a bindable move-input flag. A disabled control also suppresses input.
     *
     * @return editable property
     */
    public BooleanProperty editableProperty() {
        return editingEnabled;
    }

    /**
     * Registers the callback for a user-selected legal move.
     * The caller owns the game and publishes a new snapshot when committing a move.
     *
     * @param handler callback invoked on the JavaFX application thread
     */
    public void setOnMoveRequested(Consumer<Move> handler) {
        moveRequested = Objects.requireNonNull(handler, "handler");
    }

    /**
     * Delivers the validated request.
     *
     * @param move legal selected move
     */
    void requestMove(Move move) {
        moveRequested.accept(move);
    }

    /**
     * Supplies the skin with the transient input state.
     *
     * @return board gesture controller
     */
    ChessBoardInput input() {
        return input;
    }

    /**
     * Hit-tests a local point with the same geometry used to lay out the board.
     *
     * @param x local x-coordinate
     * @param y local y-coordinate
     * @return model square, empty for padding and space outside the board
     */
    public Optional<Square> squareAt(double x, double y) {
        double left = snappedLeftInset();
        double top = snappedTopInset();
        return BoardGeometry.fit(left, top, getWidth() - left - snappedRightInset(),
                getHeight() - top - snappedBottomInset()).hit(x, y, getOrientation());
    }

    /**
     * Creates the default layout and styling skin.
     *
     * @return shared board skin
     */
    /**
     * Allows secondary click, secondary drag and keyboard drawing, initially off.
     * Disabling it clears the drawing. Playing moves is controlled independently.
     *
     * @return drawing switch
     */
    public BooleanProperty drawingEnabledProperty() {
        return sketchEnabled;
    }

    /**
     * Suppresses motion of the piece preview while retaining legal drop targets.
     *
     * @return motion preference, initially false
     */
    public BooleanProperty reducedMotionProperty() {
        return still;
    }

    /**
     * Observes personal marks independently of engine and study annotations.
     * They survive rotation and expire when the position changes.
     *
     * @return read-only current sketch
     */
    public ReadOnlyObjectProperty<BoardMarkings> drawingsProperty() {
        return sketch.property();
    }

    /** Removes all personal marks and cancels any unfinished drawing. */
    public void clearDrawings() {
        input.cancelDrawing();
        sketch.clear();
    }

    /**
     * Toggles a personal mark without requesting a move.
     *
     * @param from start square
     * @param to same square for a ring, another square for an arrow
     */
    void draw(Square from, Square to) {
        sketch.toggle(from, to);
    }

    @Override
    protected Skin<?> createDefaultSkin() {
        return new ChessBoardSkin(this);
    }

    /**
     * Supplies an overridable baseline palette and reusable style classes.
     *
     * @return stylesheet URL
     */
    @Override
    public String getUserAgentStylesheet() {
        return ChessBoard.class.getResource("chess-board.css").toExternalForm();
    }
}
