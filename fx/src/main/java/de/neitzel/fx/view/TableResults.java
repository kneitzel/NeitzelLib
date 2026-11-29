package de.neitzel.fx.view;

import de.neitzel.grid.*;
import de.neitzel.fx.grid.filter.DataGridMessages;
import de.neitzel.fx.i18n.Messages;

import javafx.application.Platform;
import javafx.beans.property.*;
import javafx.collections.*;
import javafx.event.EventHandler;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.geometry.Side;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;

import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Opt-in presentation of already queried rows. All operations run on the FX thread. This object
 * never queries, sorts, filters, or rebinds models. The future grid coordinator owns those
 * decisions. Closing releases rows; the Table remains in result mode and cannot be reopened as a
 * legacy Table.
 * @param <K> type of the stable lookup key
 * @param <T> element type handled by this operation
 */
public final class TableResults<K, T> implements AutoCloseable {
    /** Column or tab header targeted by the interaction. */
    private final HBox header;
    /** Scrollable or rendered portion below the header. */
    private final VBox body;
    /** Optional region displayed alongside the column headings. */
    private final Region headerAccessory;
    /** Creates a fresh instance when the owner needs it. */
    private final Function<T, ResultRow> factory;
    /** Mapped columns from which the results view is built. */
    private final Map<String, ResultColumn> definitions = new LinkedHashMap<>();
    /** Column widths in left-to-right display order. */
    private final Map<String, ColumnWidth> widths = new LinkedHashMap<>();
    /** Column identifiers in desired display order. */
    private List<String> order;
    /** Column identities omitted from the current visible order. */
    private final Set<String> hiddenColumns = new HashSet<>();
    /** Rendered rows and their installed input handlers. */
    private List<Entry<K, T>> entries = List.of();
    /** Grid selection observed by the fixture controller. */
    private final ReadOnlyObjectWrapper<GridSelection<K, T>> selection =
            new ReadOnlyObjectWrapper<>(GridSelection.empty());
    /** Stable identity of the selected row. */
    private final ReadOnlyObjectWrapper<K> selectedKey = new ReadOnlyObjectWrapper<>();
    /** Model represented by the selected row. */
    private final ReadOnlyObjectWrapper<T> selectedElement = new ReadOnlyObjectWrapper<>();
    /** Stable identities included in the current selection. */
    private final ObservableList<K> selectedKeys = FXCollections.observableArrayList();
    /** Models represented by the selected rows. */
    private final ObservableList<T> selectedElements = FXCollections.observableArrayList();
    /** Observable keys view exposed to JavaFX bindings. */
    private final ReadOnlyListWrapper<K> keysView = new ReadOnlyListWrapper<>(
            FXCollections.unmodifiableObservableList(selectedKeys));
    /** Observable elements view exposed to JavaFX bindings. */
    private final ReadOnlyListWrapper<T> elementsView = new ReadOnlyListWrapper<>(
            FXCollections.unmodifiableObservableList(selectedElements));
    /** Policy for choosing one or several rows. */
    private RowSelectionMode selectionMode = RowSelectionMode.SINGLE;
    /** Reference point used for lookup or placement. */
    private K anchor;
    /** Observable disposal failure exposed to JavaFX bindings. */
    private final ReadOnlyObjectWrapper<RuntimeException> disposalFailure =
            new ReadOnlyObjectWrapper<>();
    /** Set after the owner releases its resources. */
    private boolean closed;
    /** Whether the displayed rows accept input gestures. */
    private boolean rowsInteractive = true;
    /** Header and body separators representing committed column widths. */
    private boolean columnSeparators;
    /** Mappings of column identifiers to filter definitions. */
    private Set<String> filterColumns = Set.of();
    /** Column identities that currently display an active filter marker. */
    private Set<String> filteredColumns = Set.of();
    /** Ordered source sort keys reflected in the headers. */
    private List<SortKey> sortKeys = List.of();
    /** Callback requesting a new grid query after a header interaction. */
    private java.util.function.BiConsumer<String, Node> filterRequest = (id, node) -> {};
    /** Callback requesting a new grid query after a header interaction. */
    private java.util.function.Consumer<String> sortRequest = id -> {};
    /** Supplies context actions for the selected result column. */
    private BiFunction<String, HBox, ContextMenu> headerMenuFactory;
    /** Context menu currently shown for a result header. */
    private ContextMenu headerMenu;

    /** Column mappings participating in the current group hierarchy. */
    private List<GroupColumn<T>> groupColumns = List.of();
    /** Ordered group definitions and expansion state. */
    private List<String> grouping = List.of();
    /** Whether group headings are projected into the result surface. */
    private boolean groupingEnabled;
    /** Initial expansion policy for group paths without a saved choice. */
    private boolean defaultCollapsed = true;
    /** Maximum number of inactive group choices kept for later reuse. */
    private int inactiveHistoryLimit = 1000;
    /** Expansion choices retained across result-page updates. */
    private GroupExpansion expansion = new GroupExpansion(true, 1000);
    /** Row keys and group values captured for the current projection. */
    private GroupProjection.Snapshot<K, T> captured = GroupProjection.capture(List.of(), List.of());
    /** Hierarchy built from captured rows and grouping columns. */
    private List<GroupProjection.Node<K, T>> groupTree = List.of();
    /** Controls representing expansion state for rendered group headings. */
    private final Map<GroupPath, Button> disclosure = new HashMap<>();
    /** Callback notified after an accepted layout edit. */
    private Runnable layoutCommitted = () -> {};
    /** Consumer of user-visible feedback from result interactions. */
    private java.util.function.Consumer<String> interactionMessage = ignored -> {};
    /** Event handling for sorting, grouping and reordering column headers. */
    private final ResultHeaderGestures gestures;
    /** Keeps result header and body viewports aligned. */
    private final ResultScrollAlignment scrollAlignment;

    /**
     * Associates one result row with its view and input handlers.
     *
     * @param <K> type of the stable lookup key
     * @param <T> element type handled by this operation
     * @param row source row being read or displayed
     * @param view presentation node or object associated with the model
     * @param click mouse handler installed on the displayed result row
     * @param key keyboard event handler registered on the row
     */
    private record Entry<K, T>(GridRow<K, T> row, ResultRow view,
            EventHandler<MouseEvent> click, EventHandler<KeyEvent> key) {}

    /**
     * Creates the table results with column or tab header targeted by the interaction, scrollable or rendered portion below the header.
     *
     * @param header column or tab header targeted by the interaction
     * @param body scrollable or rendered portion below the header
     * @param columns column definitions in their declared order
     * @param factory creates a fresh instance when the owner needs it
     * @param headerScroll scroll pane containing the column headings
     * @param bodyScroll scroll pane containing the data rows
     * @param headerAccessory optional region displayed alongside the column headings
     */
    TableResults(
            HBox header,
            VBox body,
            List<ResultColumn> columns,
            Function<T, ResultRow> factory,
            javafx.scene.control.ScrollPane headerScroll,
            javafx.scene.control.ScrollPane bodyScroll,
            Region headerAccessory) {
        requireFx();
        this.header = header;
        this.body = body;
        this.headerAccessory = headerAccessory;
        this.factory = Objects.requireNonNull(factory);
        gestures = new ResultHeaderGestures(this, header, body);
        if (columns.isEmpty())
            throw new IllegalArgumentException("At least one column is required");
        for (var c : columns) {
            if (definitions.putIfAbsent(c.id(), c) != null)
                throw new IllegalArgumentException("Duplicate column ID");
            widths.put(c.id(), new ColumnWidth.Default());
        }
        order = List.copyOf(definitions.keySet());
        validateOrder(order);
        scrollAlignment = new ResultScrollAlignment(
                header, body, headerScroll, bodyScroll, headerAccessory != null);
        drawHeader();
        body.setOnMouseClicked(e -> {
            if (e.getTarget() == body && e.getButton() == MouseButton.PRIMARY) select(null);
        });
    }

    /** Controls the separators between adjacent result columns. */
    void enableColumnSeparators() {
        checkOpen();
        columnSeparators = true;
        drawHeader();
        applyWidths(widths);
    }

    /**
     * Exposes stable identity of the selected row for JavaFX observation and binding.
     *
     * @return observable stable identity of the selected row
     */
    public ReadOnlyObjectProperty<K> selectedKeyProperty() {
        return selectedKey.getReadOnlyProperty();
    }

    /**
     * Exposes model represented by the selected row for JavaFX observation and binding.
     *
     * @return observable model represented by the selected row
     */
    public ReadOnlyObjectProperty<T> selectedElementProperty() {
        return selectedElement.getReadOnlyProperty();
    }

    /**
     * Exposes stable identities included in the current selection for JavaFX observation and binding.
     *
     * @return observable stable identities included in the current selection
     */
    public ReadOnlyListProperty<K> selectedKeysProperty() { return keysView.getReadOnlyProperty(); }

    /** Only selected models currently visible and interactive are actionable.
     * @return observable models represented by the selected rows
     */
    public ReadOnlyListProperty<T> selectedElementsProperty() { return elementsView.getReadOnlyProperty(); }

    /**
     * Exposes grid selection observed by the fixture controller for JavaFX observation and binding.
     *
     * @return observable grid selection observed by the fixture controller
     */
    ReadOnlyObjectProperty<GridSelection<K, T>> selectionProperty() {
        return selection.getReadOnlyProperty();
    }

    /**
     * Reads policy for choosing one or several rows.
     *
     * @return policy for choosing one or several rows
     */
    public RowSelectionMode getSelectionMode() { return selectionMode; }

    /**
     * Updates policy for choosing one or several rows.
     *
     * @param mode policy controlling behavior for this request
     */
    public void setSelectionMode(RowSelectionMode mode) {
        checkOpen();
        selectionMode = Objects.requireNonNull(mode);
        if (mode == RowSelectionMode.NONE) select(null);
        else if (mode == RowSelectionMode.SINGLE && selectedKeys.size() > 1) select(selectedKey.get());
    }

    /** Cleanup failures are exposed separately: they do not roll back an already published page.
     * @return observable disposal failure
     */
    public ReadOnlyObjectProperty<RuntimeException> disposalFailureProperty() {
        return disposalFailure.getReadOnlyProperty();
    }

    /**
     * Exposes column identifiers in desired display order.
     *
     * @return column identifiers in desired display order
     */
    public List<String> columnOrder() {
        return order;
    }

    /**
     * Captures the widths of the currently configured columns.
     *
     * @return the widths of the currently configured columns
     */
    public Map<String, ColumnWidth> columnWidths() {
        return Map.copyOf(widths);
    }

    /**
     * Checks whether the identified column participates in the visible layout.
     *
     * @param id identifier used to look up this entry
     * @return whether the identified column participates in the visible layout
     */
    boolean isColumnVisible(String id) {
        checkOpen();
        if (!definitions.containsKey(id)) throw new IllegalArgumentException("Unknown column: " + id);
        return !hiddenColumns.contains(id);
    }

    /**
     * Changes visibility while retaining the column's position in the stored order.
     *
     * @param id identifier used to look up this entry
     * @param visible whether the target should participate in the displayed layout
     */
    void setColumnVisible(String id, boolean visible) {
        if (visible == isColumnVisible(id)) return;
        Node focus = header.getScene() == null ? null : header.getScene().getFocusOwner();
        boolean headerFocused = focus != null && descendant(header, focus);
        if (visible) hiddenColumns.remove(id);
        else hiddenColumns.add(id);
        drawHeader();
        applyWidths(widths);
        if (headerFocused && headerAccessory != null) headerAccessory.requestFocus();
    }

    /**
     * Lists visible column identifiers in their display order.
     *
     * @param ordering column identifiers in desired display order
     * @return visible column identifiers in their display order
     */
    private List<String> visibleOrder(List<String> ordering) {
        return ordering.stream().filter(id -> !hiddenColumns.contains(id)).toList();
    }

    /** Marks retained rows unavailable without disabling header/query controls.
     * @param interactive whether rows can receive user input
     */
    public void setRowsInteractive(boolean interactive) {
        checkOpen();
        rowsInteractive = interactive;
        body.setDisable(!interactive);
        markSelection();
    }

    /** Header requests are delegated to the coordinator, never applied locally.
     * @param handler callback invoked when the event occurs
     */
    public void setOnSortRequest(java.util.function.Consumer<String> handler) {
        checkOpen();
        sortRequest = Objects.requireNonNull(handler);
    }

    /**
     * Supplies context menus for column headers.
     *
     * @param factory creates a fresh instance when the owner needs it
     */
    void setHeaderMenuFactory(BiFunction<String, HBox, ContextMenu> factory) {
        checkOpen();
        headerMenuFactory = Objects.requireNonNull(factory);
    }

    /** Opt-in filter actions; clicking the icon never issues a sort request.
     * @param columns column definitions in their declared order
     * @param handler callback invoked when the event occurs
     */
    public void setFilterActions(
            Set<String> columns, java.util.function.BiConsumer<String, Node> handler) {
        checkOpen();
        if (!definitions.keySet().containsAll(columns))
            throw new IllegalArgumentException("Unknown filter column");
        filterColumns = Set.copyOf(columns);
        filterRequest = Objects.requireNonNull(handler);
        drawHeader();
    }

    /**
     * Updates existing header controls without recreating an open editor.
     * @param ids columns with active filters
     */
    public void setFilteredColumns(Set<String> ids) {
        checkOpen();
        if (filteredColumns.equals(ids)) return;
        filteredColumns = Set.copyOf(ids);
        refreshFilterLabels();
    }

    /** Updates accessible descriptions of filter buttons without detaching any open editor. */
    private void refreshFilterLabels() {
        for (Node cell : header.getChildren())
            if (cell instanceof HBox box)
                for (Node child : box.getChildren())
                    if (child instanceof Button button
                            && button.getStyleClass().contains("filter-button"))
                        markFilter(button, (String) cell.getUserData());
    }

    /** Language used for interaction controls owned by the renderer. */
    private Messages messages = DataGridMessages.forLocale(Locale.ENGLISH);

    /**
     * Refreshes translated header actions while retaining rows and selection.
     * @param messages catalog selected by the enclosing grid
     */
    void setMessages(Messages messages) {
        this.messages = messages;
        setSortKeys(sortKeys);
        refreshFilterLabels();
    }

    /**
     * Updates displayed sort indicators and their accessible labels.
     * @param keys current ordering, empty or a single column
     */
    public void setSortKeys(List<SortKey> keys) {
        checkOpen();
        if (keys.size() > 1 || keys.stream().anyMatch(k -> !definitions.containsKey(k.columnId())))
            throw new IllegalArgumentException("Unknown sort column");
        sortKeys = List.copyOf(keys);
        for (Node node : header.getChildren()) {
            HBox cell = (HBox) node;
            Label label = (Label) cell.getChildren().getFirst();
            label.setText(headerText((String) cell.getUserData()));
            label.setAccessibleText(messages.text("sortColumn", headerText((String) cell.getUserData())));
        }
    }

    /**
     * Resolves the header node associated with a column identifier.
     *
     * @param id identifier used to look up this entry
     * @return the header node associated with a column identifier
     */
    String columnHeader(String id) {
        return definitions.get(id).header();
    }

    /**
     * Resolves the label used to identify the tab header.
     *
     * @param id identifier used to look up this entry
     * @return the label used to identify the tab header
     */
    private String headerText(String id) {
        return columnHeader(id)
                + sortKeys.stream()
                        .filter(k -> k.columnId().equals(id))
                        .map(k -> k.direction() == SortKey.Direction.ASCENDING ? " ↑" : " ↓")
                        .findFirst()
                        .orElse("");
    }

    /**
     * Refreshes the accessible description and visual marker for a filter.
     * @param button filter action attached to the header
     * @param id column identifier
     */
    private void markFilter(Button button, String id) {
        boolean active = filteredColumns.contains(id);
        button.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("filtered"), active);
        button.setText(active ? "•" : "");
        button.setAccessibleText(
                messages.text(active ? "filterActive" : "filterColumn", definitions.get(id).header()));
        button.setTooltip(
                new Tooltip(
                        messages.text(active ? "filterActiveTip" : "filterColumn", definitions.get(id).header())));
    }

    /** Retains an off-page key while exposing no loaded selected element.
     * @param key stable identity of the affected result row
     */
    public void select(K key) {
        checkOpen();
        selectKeys(key == null ? List.of() : List.of(key));
    }

    /** Replaces selection, retaining off-page identities. The last key is the lead.
     * @param keys stable row identities to select or examine
     */
    public void selectKeys(Collection<? extends K> keys) {
        checkOpen();
        var next = new LinkedHashSet<K>();
        keys.forEach(key -> next.add(Objects.requireNonNull(key)));
        if (selectionMode == RowSelectionMode.NONE) next.clear();
        if (selectionMode == RowSelectionMode.SINGLE && next.size() > 1)
            throw new IllegalArgumentException("Multiple selection is disabled");
        selectedKeys.setAll(next);
        selectedKey.set(next.isEmpty() ? null : next.getLast());
        anchor = selectedKey.get();
        markSelection();
    }

    /**
     * Clears the selection for the indicated row key.
     *
     * @param key stable identity of the affected result row
     */
    public void deselect(K key) {
        checkOpen();
        var remaining = new ArrayList<>(selectedKeys);
        remaining.remove(key);
        selectKeys(remaining);
    }

    /**
     * Collects keys for rows currently represented by the result view.
     *
     * @return keys for rows currently represented by the result view
     */
    private List<K> visibleKeys() {
        var byRoot = new IdentityHashMap<Node, K>();
        entries.forEach(e -> byRoot.put(e.view().root(), e.row().key()));
        return body.getChildren().stream().filter(byRoot::containsKey).map(byRoot::get).toList();
    }

    /**
     * Applies a selection gesture to the result row.
     *
     * @param key stable identity of the affected result row
     * @param shortcut whether the platform shortcut modifier extends selection
     * @param shift whether Shift modifies the selection gesture
     */
    private void choose(K key, boolean shortcut, boolean shift) {
        if (!rowsInteractive || selectionMode == RowSelectionMode.NONE) return;
        if (selectionMode == RowSelectionMode.SINGLE) { select(key); return; }
        K previousAnchor = anchor;
        var next = new LinkedHashSet<K>();
        if (shortcut) next.addAll(selectedKeys);
        var visible = visibleKeys();
        int start = visible.indexOf(anchor), end = visible.indexOf(key);
        if (shift && start >= 0 && end >= 0) {
            next.addAll(visible.subList(Math.min(start, end), Math.max(start, end) + 1));
            next.remove(key);
            next.add(key);
        } else if (!shortcut || !next.remove(key)) next.add(key);
        selectKeys(next);
        anchor = shift && previousAnchor != null ? previousAnchor : key;
    }

    /**
     * Handles keyboard navigation or activation on the result surface.
     *
     * @param key stable identity of the affected result row
     * @param event input or lifecycle event delivered to the handler
     */
    private void keyPressed(K key, KeyEvent event) {
        // Embedded editors retain their own keyboard behavior.
        if (event.getTarget() != event.getSource() || !rowsInteractive
                || selectionMode == RowSelectionMode.NONE) return;
        var visible = visibleKeys();
        int index = visible.indexOf(key);
        if (event.getCode() == KeyCode.A && event.isShortcutDown()
                && selectionMode == RowSelectionMode.MULTIPLE) selectKeys(visible);
        else if (event.getCode() == KeyCode.ESCAPE) select(null);
        else if (event.getCode() == KeyCode.SPACE) choose(key, event.isShortcutDown(), event.isShiftDown());
        else {
            int next = switch (event.getCode()) {
                case UP -> Math.max(0, index - 1);
                case DOWN -> Math.min(visible.size() - 1, index + 1);
                case HOME -> 0;
                case END -> visible.size() - 1;
                default -> -1;
            };
            if (next < 0 || visible.isEmpty()) return;
            K target = visible.get(next);
            if (!event.isShortcutDown() || event.isShiftDown())
                choose(target, event.isShortcutDown(), event.isShiftDown());
            entries.stream().filter(e -> Objects.equals(e.row().key(), target))
                    .findFirst().ifPresent(e -> e.view().root().requestFocus());
        }
        event.consume();
    }

    /**
     * Stages fresh rows before replacing the visible page; failed construction preserves the old
     * page.
     * @param result outcome produced by the operation
     */
    public void show(List<GridRow<K, T>> result) {
        show(result, order, widths, groupingSetup());
    }

    /** Stages both fresh rows and complete layout, publishing neither on preparation failure.
     * @param result outcome produced by the operation
     * @param nextOrder column identifiers in desired display order
     * @param nextWidths column widths to use for the new result layout
     */
    public void show(
            List<GridRow<K, T>> result,
            List<String> nextOrder,
            Map<String, ColumnWidth> nextWidths) {
        show(result, nextOrder, nextWidths, groupingSetup());
    }

    /**
     * Installs the supplied rows into the results surface.
     *
     * @param result outcome produced by the operation
     * @param nextOrder column identifiers in desired display order
     * @param nextWidths column widths to use for the new result layout
     * @param nextGrouping grouping setup to use for the replacement result
     */
    public void show(
            List<GridRow<K, T>> result,
            List<String> nextOrder,
            Map<String, ColumnWidth> nextWidths,
            GroupingSetup nextGrouping) {
        checkOpen();
        validateGrouping(nextGrouping);
        var nextCaptured = GroupProjection.capture(result, groupColumns);
        var nextTree = GroupProjection.project(nextCaptured, nextGrouping.columns());
        var nextExpansion = new GroupExpansion(defaultCollapsed, inactiveHistoryLimit);
        nextExpansion.current(GroupProjection.paths(nextTree));
        nextExpansion.restore(nextGrouping.choices());
        nextOrder = List.copyOf(nextOrder);
        validateOrder(nextOrder);
        nextWidths = Map.copyOf(nextWidths);
        if (!nextWidths.keySet().equals(definitions.keySet()))
            throw new IllegalArgumentException("Width mapping must match columns");
        Map<String, ColumnWidth> preparedWidths = new LinkedHashMap<>();
        for (var c : definitions.values()) {
            var width = nextWidths.get(c.id());
            preparedWidths.put(
                    c.id(),
                    width instanceof ColumnWidth.Explicit e
                            ? new ColumnWidth.Explicit(
                                    Math.clamp(e.value(), c.minimumWidth(), c.maximumWidth()))
                            : width);
        }
        var visibleOrder = visibleOrder(nextOrder);
        var nextHeader = headerNodes(visibleOrder, preparedWidths);
        result = List.copyOf(result);
        Set<K> keys = new HashSet<>();
        for (var row : result)
            if (!keys.add(row.key())) throw new IllegalArgumentException("Duplicate row key");
        List<Entry<K, T>> next = new ArrayList<>();
        Set<Node> roots = Collections.newSetFromMap(new IdentityHashMap<>());
        try {
            for (var row : result) {
                ResultRow view =
                        Objects.requireNonNull(
                                factory.apply(row.model()), "Row factory returned null");
                // Never dispose a live row accidentally returned by a faulty factory.
                if (view.root().getParent() != null || !roots.add(view.root()))
                    throw new IllegalArgumentException(
                            "Row factory must create detached fresh rows");
                EventHandler<MouseEvent> click =
                        e -> {
                            if (e.getButton() == MouseButton.PRIMARY)
                                choose(row.key(), e.isShortcutDown(), e.isShiftDown());
                            if (e.getButton() == MouseButton.PRIMARY
                                    && (e.getTarget() == view.root() || e.getTarget() instanceof Label))
                                view.root().requestFocus();
                        };
                EventHandler<KeyEvent> key = e -> keyPressed(row.key(), e);
                next.add(new Entry<>(row, view, click, key));
                validateRow(view);
                view.root().getStyleClass().add("result-row");
                layoutRow(view, visibleOrder, preparedWidths);
                view.root().addEventHandler(MouseEvent.MOUSE_CLICKED, click);
                view.root().setFocusTraversable(true);
                view.root().addEventHandler(KeyEvent.KEY_PRESSED, key);
            }
        } catch (RuntimeException failure) {
            release(next);
            throw failure;
        }
        var old = entries;
        entries = List.copyOf(next);
        order = nextOrder;
        widths.clear();
        widths.putAll(preparedWidths);
        replaceHeader(nextHeader);
        captured = nextCaptured;
        groupTree = nextTree;
        grouping = nextGrouping.columns();
        expansion = nextExpansion;
        disclosure.clear();
        drawGroups();
        release(old);
    }

    /** Changes header and mapped row order atomically after validating fixed positions.
     * @param ids stable identifiers in their requested order
     */
    public void setColumnOrder(List<String> ids) {
        checkOpen();
        ids = List.copyOf(ids);
        validateOrder(ids);
        order = ids;
        drawHeader();
        applyWidths(widths);
        layoutCommitted.run();
    }

    /**
     * Returns the applied width; explicit widths are clamped to current limits, preserving
     * default-vs-explicit intent.
     * @param id identifier used to look up this entry
     * @param width extent in logical pixels
     * @return effective width in logical pixels after applying the column constraints
     */
    public double setColumnWidth(String id, ColumnWidth width) {
        checkOpen();
        ResultColumn c = Objects.requireNonNull(definitions.get(id), "Unknown column");
        Objects.requireNonNull(width);
        double applied =
                width instanceof ColumnWidth.Explicit e
                        ? Math.clamp(e.value(), c.minimumWidth(), c.maximumWidth())
                        : c.defaultWidth();
        widths.put(
                id,
                width instanceof ColumnWidth.Explicit ? new ColumnWidth.Explicit(applied) : width);
        applyWidths(widths);
        layoutCommitted.run();
        return applied;
    }

    /**
     * Checks that the requested order refers to the declared columns.
     *
     * @param ids stable identifiers in their requested order
     */
    private void validateOrder(List<String> ids) {
        if (ids.size() != definitions.size() || !new HashSet<>(ids).equals(definitions.keySet()))
            throw new IllegalArgumentException("Order must contain each column exactly once");
        for (int i = 0; i < ids.size(); i++) {
            int fixed = definitions.get(ids.get(i)).fixedPosition();
            if (fixed >= 0 && fixed != i)
                throw new IllegalArgumentException("Fixed column displaced");
        }
    }

    /**
     * Checks a row against the result table's declared schema.
     *
     * @param view presentation node or object associated with the model
     */
    private void validateRow(ResultRow view) {
        if (!view.root().getPadding().equals(javafx.geometry.Insets.EMPTY))
            throw new IllegalArgumentException(
                    "Result row padding must be zero; put padding inside mapped fields");
        if (!view.fields().keySet().equals(definitions.keySet()))
            throw new IllegalArgumentException("Row mapping must match columns");
        Set<Node> nodes = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var field : view.fields().values())
            if (!nodes.add(field) || field.getParent() != view.root())
                throw new IllegalArgumentException(
                        "Mapped fields must be distinct direct children");
    }

    /**
     * Computes the displayed width for a result column.
     *
     * @param id identifier used to look up this entry
     * @return the displayed width for a result column
     */
    double width(String id) {
        return width(id, widths);
    }

    /**
     * Computes the displayed width for a result column.
     *
     * @param id identifier used to look up this entry
     * @param sizes dimensions to retain or restore for this layout
     * @return the displayed width for a result column
     */
    private double width(String id, Map<String, ColumnWidth> sizes) {
        return sizes.get(id) instanceof ColumnWidth.Explicit e
                ? e.value()
                : definitions.get(id).defaultWidth();
    }

    /** Updates the column headers for the current result layout. */
    private void drawHeader() {
        replaceHeader(headerNodes(visibleOrder(order), widths));
    }

    /**
     * Updates the column headers for the current result layout.
     *
     * @param cells header nodes in the order in which they should appear
     */
    private void replaceHeader(List<Node> cells) {
        if (headerMenu != null) {
            headerMenu.hide();
            headerMenu = null;
        }
        header.getChildren().setAll(cells);
    }

    /**
     * Builds header cells for the visible columns in their current order.
     * @param ordering ordered visible column IDs
     * @param sizes width settings by column ID
     * @return localized, interactive header cells
     */
    private List<Node> headerNodes(List<String> ordering, Map<String, ColumnWidth> sizes) {
        List<Node> nodes = new ArrayList<>();
        for (String id : ordering) {
            Label label = new Label(headerText(id));
            label.getStyleClass().add("column-header");
            HBox cell = new HBox(label);
            cell.getStyleClass().add("column-cell");
            cell.setUserData(id);
            HBox.setHgrow(label, javafx.scene.layout.Priority.ALWAYS);
            label.setMaxWidth(Double.MAX_VALUE);
            label.setFocusTraversable(true);
            label.setAccessibleRole(javafx.scene.AccessibleRole.BUTTON);
            label.setAccessibleText(messages.text("sortColumn", headerText(id)));
            label.setOnKeyPressed(event -> {
                if (event.getCode() == javafx.scene.input.KeyCode.ENTER
                        || event.getCode() == javafx.scene.input.KeyCode.SPACE) {
                    sortRequest.accept(id);
                    event.consume();
                }
            });
            if (filterColumns.contains(id)) {
                SVGPath icon = new SVGPath();
                icon.setContent("M0 0 H14 L9 6 V12 L5 14 V6 Z");
                icon.getStyleClass().add("filter-icon");
                Button button = new Button("", icon);
                button.getStyleClass().add("filter-button");
                markFilter(button, id);
                button.setOnAction(e -> filterRequest.accept(id, button));
                button.addEventHandler(MouseEvent.MOUSE_CLICKED, MouseEvent::consume);
                cell.getChildren().add(button);
            }
            Region handle = new Region();
            handle.getStyleClass().add("column-resize");
            handle.setMinWidth(9);
            handle.setPrefWidth(9);
            handle.setMaxWidth(9);
            handle.setCursor(javafx.scene.Cursor.E_RESIZE);
            cell.getChildren().add(handle);
            if (columnSeparators && !id.equals(ordering.getLast()))
                cell.getChildren().add(ResultColumnSeparators.forHeader(cell));
            gestures.header(cell, label, handle, id, () -> sortRequest.accept(id));
            cell.setOnContextMenuRequested(event -> {
                if (headerMenuFactory == null) return;
                if (headerMenu != null) headerMenu.hide();
                headerMenu = headerMenuFactory.apply(id, cell);
                if (event.isKeyboardTrigger()) headerMenu.show(cell, Side.BOTTOM, 0, 0);
                else headerMenu.show(cell, event.getScreenX(), event.getScreenY());
                event.consume();
            });
            size(cell, width(id, sizes));
            nodes.add(cell);
        }
        return nodes;
    }

    /**
     * Adjusts the dimensions of the result presentation.
     *
     * @param region JavaFX region whose size is to be constrained
     * @param width extent in logical pixels
     */
    private static void size(Region region, double width) {
        region.setMinWidth(width);
        region.setPrefWidth(width);
        region.setMaxWidth(width);
    }

    /**
     * Lays out cells using the current visible column widths.
     *
     * @param view presentation node or object associated with the model
     * @param ordering column identifiers in desired display order
     * @param sizes dimensions to retain or restore for this layout
     */
    private void layoutRow(ResultRow view, List<String> ordering, Map<String, ColumnWidth> sizes) {
        Set<Region> fields = Collections.newSetFromMap(new IdentityHashMap<>());
        fields.addAll(view.fields().values());
        List<Node> children = new ArrayList<>();
        for (String id : ordering) {
            Region field = view.fields().get(id);
            size(field, width(id, sizes));
            children.add(field);
        }
        ResultColumnSeparators separators = null;
        for (Node child : view.root().getChildren()) {
            if (child instanceof ResultColumnSeparators existing) separators = existing;
            else if (!fields.contains(child)) children.add(child);
        }
        if (columnSeparators) {
            if (separators == null || !separators.matchesColumnCount(ordering.size()))
                separators = new ResultColumnSeparators(view.root(), ordering.size());
            separators.position(ordering.stream().mapToDouble(id -> width(id, sizes)).toArray());
            children.add(separators);
        }
        view.root().setSpacing(0);
        if (!view.root().getChildren().equals(children)) {
            Node focus =
                    view.root().getScene() == null ? null : view.root().getScene().getFocusOwner();
            boolean restore = focus != null && descendant(view.root(), focus);
            view.root().getChildren().setAll(children);
            if (restore) {
                if (descendant(view.root(), focus)) focus.requestFocus();
                else view.root().requestFocus();
            }
        }
    }

    /** Updates selection styling on the displayed rows. */
    private void markSelection() {
        T loaded = null;
        List<T> actionable = new ArrayList<>();
        Set<K> keys = new HashSet<>(selectedKeys);
        for (var e : entries) {
            boolean selected = keys.contains(e.row().key());
            e.view()
                    .root()
                    .pseudoClassStateChanged(
                            javafx.css.PseudoClass.getPseudoClass("selected"), selected);
            e.view().root().getStyleClass().remove("selected");
            if (selected) {
                e.view().root().getStyleClass().add("selected");
                if (rowsInteractive && e.view().root().getParent() == body) {
                    actionable.add(e.row().model());
                    if (Objects.equals(selectedKey.get(), e.row().key())) loaded = e.row().model();
                }
            }
        }
        selectedElement.set(rowsInteractive ? loaded : null);
        selectedElements.setAll(actionable);

        GridSelection<K, T> snapshot = new GridSelection<>(
                selectedKeys, selectedElements, selectedKey.get(), selectedElement.get());
        if (!snapshot.sameSelection(selection.get())) selection.set(snapshot);
    }

    /**
     * Registers the callback used when a layout edit commits.
     *
     * @param handler callback invoked when the event occurs
     */
    public void setOnLayoutCommitted(Runnable handler) {
        layoutCommitted = Objects.requireNonNull(handler);
    }

    /**
     * Registers the consumer of interaction feedback messages.
     *
     * @param handler callback invoked when the event occurs
     */
    public void setOnInteractionMessage(java.util.function.Consumer<String> handler) {
        interactionMessage = Objects.requireNonNull(handler);
    }

    /**
     * Publishes an interaction message to the registered consumer.
     *
     * @param text characters read or displayed by the operation
     */
    void message(String text) {
        interactionMessage.accept(text);
    }

    /**
     * Supplies the column definitions used for rendering.
     *
     * @return the column definitions used for rendering
     */
    List<ResultColumn> definitions() {
        return List.copyOf(definitions.values());
    }

    /**
     * Exposes event handling for sorting, grouping and reordering column headers.
     *
     * @return event handling for sorting, grouping and reordering column headers
     */
    ResultHeaderGestures gestures() {
        return gestures;
    }

    /**
     * Checks the available mappings before grouping by a column.
     *
     * @param id identifier used to look up this entry
     * @return {@code true} when {@code groupingEnabled && groupColumns.stream().anyMatch((c)->c.id().equals(id))} evaluates to true
     */
    boolean canGroup(String id) {
        return groupingEnabled && groupColumns.stream().anyMatch(c -> c.id().equals(id));
    }

    /**
     * Reports the columns selected for grouping in nesting order.
     *
     * @return ordered group definitions and expansion state
     */
    public List<String> groupingColumns() {
        return grouping;
    }

    /**
     * Reports whether the results currently use grouped presentation.
     *
     * @return whether the results currently use grouped presentation
     */
    public boolean groupingEnabled() {
        return groupingEnabled;
    }

    /**
     * Captures the grouping columns and expansion choices.
     *
     * @return the grouping columns and expansion choices
     */
    public GroupingSetup groupingSetup() {
        return new GroupingSetup(grouping, expansion.snapshot());
    }

    /**
     * Applies the grouping behavior to the result presentation.
     *
     * @param columns column definitions in their declared order
     * @param enabled whether to activate this behavior
     * @param defaults settings to use when no explicit override is present
     * @param collapsed whether the group is collapsed to its tab rail
     * @param historyLimit maximum number of inactive expansion decisions retained
     */
    public void configureGrouping(
            List<GroupColumn<T>> columns,
            boolean enabled,
            List<String> defaults,
            boolean collapsed,
            int historyLimit) {
        checkOpen();
        if (!entries.isEmpty())
            throw new IllegalStateException("Configure grouping before first publication");
        if (historyLimit < 0
                || !definitions
                        .keySet()
                        .containsAll(columns.stream().map(GroupColumn::id).toList()))
            throw new IllegalArgumentException("Unknown group column or invalid history limit");
        var snapshot = GroupProjection.<K, T>capture(List.of(), columns);
        GroupProjection.project(snapshot, defaults);
        groupColumns = List.copyOf(columns);
        captured = snapshot;
        groupingEnabled = enabled;
        grouping = List.copyOf(defaults);
        defaultCollapsed = collapsed;
        inactiveHistoryLimit = historyLimit;
        expansion = new GroupExpansion(collapsed, historyLimit);
        drawGroups();
    }

    /**
     * Checks grouping columns against the supplied mappings.
     *
     * @param setup grid configuration to apply or persist
     */
    public void validateGrouping(GroupingSetup setup) {
        Set<String> ids =
                groupColumns.stream()
                        .map(GroupColumn::id)
                        .collect(java.util.stream.Collectors.toSet());
        if (!ids.containsAll(setup.columns()))
            throw new IllegalArgumentException("Column has no grouping mapping");
        for (var choice : setup.choices())
            for (var part : choice.path().segments()) {
                var column =
                        groupColumns.stream()
                                .filter(c -> c.id().equals(part.columnId()))
                                .findFirst()
                                .orElseThrow(() ->
                                        new IllegalArgumentException(
                                                "Unknown group path column; provide migration"));
                column.validate(part.value());
            }
    }

    /**
     * Applies the ordered columns that define the group hierarchy.
     *
     * @param ids stable identifiers in their requested order
     */
    public void setGroupingColumns(List<String> ids) {
        checkOpen();
        var setup = new GroupingSetup(ids, expansion.snapshot());
        validateGrouping(setup);
        var next = GroupProjection.project(captured, ids);
        grouping = setup.columns();
        groupTree = next;
        expansion.current(GroupProjection.paths(next));
        drawGroups();
        layoutCommitted.run();
    }

    /** Refresh mapping snapshots only after an explicit application data-update signal. */
    public void regroup() {
        checkOpen();
        var next = GroupProjection.capture(entries.stream().map(Entry::row).toList(), groupColumns);
        var tree = GroupProjection.project(next, grouping);
        captured = next;
        groupTree = tree;
        expansion.current(GroupProjection.paths(tree));
        drawGroups();
    }

    /**
     * Enables or disables grouping in the results view.
     *
     * @param enabled whether to activate this behavior
     */
    public void setGroupingEnabled(boolean enabled) {
        checkOpen();
        groupingEnabled = enabled;
        drawGroups();
    }

    /** Restores the default expansion choice for group headings. */
    public void resetExpansion() {
        checkOpen();
        expansion.reset();
        drawGroups();
        layoutCommitted.run();
    }

    /**
     * Updates the expansion choice for the specified group path.
     *
     * @param path location or hierarchy used to identify the target
     * @param expanded whether to show the group's children
     */
    public void setExpanded(GroupPath path, boolean expanded) {
        checkOpen();
        if (!GroupProjection.paths(groupTree).contains(path))
            throw new IllegalArgumentException("Group is not on current page");
        Node focus = body.getScene() == null ? null : body.getScene().getFocusOwner();
        boolean hidesFocus = !expanded && focus != null && descendantContainsFocus(path, focus);
        expansion.set(path, expanded);
        drawGroups();
        if (hidesFocus) disclosure.get(path).requestFocus();
        layoutCommitted.run();
    }

    /**
     * Checks whether focus is inside the supplied subtree.
     *
     * @param path location or hierarchy used to identify the target
     * @param focus node or focus policy used for activation
     * @return whether focus is inside the supplied subtree
     */
    private boolean descendantContainsFocus(GroupPath path, Node focus) {
        for (var row : entries) {
            if (!descendant(row.view().root(), focus)) continue;
            var values =
                    captured.rows().stream()
                            .filter(r -> Objects.equals(r.row().key(), row.row().key()))
                            .findFirst()
                            .orElseThrow()
                            .values();
            return path.segments().stream()
                    .allMatch(p -> Objects.equals(values.get(p.columnId()).key(), p.value()));
        }
        return disclosure.entrySet().stream()
                .anyMatch(e ->
                        descendant(e.getValue(), focus)
                                && e.getKey().segments().size() > path.segments().size()
                                && e.getKey()
                                        .segments()
                                        .subList(0, path.segments().size())
                                        .equals(path.segments()));
    }

    /**
     * Checks the scene-graph ancestry of the supplied node.
     *
     * @param ancestor enclosing node whose subtree is searched
     * @param node scene-graph node participating in the operation
     * @return whether the node belongs to the ancestor's subtree
     */
    private static boolean descendant(Node ancestor, Node node) {
        for (Node current = node; current != null; current = current.getParent())
            if (current == ancestor) return true;
        return false;
    }

    /** Projects group headings and their visible descendants into the result surface. */
    private void drawGroups() {
        Node focus = body.getScene() == null ? null : body.getScene().getFocusOwner();
        boolean restoreFocus = focus != null && descendant(body, focus);
        GroupPath focusedPath = restoreFocus ? focusPath(focus) : null;
        disclosure.keySet().retainAll(new HashSet<>(GroupProjection.paths(groupTree)));
        List<Node> nodes = new ArrayList<>();
        Map<K, Node> rows = new HashMap<>();
        entries.forEach(e -> rows.put(e.row().key(), e.view().root()));
        if (!groupingEnabled || grouping.isEmpty())
            entries.forEach(e -> nodes.add(e.view().root()));
        else appendGroups(nodes, groupTree, rows);
        if (!body.getChildren().equals(nodes)) body.getChildren().setAll(nodes);
        if (restoreFocus) {
            if (descendant(body, focus)) focus.requestFocus();
            else {
                Button destination = null;
                if (focusedPath != null)
                    for (int level = 1; level <= focusedPath.segments().size(); level++) {
                        var candidate =
                                disclosure.get(
                                        new GroupPath(focusedPath.segments().subList(0, level)));
                        if (candidate != null && candidate.getParent() == body)
                            destination = candidate;
                        if (candidate != null
                                && !expansion.expanded(
                                        new GroupPath(focusedPath.segments().subList(0, level))))
                            break;
                    }
                if (destination != null) destination.requestFocus();
                else if (!header.getChildren().isEmpty())
                    ((HBox) header.getChildren().getFirst())
                            .getChildren()
                            .getFirst()
                            .requestFocus();
                else if (headerAccessory != null) headerAccessory.requestFocus();
            }
        }
        resizeGroupHeadings();
        markSelection();
    }

    /**
     * Finds the group heading or ancestor path associated with the focused content.
     *
     * @param focus node or focus policy used for activation
     * @return group path associated with the focused node, if any
     */
    private GroupPath focusPath(Node focus) {
        for (var entry : entries)
            if (descendant(entry.view().root(), focus) && !grouping.isEmpty()) {
                var values =
                        captured.rows().stream()
                                .filter(r -> Objects.equals(r.row().key(), entry.row().key()))
                                .findFirst()
                                .orElseThrow()
                                .values();
                return new GroupPath(
                        grouping.stream()
                                .map(id -> new GroupPath.Segment(id, values.get(id).key()))
                                .toList());
            }
        return disclosure.entrySet().stream()
                .filter(e -> descendant(e.getValue(), focus))
                .map(Map.Entry::getKey)
                .findFirst()
                .orElse(null);
    }

    /**
     * Projects group headings and their visible descendants into the result surface.
     *
     * @param nodes subtrees used to build or inspect the grouped result
     * @param groups groups involved in layout or projection
     * @param rows rows participating in this result
     */
    private void appendGroups(
            List<Node> nodes, List<GroupProjection.Node<K, T>> groups, Map<K, Node> rows) {
        for (var group : groups) {
            Button button =
                    disclosure.computeIfAbsent(
                            group.path(),
                            path -> {
                                Button control =
                                        new Button() {
                                            @Override
                                            public Object queryAccessibleAttribute(
                                                    javafx.scene.AccessibleAttribute attribute,
                                                    Object... parameters) {
                                                if (attribute
                                                        == javafx.scene.AccessibleAttribute
                                                                .EXPANDED)
                                                    return expansion.expanded(path);
                                                if (attribute
                                                        == javafx.scene.AccessibleAttribute.LEAF)
                                                    return false;
                                                return super.queryAccessibleAttribute(
                                                        attribute, parameters);
                                            }
                                        };
                                control.setAccessibleRole(javafx.scene.AccessibleRole.TREE_ITEM);
                                control.getStyleClass().add("group-heading");
                                control.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
                                control.setOnAction(
                                        e -> setExpanded(path, !expansion.expanded(path)));
                                control.setOnKeyPressed(e -> {
                                    if (e.getCode() == javafx.scene.input.KeyCode.LEFT) {
                                        setExpanded(path, false);
                                        e.consume();
                                    }
                                    if (e.getCode() == javafx.scene.input.KeyCode.RIGHT) {
                                        setExpanded(path, true);
                                        e.consume();
                                    }
                                });
                                return control;
                            });
            String id = group.path().segments().getLast().columnId();
            boolean open = expansion.expanded(group.path());
            button.setText(
                    (open ? "▾ " : "▸ ")
                            + definitions.get(id).header()
                            + ": "
                            + group.label()
                            + " — "
                            + group.count()
                            + " records");
            button.setAccessibleText(
                    definitions.get(id).header()
                            + ": "
                            + group.label()
                            + ", "
                            + group.count()
                            + " records, "
                            + (open ? "expanded" : "collapsed"));
            button.setPadding(
                    new javafx.geometry.Insets(
                            6, 8, 6, 8 + 24 * (group.path().segments().size() - 1)));
            button.notifyAccessibleAttributeChanged(javafx.scene.AccessibleAttribute.EXPANDED);
            nodes.add(button);
            if (open) {
                if (group.children().isEmpty())
                    group.rows().forEach(row -> nodes.add(rows.get(row.key())));
                else appendGroups(nodes, group.children(), rows);
            }
        }
    }

    /** Adjusts heading widths after a column or viewport resize. */
    private void resizeGroupHeadings() {
        resizeGroupHeadings(visibleOrder(order), widths);
    }

    /**
     * Adjusts heading widths after a column or viewport resize.
     *
     * @param visible whether the target should participate in the displayed layout
     * @param sizes dimensions to retain or restore for this layout
     */
    private void resizeGroupHeadings(List<String> visible, Map<String, ColumnWidth> sizes) {
        double total = visible.stream().mapToDouble(id -> width(id, sizes)).sum();
        disclosure.values().forEach(
                button -> size(button, visible.isEmpty() ? Region.USE_COMPUTED_SIZE : total));
    }

    /**
     * Updates the displayed preview while a column is resized.
     *
     * @param id identifier used to look up this entry
     * @param value proposed width to apply to the column preview
     */
    void previewWidth(String id, ColumnWidth value) {
        var next = new LinkedHashMap<>(widths);
        next.put(id, value);
        applyWidths(next);
    }

    /**
     * Applies the committed width of each visible column.
     *
     * @param sizes dimensions to retain or restore for this layout
     */
    private void applyWidths(Map<String, ColumnWidth> sizes) {
        for (Node node : header.getChildren())
            size((Region) node, width((String) node.getUserData(), sizes));
        var visible = visibleOrder(order);
        entries.forEach(e -> layoutRow(e.view(), visible, sizes));
        resizeGroupHeadings(visible, sizes);
    }

    /**
     * Releases handlers and nodes owned by a displayed row.
     *
     * @param retired row entries whose input handlers and resources must be released
     */
    private void release(List<Entry<K, T>> retired) {
        RuntimeException aggregate = null;
        for (var e : retired) {
            e.view().root().removeEventHandler(MouseEvent.MOUSE_CLICKED, e.click());
            e.view().root().removeEventHandler(KeyEvent.KEY_PRESSED, e.key());
            try {
                e.view().dispose().run();
            } catch (RuntimeException failure) {
                if (aggregate == null) aggregate = new IllegalStateException("Row disposal failed");
                aggregate.addSuppressed(failure);
            }
        }
        if (aggregate != null) disposalFailure.set(aggregate);
    }

    /** Rejects calls from outside the JavaFX application thread. */
    private static void requireFx() {
        if (!Platform.isFxApplicationThread())
            throw new IllegalStateException("Use the JavaFX application thread");
    }

    /** Rejects an operation when the view has already been released. */
    private void checkOpen() {
        requireFx();
        if (closed) throw new IllegalStateException("Result renderer is closed");
    }

    /** {@inheritDoc} */
    @Override
    public void close() {
        requireFx();
        if (closed) return;
        closed = true;
        var old = entries;
        entries = List.of();
        body.getChildren().clear();
        replaceHeader(List.of());
        body.setOnMouseClicked(null);
        selectedKey.set(null);
        selectedElement.set(null);
        selectedKeys.clear();
        selectedElements.clear();
        selection.set(GridSelection.empty());
        anchor = null;
        captured = GroupProjection.capture(List.of(), List.of());
        groupTree = List.of();
        disclosure.clear();
        expansion.reset();
        gestures.close();
        scrollAlignment.close();
        release(old);
    }
}
