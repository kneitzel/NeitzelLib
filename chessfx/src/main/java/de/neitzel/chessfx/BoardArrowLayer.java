package de.neitzel.chessfx;

import java.util.List;

import de.neitzel.chess.Square;
import javafx.geometry.Point2D;
import javafx.scene.Group;
import javafx.scene.shape.Line;
import javafx.scene.shape.Polygon;

/** Draws labeled arrows above the board without intercepting input. */
final class BoardArrowLayer extends Group {

    /** Constructs an unmanaged overlay in the board's own coordinate system. */
    BoardArrowLayer() {
        setManaged(false);
        setMouseTransparent(true);
    }

    /**
     * Redraws the given arrows using the current orientation and layout.
     *
     * @param geometry board origin and cell size
     * @param orientation side at the bottom of the board
     * @param arrows annotations to draw
     */
    void render(BoardGeometry geometry, BoardOrientation orientation, List<BoardMarkings.Arrow> arrows) {
        getChildren().clear();
        if (geometry.cell() == 0) {
            return;
        }
        for (BoardMarkings.Arrow arrow : arrows) {
            var from = center(geometry, orientation, arrow.from());
            var target = center(geometry, orientation, arrow.to());
            var direction = target.subtract(from).normalize();
            var perpendicular = new Point2D(-direction.getY(), direction.getX());
            double size = geometry.cell();
            var start = from.add(direction.multiply(size * 0.16));
            var end = target.subtract(direction.multiply(size * 0.08));
            var base = end.subtract(direction.multiply(size * 0.27));
            var left = base.add(perpendicular.multiply(size * 0.12));
            var right = base.subtract(perpendicular.multiply(size * 0.12));
            var shaft = new Line(start.getX(), start.getY(), base.getX(), base.getY());
            shaft.setStrokeWidth(size * 0.085);
            shaft.getStyleClass().add("chess-arrow-shaft");
            var tip = new Polygon(end.getX(), end.getY(), left.getX(), left.getY(), right.getX(), right.getY());
            tip.getStyleClass().add("chess-arrow-tip");
            var drawing = new Group(shaft, tip);
            drawing.setAccessibleText(arrow.from().notation() + " to " + arrow.to().notation() + ", " + arrow.label());
            drawing.setOpacity(0.78);
            getChildren().add(drawing);
        }
    }

    /**
     * Computes the displayed center of a model square.
     *
     * @param geometry board origin and cell size
     * @param orientation side at the bottom of the board
     * @param square square in model coordinates
     * @return center in the control's coordinate system
     */
    private static Point2D center(BoardGeometry geometry, BoardOrientation orientation, Square square) {
        double offset = geometry.cell() / 2;
        return new Point2D(geometry.x(orientation.columnOf(square)) + offset,
                geometry.y(orientation.rowOf(square)) + offset);
    }
}
