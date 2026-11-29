package de.neitzel.fx.control;

import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

/**
 * Standalone status content aligned to the left and right edges of a window.
 * Items are ordinary JavaFX Nodes; no docking or MVVM runtime is required.
 * Modify the item lists on the JavaFX Application Thread.
 */
public final class StatusBar extends Region {
    /** Region reserved for this side of the status bar. */
    private final HBox left = new HBox(8);
    /** Region reserved for this side of the status bar. */
    private final HBox right = new HBox(8);
    /** Horizontal layout arranging the status regions. */
    private final HBox row;

    /** Creates an empty status bar with independently populated left and right sides. */
    public StatusBar() {
        getStyleClass().add("status-bar");
        setPadding(new Insets(4, 8, 4, 8));
        left.getStyleClass().add("status-bar-left");
        right.getStyleClass().add("status-bar-right");
        left.setAlignment(Pos.CENTER_LEFT);
        right.setAlignment(Pos.CENTER_RIGHT);
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        row = new HBox(8, left, gap, right);
        row.setAlignment(Pos.CENTER_LEFT);
        getChildren().add(row);
    }

    /**
     * Returns the live list of content aligned at the left edge.
     *
     * @return ordered application Nodes
     */
    public ObservableList<Node> getLeftItems() {
        return left.getChildren();
    }

    /**
     * Returns the live list of content aligned at the right edge.
     *
     * @return ordered application Nodes
     */
    public ObservableList<Node> getRightItems() {
        return right.getChildren();
    }

    /** {@inheritDoc} */
    @Override
    protected double computeMinWidth(double height) {
        return snappedLeftInset() + row.minWidth(height) + snappedRightInset();
    }

    /** {@inheritDoc} */
    @Override
    protected double computePrefWidth(double height) {
        return snappedLeftInset() + row.prefWidth(height) + snappedRightInset();
    }

    /** {@inheritDoc} */
    @Override
    protected double computeMinHeight(double width) {
        return snappedTopInset() + row.minHeight(contentWidth(width)) + snappedBottomInset();
    }

    /** {@inheritDoc} */
    @Override
    protected double computePrefHeight(double width) {
        return snappedTopInset() + row.prefHeight(contentWidth(width)) + snappedBottomInset();
    }

    /** {@inheritDoc} */
    @Override
    protected void layoutChildren() {
        row.resizeRelocate(snappedLeftInset(), snappedTopInset(), contentWidth(getWidth()),
                Math.max(0, getHeight() - snappedTopInset() - snappedBottomInset()));
    }

    /**
     * Computes the horizontal extent available to status-bar content.
     *
     * @param width extent in logical pixels
     * @return the horizontal extent available to status-bar content
     */
    private double contentWidth(double width) {
        return width < 0 ? width : Math.max(0, width - snappedLeftInset() - snappedRightInset());
    }
}
