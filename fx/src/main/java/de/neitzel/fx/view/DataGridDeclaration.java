package de.neitzel.fx.view;

import de.neitzel.fx.grid.filter.FilterColumn;
import de.neitzel.grid.*;

import javafx.application.Platform;
import javafx.beans.property.*;
import javafx.collections.*;
import javafx.scene.control.Label;
import javafx.scene.layout.*;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/** FXML construction and owned local-source lifetime, separate from query coordination.
 * @param <K> type of the stable lookup key
 * @param <T> element type handled by this operation
 */
final class DataGridDeclaration<K, T> implements AutoCloseable {
    /** Grid whose query or presentation is being exercised. */
    private final DataGrid<K, T> grid;
    /** Column definitions in their declared order. */
    private final ObservableList<DataGridColumn> columns = FXCollections.observableArrayList();
    /** Models backing the displayed rows. */
    private final ObjectProperty<ObservableList<T>> items = new SimpleObjectProperty<>();
    /** Source of the values used by the operation. */
    private final ObjectProperty<GridSource<K, T>> source = new SimpleObjectProperty<>();
    /** Result view used while displaying a design-time preview. */
    private final HBox preview = new HBox();
    /** Listener invalidating the grid after the local item collection changes. */
    private final ListChangeListener<T> itemsChanged = change -> changedItems();
    /** Executor on which work is scheduled. */
    private ExecutorService executor;
    /** Whether external image loading is permitted for this rendering. */
    private boolean external;
    /** Guards notifications while installing the initially declared source. */
    private boolean assigningInitialSource;
    /** Factory constructing the presentation of a row. */
    Function<T, ResultRow> rowFactory;
    /** Function assigning a stable identity to each row. */
    Function<T, K> keyFactory;
    /** Ordering used to compare stable row keys. */
    Comparator<K> keyComparator;
    /** Model attribute supplying a stable row key. */
    String keyAttribute;
    /** Stable identifier for persisting and restoring this grid. */
    String setupId;
    /** Version used to migrate saved column settings. */
    int setupVersion = 1;
    /** Maximum number of rows in one bounded page. */
    int pageSize = 50;
    /** Largest permitted bounded page size. */
    int maximumPageSize = 250;
    /** Whether group headings are projected into the result surface. */
    boolean groupingEnabled;
    /** Columns used to build grouped result rows. */
    String groupBy = "";
    /** Whether new groups initially appear collapsed. */
    boolean groupsCollapsed;
    /** Maximum number of inactive expansion choices retained. */
    int inactiveGroupHistoryLimit = 1000;

    /**
     * Creates the data grid declaration with grid whose query or presentation is being exercised.
     *
     * @param grid grid whose query or presentation is being exercised
     */
    DataGridDeclaration(DataGrid<K, T> grid) {
        this.grid = grid;
        preview.getStyleClass().add("data-grid-preview-header");
        columns.addListener(
                (ListChangeListener<DataGridColumn>)
                        change -> {
                            beforeOpen();
                            preview.getChildren().clear();
                            for (var column : columns) {
                                var label = new Label(column.getHeader());
                                label.setPrefWidth(column.getWidth());
                                label.getStyleClass().add("column-header");
                                preview.getChildren().add(label);
                            }
                        });
        items.addListener((observable, previous, current) -> {
            requireFx();
            if (grid.isClosed()) throw new IllegalStateException("Grid is closed");
            if (external && grid.isInitialized())
                throw new IllegalStateException("External sources cannot use items");
            if (previous != null) previous.removeListener(itemsChanged);
            if (current != null) current.addListener(itemsChanged);
            changedItems();
        });
        source.addListener((observable, previous, current) -> {
            requireFx();
            if (assigningInitialSource) return;
            if (grid.isClosed()) throw new IllegalStateException("Grid is closed");
            Objects.requireNonNull(current, "Missing source");
            if (items.get() != null) throw new IllegalStateException("Choose items or source");
            if (grid.isInitialized()) {
                external = true;
                grid.replaceSource(current);
            }
        });
    }

    /**
     * Selects the source used when the grid declaration is opened.
     *
     * @param value data source that executes grid queries
     */
    void setInitialSource(GridSource<K, T> value) {
        assigningInitialSource = true;
        try {
            source.set(Objects.requireNonNull(value));
            external = true;
        } finally {
            assigningInitialSource = false;
        }
    }

    /**
     * Creates the test table's stable column definitions.
     *
     * @return column definitions in their declared order
     */
    ObservableList<DataGridColumn> columns() {
        return columns;
    }

    /**
     * Exposes models backing the displayed rows for JavaFX observation and binding.
     *
     * @return observable models backing the displayed rows
     */
    ObjectProperty<ObservableList<T>> itemsProperty() {
        return items;
    }

    /**
     * Exposes source of the values used by the operation for JavaFX observation and binding.
     *
     * @return observable source of the values used by the operation
     */
    ObjectProperty<GridSource<K, T>> sourceProperty() {
        return source;
    }

    /**
     * Exposes result view used while displaying a design-time preview.
     *
     * @return result view used while displaying a design-time preview
     */
    HBox preview() {
        return preview;
    }

    /** Checks the declaration before initializing its runtime grid. */
    void beforeOpen() {
        requireFx();
        if (grid.isClosed() || grid.isInitialized())
            throw new IllegalStateException("Configure before initializing the grid");
    }

    /** Rejects calls from outside the JavaFX application thread. */
    private static void requireFx() {
        if (!Platform.isFxApplicationThread())
            throw new IllegalStateException("Use the JavaFX application thread");
    }

    /** Updates the backing source after the declared item list changes. */
    private void changedItems() {
        requireFx();
        grid.refreshItems();
    }

    /** Initializes the result surface and connects the declared source. */
    @SuppressWarnings("unchecked")
    void open() {
        var definitions = columns.stream().map(DataGridColumn::definition).toList();
        if (definitions.isEmpty())
            throw new IllegalArgumentException("Declare DataGrid columns before loading");
        if (definitions.stream().map(ResultColumn::id).distinct().count() != definitions.size())
            throw new IllegalArgumentException("Duplicate DataGrid column ID");
        GridSource<K, T> configured = source.get();
        MemoryGridSource<K, T> memory = null;
        if (configured == null) {
            if (keyFactory == null && (keyAttribute == null || keyAttribute.isBlank()))
                throw new IllegalArgumentException(
                        "Local DataGrid requires keyAttribute or keyFactory");
            Function<T, K> key =
                    keyFactory != null
                            ? keyFactory
                            : row -> (K) DataGridColumn.read(row, keyAttribute);
            Comparator<K> order =
                    keyComparator != null
                            ? keyComparator
                            : (a, b) -> {
                                if (!(a instanceof Comparable<?>))
                                    throw new IllegalArgumentException(
                                            "Row keys require a comparator");
                                return ((Comparable<Object>) a).compareTo(b);
                            };
            executor = Executors.newVirtualThreadPerTaskExecutor();
            memory =
                    new MemoryGridSource<>(
                            () -> items.get() == null ? List.of() : items.get(),
                            key,
                            order,
                            columns.stream()
                                    .map(c -> new MemoryColumn<T>(c.getId(), c.getKind(), c::value))
                                    .toList(),
                            executor,
                            maximumPageSize);
            configured = memory;
        } else {
            if (items.get() != null) throw new IllegalArgumentException("Choose items or source");
            external = true;
        }
        configured.capabilities().validate(new PageRequest.Paged(0, pageSize));
        grid.initialize(definitions, rowFactory == null ? this::render : rowFactory, configured);
        grid.setInitialPageSize(pageSize);
        for (var column : columns) {
            if (!column.isFilterable()) continue;
            FilterColumn filter =
                    switch (column.getKind()) {
                        case TEXT -> FilterColumn.text();
                        case INTEGER, DECIMAL ->
                                FilterColumn.number(
                                        Locale.getDefault(),
                                        column.getKind() == MemoryColumn.Kind.INTEGER,
                                        null,
                                        null);
                        case BOOLEAN -> null;
                    };
            if (filter == null) {
                if (column.getChecklist() != FilterColumn.Checklist.DISABLED)
                    throw new IllegalArgumentException(
                            "Boolean filter editor is not available; set filterable=false");
                continue;
            }
            var candidates = column.getCandidates();
            if (candidates == null && memory != null)
                candidates = memory.candidateProvider(GroupColumn::display);
            grid.configureFilter(
                    column.getId(), filter.withChecklist(column.getChecklist(), candidates));
        }
        grid.configureGrouping(
                columns.stream()
                        .map(c ->
                                new GroupColumn<T>(
                                        c.getId(), c.getKind(), c::groupValue, c::groupLabel))
                        .toList(),
                groupingEnabled,
                groupBy.isBlank()
                        ? List.of()
                        : Arrays.stream(groupBy.split(",")).map(String::trim).toList(),
                groupsCollapsed,
                inactiveGroupHistoryLimit);
        if (setupId != null && !setupId.isBlank()) {
            Map<String, String> types = new LinkedHashMap<>();
            columns.forEach(c -> types.put(c.getId(), c.schemaType()));
            grid.configureSetups(setupId, setupVersion, types, Map.of());
        }
    }

    /**
     * Creates the runtime presentation from the column declarations.
     *
     * @param row source row being read or displayed
     * @return the runtime presentation from the column declarations
     */
    private ResultRow render(T row) {
        HBox root = new HBox();
        root.setUserData(row);
        Map<String, Region> cells = new LinkedHashMap<>();
        for (var column : columns) {
            Label label = new Label(Objects.toString(column.getValue(row), ""));
            root.getChildren().add(label);
            cells.put(column.getId(), label);
        }
        return new ResultRow(root, cells, () -> {});
    }

    /** {@inheritDoc} */
    @Override
    public void close() {
        if (items.get() != null) items.get().removeListener(itemsChanged);
        items.unbind();
        source.unbind();
        if (executor != null) executor.shutdownNow();
    }
}
