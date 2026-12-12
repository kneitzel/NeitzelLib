package de.neitzel.fx.view;

import de.neitzel.grid.ColumnWidth;
import de.neitzel.fx.i18n.Messages;

import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.util.StringConverter;

import java.util.*;

/** Keyboard-operable equivalents of header resizing, reordering and grouping.
 * @param <K> type of the stable lookup key
 * @param <T> element type handled by this operation
 */
final class GridColumnSettings<K, T> {
    /** Window containing the column settings controls. */
    private final Dialog<Void> dialog = new Dialog<>();

    /**
     * Builds a dialog for the current column configuration.
     * @param grid owning grid
     * @param renderer current layout and grouping state
     * @param messages language of the dialog
     */
    GridColumnSettings(DataGrid<K, T> grid, TableResults<K, T> renderer, Messages messages) {
        dialog.setTitle(messages.text("settingsTitle"));
        if (grid.getScene() != null) dialog.initOwner(grid.getScene().getWindow());
        dialog.getDialogPane().getButtonTypes().add(new ButtonType(messages.text("close"), ButtonBar.ButtonData.CANCEL_CLOSE));
        ComboBox<ResultColumn> column = new ComboBox<>();
        column.getItems().setAll(renderer.definitions());
        column.setConverter(
                new StringConverter<>() {
                    /** {@inheritDoc} */
                    public String toString(ResultColumn c) {
                        return c == null ? "" : c.header();
                    }

                    /** {@inheritDoc} */
                    public ResultColumn fromString(String text) {
                        throw new UnsupportedOperationException();
                    }
                });
        column.setAccessibleText(messages.text("column"));
        column.setId("gridSettingsColumn");
        Spinner<Double> width = new Spinner<>();
        width.setEditable(true);
        width.setAccessibleText(messages.text("width"));
        Button apply = new Button(messages.text("applyWidth")),
                left = new Button(messages.text("left")),
                right = new Button(messages.text("right")),
                group = new Button(messages.text("group")),
                earlier = new Button(messages.text("earlier")),
                later = new Button(messages.text("later")),
                remove = new Button(messages.text("ungroup"));
        Label description = new Label(), message = new Label();
        message.setWrapText(true);
        Runnable update =
                () -> {
                    var c = column.getValue();
                    if (c == null) return;
                    width.setValueFactory(
                            new SpinnerValueFactory.DoubleSpinnerValueFactory(
                                    c.minimumWidth(),
                                    c.maximumWidth(),
                                    renderer.width(c.id()),
                                    10));
                    int index = renderer.columnOrder().indexOf(c.id()),
                            level = renderer.groupingColumns().indexOf(c.id());
                    description.setText(
                            messages.text("position", index + 1, c.fixedPosition() >= 0 ? " " + messages.text("fixed") : "",
                                    Double.toString(c.minimumWidth()), Double.toString(c.maximumWidth())));
                    left.setDisable(!canMove(renderer, c.id(), index - 1));
                    right.setDisable(!canMove(renderer, c.id(), index + 1));
                    group.setDisable(!renderer.canGroup(c.id()) || level >= 0);
                    earlier.setDisable(!renderer.groupingEnabled() || level <= 0);
                    later.setDisable(
                            !renderer.groupingEnabled()
                                    || level < 0
                                    || level == renderer.groupingColumns().size() - 1);
                    remove.setDisable(!renderer.groupingEnabled() || level < 0);
                };
        java.util.function.Consumer<Runnable> perform =
                action -> {
                    try {
                        action.run();
                        message.setText(messages.text("applied"));
                    } catch (RuntimeException failure) {
                        message.setText(failure.getMessage());
                    }
                    update.run();
                };
        left.setOnAction(
                e -> perform.accept(() -> move(grid, renderer, column.getValue().id(), -1)));
        right.setOnAction(
                e -> perform.accept(() -> move(grid, renderer, column.getValue().id(), 1)));
        apply.setOnAction(e ->
                perform.accept(() ->
                        grid.setColumnWidth(
                                column.getValue().id(),
                                new ColumnWidth.Explicit(
                                        Double.parseDouble(width.getEditor().getText())))));
        group.setOnAction(e ->
                perform.accept(() -> {
                    var ids = new ArrayList<>(renderer.groupingColumns());
                    ids.add(column.getValue().id());
                    grid.setGroupingColumns(ids);
                }));
        remove.setOnAction(e ->
                perform.accept(() ->
                        grid.setGroupingColumns(
                                renderer.groupingColumns().stream()
                                        .filter(id -> !id.equals(column.getValue().id()))
                                        .toList())));
        earlier.setOnAction(
                e -> perform.accept(() -> moveGroup(grid, renderer, column.getValue().id(), -1)));
        later.setOnAction(
                e -> perform.accept(() -> moveGroup(grid, renderer, column.getValue().id(), 1)));
        VBox content =
                new VBox(
                        10,
                        new Label(messages.text("column")),
                        column,
                        description,
                        new HBox(8, left, right),
                        new Label(messages.text("pixels")),
                        new HBox(8, width, apply),
                        new HBox(8, group, remove),
                        new HBox(8, earlier, later),
                        message);
        dialog.getDialogPane().setContent(content);
        column.valueProperty().addListener((o, b, a) -> update.run());
        column.getSelectionModel().selectFirst();
    }

    /** Opens the control for editing column order and visibility. */
    void show() {
        dialog.show();
    }

    /** Releases the resources owned by {@code GridColumnSettings}. */
    void close() {
        dialog.close();
    }

    /**
     * Checks whether the requested column reordering is permitted.
     *
     * @param renderer component projecting result rows into JavaFX nodes
     * @param id identifier used to look up this entry
     * @param index zero-based position within the ordered items
     * @return whether the requested column reordering is permitted
     */
    private static boolean canMove(TableResults<?, ?> renderer, String id, int index) {
        var order = new ArrayList<>(renderer.columnOrder());
        if (index < 0 || index >= order.size()) return false;
        order.remove(id);
        order.add(index, id);
        return renderer.definitions().stream()
                .allMatch(
                        c -> c.fixedPosition() < 0 || order.get(c.fixedPosition()).equals(c.id()));
    }

    /**
     * Reorders the selected column using the settings dialog.
     *
     * @param <K> type of the stable lookup key
     * @param <T> element type handled by this operation
     * @param grid grid whose query or presentation is being exercised
     * @param renderer component projecting result rows into JavaFX nodes
     * @param id identifier used to look up this entry
     * @param delta signed displacement in the ordered columns
     */
    private static <K, T> void move(
            DataGrid<K, T> grid, TableResults<K, T> renderer, String id, int delta) {
        var order = new ArrayList<>(renderer.columnOrder());
        int index = order.indexOf(id);
        order.remove(id);
        order.add(index + delta, id);
        grid.setColumnOrder(order);
    }

    /**
     * Changes the order of grouping columns.
     *
     * @param <K> type of the stable lookup key
     * @param <T> element type handled by this operation
     * @param grid grid whose query or presentation is being exercised
     * @param renderer component projecting result rows into JavaFX nodes
     * @param id identifier used to look up this entry
     * @param delta signed displacement in the ordered columns
     */
    private static <K, T> void moveGroup(
            DataGrid<K, T> grid, TableResults<K, T> renderer, String id, int delta) {
        var order = new ArrayList<>(renderer.groupingColumns());
        int index = order.indexOf(id);
        order.remove(id);
        order.add(index + delta, id);
        grid.setGroupingColumns(order);
    }
}
