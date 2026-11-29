package de.neitzel.fx.view;

import javafx.scene.Group;
import javafx.scene.layout.HBox;
import javafx.scene.shape.Line;

/** Row decoration that preserves field borders, component identity and hit testing. */
final class ResultColumnSeparators extends Group {
    /**
     * Creates the result column separators with source row being read or displayed, column definitions in their declared order.
     *
     * @param row source row being read or displayed
     * @param columns column definitions in their declared order
     */
    ResultColumnSeparators(HBox row, int columns) {
        setManaged(false);
        setMouseTransparent(true);
        for (int i = 1; i < columns; i++) {
            var line = new Line();
            line.getStyleClass().add("column-separator-line");
            line.endYProperty().bind(row.heightProperty());
            getChildren().add(line);
        }
    }

    /**
     * Creates column separators for the result header.
     *
     * @param cell node presenting a single row value
     * @return column separators for the result header
     */
    static ResultColumnSeparators forHeader(HBox cell) {
        var decoration = new ResultColumnSeparators(cell, 2);
        var line = (Line) decoration.getChildren().getFirst();
        line.startXProperty().bind(cell.widthProperty().subtract(.5));
        line.endXProperty().bind(line.startXProperty());
        return decoration;
    }

    /**
     * Checks whether the separator layout still fits the current column count.
     *
     * @param columns column definitions in their declared order
     * @return whether the separator layout still fits the current column count
     */
    boolean matchesColumnCount(int columns) {
        return getChildren().size() == Math.max(0, columns - 1);
    }

    /**
     * Positions the separator at the committed column boundary.
     *
     * @param widths column widths in left-to-right display order
     */
    void position(double[] widths) {
        double x = 0;
        for (int i = 0; i < getChildren().size(); i++) {
            x += widths[i];
            var line = (Line) getChildren().get(i);
            line.setStartX(x - .5);
            line.setEndX(x - .5);
        }
    }
}
