package de.neitzel.chessfx;

import java.util.Locale;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Piece;
import de.neitzel.chess.PieceType;
import de.neitzel.chess.Square;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.AccessibleRole;
import javafx.scene.control.Label;
import javafx.scene.control.SkinBase;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Circle;

/** Lays out model squares, original artwork and coordinate labels. */
final class ChessBoardSkin extends SkinBase<ChessBoard> {

    /** Dimension of a standard board in squares. */
    private static final int SIZE = BoardGeometry.SIZE;
    /** Outlines the legal origin. */
    private static final PseudoClass SELECTED = PseudoClass.getPseudoClass("chess-selected");
    /** Dims the stationary piece while the preview follows the pointer. */
    private static final PseudoClass DRAGGING = PseudoClass.getPseudoClass("chess-dragging");
    /** Shows a dashed border for the keyboard cursor. */
    private static final PseudoClass CURSOR = PseudoClass.getPseudoClass("chess-cursor");
    /** Visible cells indexed by screen row then column. */
    private final StackPane[][] cells = new StackPane[SIZE][SIZE];
    /** Small legal-destination cues kept separate from piece artwork. */
    private final Circle[][] destinations = new Circle[SIZE][SIZE];
    /** Small separate layer for the last move's endpoints. */
    private final Region[][] lastMove = new Region[SIZE][SIZE];
    /** Separate checker border, used only for the checked king. */
    private final Region[][] checks = new Region[SIZE][SIZE];
    /** Small badges for application-marked squares. */
    private final Region[][] marks = new Region[SIZE][SIZE];
    /** Personal marks are rings, distinct from application badges. */
    private final Region[][] rings = new Region[SIZE][SIZE];
    /** Personal arrows have their own dashed shaft. */
    private final BoardArrowLayer sketch = new BoardArrowLayer();
    /** Arrow overlay above all cells. */
    private final BoardArrowLayer arrows = new BoardArrowLayer();
    /** Mouse-transparent preview above the arrows, present only during a drag. */
    private ChessPieceGraphic preview;
    /** Checked king in the displayed snapshot, if any. */
    private Square checkedKing;
    /** Latest fitted geometry for immediate decoration changes. */
    private BoardGeometry geometry = BoardGeometry.fit(0, 0, 0, 0);

    /**
     * Creates a stable set of cells and connects snapshot changes to the content.
     *
     * @param board control owning the bound properties
     */
    ChessBoardSkin(ChessBoard board) {
        super(board);
        for (int row = 0; row < SIZE; row++) {
            for (int column = 0; column < SIZE; column++) {
                var cell = new StackPane();
                cell.setManaged(false);
                cell.setAccessibleRole(AccessibleRole.TEXT);
                cell.getStyleClass().addAll("chess-square", (row + column) % 2 == 0 ? "light-square" : "dark-square");
                cells[row][column] = cell;
                var cue = new Circle(3.5);
                cue.getStyleClass().add("chess-destination");
                cue.setMouseTransparent(true);
                StackPane.setAlignment(cue, Pos.BOTTOM_LEFT);
                StackPane.setMargin(cue, new Insets(3));
                destinations[row][column] = cue;
                lastMove[row][column] = overlay("chess-last-move", Pos.BOTTOM_CENTER, 18, 4);
                checks[row][column] = overlay("chess-in-check", Pos.CENTER, Double.MAX_VALUE, Double.MAX_VALUE);
                marks[row][column] = overlay("chess-marked", Pos.TOP_RIGHT, 9, 9);
                rings[row][column] = overlay("chess-ring", Pos.CENTER, Double.MAX_VALUE, Double.MAX_VALUE);
                getChildren().add(cell);
            }
        }
        sketch.getStyleClass().add("chess-sketch");
        getChildren().addAll(arrows, sketch);
        registerChangeListener(board.drawingsProperty(), observable -> refreshOverlays());
        registerChangeListener(board.positionProperty(), observable -> refresh());
        registerChangeListener(board.orientationProperty(), observable -> refresh());
        registerChangeListener(board.input().visuals(), observable -> refreshOverlays());
        registerChangeListener(board.input().dragPreview(), observable -> positionPreview());
        registerChangeListener(board.markingsProperty(), observable -> refreshOverlays());
        refresh();
        positionPreview();
    }

    /** Moves one preview without reconstructing the cells on each pointer event. */
    private void positionPreview() {
        var board = getSkinnable();
        var point = board.input().dragPreview().get();
        if (point == null || board.reducedMotionProperty().get()) {
            if (preview != null) {
                getChildren().remove(preview);
                preview = null;
            }
            return;
        }
        if (preview == null) {
            preview = new ChessPieceGraphic(board.getPosition().pieces().get(point.origin()));
            preview.getStyleClass().add("chess-drag-preview");
            preview.setManaged(false);
            getChildren().add(preview);
        }
        double size = geometry.cell();
        preview.resizeRelocate(point.x() - size / 2, point.y() - size / 2, size, size);
    }

    /** Updates square names, pieces and coordinates from a single snapshot. */
    private void refresh() {
        ChessBoard board = getSkinnable();
        var position = board.getPosition();
        var pieces = position.pieces();
        checkedKing = pieces.entrySet().stream().filter(entry -> entry.getValue().type() == PieceType.KING
                        && entry.getValue().side() == position.sideToMove()).findFirst()
                .filter(entry -> ChessRules.isInCheck(position, position.sideToMove())).map(java.util.Map.Entry::getKey)
                .orElse(null);
        for (int row = 0; row < SIZE; row++) {
            for (int column = 0; column < SIZE; column++) {
                Square square = board.getOrientation().squareAt(column, row);
                StackPane cell = cells[row][column];
                Piece piece = pieces.get(square);
                cell.getChildren().clear();
                String notation = square.notation();
                if (piece != null) {
                    cell.getChildren().add(new ChessPieceGraphic(piece));
                }
                cell.getChildren().addAll(destinations[row][column], lastMove[row][column],
                        checks[row][column], marks[row][column], rings[row][column]);
                if (column == 0) {
                    addCoordinate(cell, notation.substring(1), Pos.TOP_LEFT);
                }
                if (row == SIZE - 1) {
                    addCoordinate(cell, notation.substring(0, 1), Pos.BOTTOM_RIGHT);
                }
            }
        }
        refreshOverlays();
    }

    /** Updates the separate input, rule and application overlays and their spoken labels. */
    private void refreshOverlays() {
        ChessBoard board = getSkinnable();
        var state = board.input().visuals().get();
        var annotations = board.getMarkings();
        var drawing = board.drawingsProperty().get();
        var last = annotations.lastMove().orElse(null);
        var pieces = board.getPosition().pieces();
        String boardDescription = "Chessboard";
        for (int row = 0; row < SIZE; row++) {
            for (int column = 0; column < SIZE; column++) {
                Square square = board.getOrientation().squareAt(column, row);
                StackPane cell = cells[row][column];
                boolean selected = square.equals(state.selected());
                boolean cursor = square.equals(state.focus());
                boolean destination = state.destinations().contains(square);
                cell.pseudoClassStateChanged(SELECTED, selected);
                cell.pseudoClassStateChanged(CURSOR, cursor);
                cell.pseudoClassStateChanged(DRAGGING, selected && state.dragging());
                boolean played = last != null && (last.from().equals(square) || last.to().equals(square));
                boolean check = square.equals(checkedKing);
                String mark = annotations.markedSquares().get(square);
                destinations[row][column].setVisible(destination);
                lastMove[row][column].setVisible(played);
                checks[row][column].setVisible(check);
                marks[row][column].setVisible(mark != null);
                String label = square.notation() + ", " + description(pieces.get(square));
                if (selected) {
                    label += state.dragging() ? ", selected, dragging" : ", selected";
                }
                if (destination) {
                    label += ", legal destination";
                }
                if (played) {
                    label += ", last move " + (last.from().equals(square) ? "origin" : "destination");
                }
                if (check) {
                    label += ", king in check";
                }
                if (mark != null) {
                    label += ", marked " + mark;
                }
                boolean ring = drawing.markedSquares().containsKey(square);
                boolean anchor = square.equals(state.arrowStart());
                rings[row][column].setVisible(ring || anchor);
                if (ring) {
                    label += ", personal ring";
                }
                if (anchor) {
                    label += ", arrow start";
                }
                cell.setAccessibleText(label);
                if (cursor) {
                    boardDescription += ", " + label;
                }
            }
        }
        for (BoardMarkings.Arrow arrow : annotations.arrows()) {
            boardDescription += ", " + arrow.from().notation() + " to " + arrow.to().notation() + ", " + arrow.label();
        }
        for (BoardMarkings.Arrow arrow : drawing.arrows()) {
            boardDescription += ", personal arrow " + arrow.from().notation() + " to " + arrow.to().notation();
        }
        board.setAccessibleText(boardDescription);
        sketch.render(geometry, board.getOrientation(), board.drawingsProperty().get().arrows());
        arrows.render(geometry, board.getOrientation(), annotations.arrows());
    }

    /**
     * Creates a non-interactive overlay that is sized by its parent cell.
     *
     * @param style CSS style class
     * @param alignment location inside the cell
     * @param maxWidth maximum overlay width
     * @param maxHeight maximum overlay height
     * @return presentation layer
     */
    private static Region overlay(String style, Pos alignment, double maxWidth, double maxHeight) {
        var item = new Region();
        item.getStyleClass().add(style);
        item.setMaxSize(maxWidth, maxHeight);
        item.setMouseTransparent(true);
        StackPane.setAlignment(item, alignment);
        StackPane.setMargin(item, new Insets(3));
        return item;
    }

    /**
     * Returns a human-readable square occupant for accessibility tools.
     *
     * @param piece occupant or null for a vacant square
     * @return piece name or vacancy
     */
    private static String description(Piece piece) {
        return piece == null ? "empty" : piece.side().name().toLowerCase(Locale.ROOT) + " "
                + piece.type().name().toLowerCase(Locale.ROOT);
    }

    /**
     * Adds one rank or file label inside the corresponding corner of a cell.
     *
     * @param cell visible cell
     * @param text file or rank notation
     * @param alignment location within the cell
     */
    private static void addCoordinate(StackPane cell, String text, Pos alignment) {
        var label = new Label(text);
        label.getStyleClass().add("chess-coordinate");
        label.setMouseTransparent(true);
        StackPane.setAlignment(label, alignment);
        cell.getChildren().add(label);
    }

    /**
     * Lays out centered square cells in the available content rectangle.
     *
     * @param x content left edge
     * @param y content top edge
     * @param width content width
     * @param height content height
     */
    @Override
    protected void layoutChildren(double x, double y, double width, double height) {
        geometry = BoardGeometry.fit(x, y, width, height);
        for (int row = 0; row < SIZE; row++) {
            for (int column = 0; column < SIZE; column++) {
                cells[row][column].resizeRelocate(geometry.x(column), geometry.y(row), geometry.cell(), geometry.cell());
            }
        }
        ChessBoard board = getSkinnable();
        sketch.render(geometry, board.getOrientation(), board.drawingsProperty().get().arrows());
        arrows.render(geometry, board.getOrientation(), board.getMarkings().arrows());
        positionPreview();
    }

    /**
     * Supplies a preferred board width suitable for a side-by-side pane.
     *
     * @param height preferred-height constraint
     * @param topInset top padding
     * @param rightInset right padding
     * @param bottomInset bottom padding
     * @param leftInset left padding
     * @return preferred width including insets
     */
    @Override
    protected double computePrefWidth(double height, double topInset, double rightInset, double bottomInset,
                                      double leftInset) {
        return 440 + leftInset + rightInset;
    }

    /**
     * Supplies the preferred height using the same baseline as the width.
     *
     * @param width preferred-width constraint
     * @param topInset top padding
     * @param rightInset right padding
     * @param bottomInset bottom padding
     * @param leftInset left padding
     * @return preferred height including insets
     */
    @Override
    protected double computePrefHeight(double width, double topInset, double rightInset, double bottomInset,
                                       double leftInset) {
        return 440 + topInset + bottomInset;
    }
}
