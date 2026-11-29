package de.neitzel.fx.view;

import de.neitzel.fx.grid.filter.*;
import de.neitzel.grid.*;
import de.neitzel.fx.i18n.Messages;

import javafx.application.Platform;
import javafx.beans.DefaultProperty;
import javafx.beans.property.*;
import javafx.collections.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.shape.SVGPath;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/**
 * Local/external data grid coordinator and paging presentation. Construct and use on the FX thread.
 * No query runs until load/refresh or an explicit query change, allowing configuration before first
 * load. The application owns the source and executor. Closing releases only this grid's requests
 * and rows.
 * @param <K> stable row key type
 * @param <T> row model type
 */
@DefaultProperty("columns")
public final class DataGrid<K, T> extends VBox implements AutoCloseable {
    /** Labels, accessible names and status messages local to this grid. */
    private final Messages messages = DataGridMessages.forLocale(Locale.ENGLISH);
    /** Validated SQL table name underlying this data source. */
    private final Table table = new Table();
    /** Component projecting result rows into JavaFX nodes. */
    private TableResults<K, T> renderer;
    /** Coordinator shared by {@code initialize()} and {@code initialize()}. */
    private GridCoordinator<K, T> coordinator;
    /** Current immutable operation status. */
    private final ReadOnlyObjectWrapper<GridCoordinator.State<K, T>> state =
            new ReadOnlyObjectWrapper<>();
    /** Announces the current query state, page and visible result count. */
    private final Label status = new Label(messages.text("idle"));
    /** Navigates to the first result page. */
    private final Button first = pagingButton("first", "M0 0 H2 V14 H0 Z M4 7 L16 0 V14 Z");
    /** Navigates to the preceding result page. */
    private final Button previous = pagingButton("previous", "M2 7 L14 0 V14 Z");
    /** Navigates to the next available result page. */
    private final Button next = pagingButton("next", "M2 0 L14 7 L2 14 Z");
    /** Navigates to the last page when the total size is known. */
    private final Button last = pagingButton("last", "M0 0 L12 7 L0 14 Z M14 0 H16 V14 H14 Z");
    /** Retries a failed request. */
    private final Button retry = actionButton("retry", "M2 8 A6 6 0 1 1 5 13 M2 3 V8 H7");
    /** Reloads the current page with its applied query. */
    private final Button refresh = actionButton("refresh", "M14 7 A6 6 0 1 0 13 11 M14 2 V7 H9");
    /** Maximum number of rows in one bounded page. */
    private final ComboBox<String> pageSize = new ComboBox<>();
    /** Starting value before interaction or restore. */
    private GridQuery initial;
    /** Column definitions shared by {@code initialize()} and {@code configureSetups()}. */
    private List<ResultColumn> columnDefinitions;
    /** Setup definition shared by {@code configureSetups()} and {@code snapshotSetup()}. */
    private GridDefinition setupDefinition;
    /** Setup migrations shared by {@code configureSetups()} and {@code restoreSetup()}. */
    private Map<Integer, java.util.function.UnaryOperator<GridSetup>> setupMigrations = Map.of();
    /** Adjustments needed to restore the saved setup against the current schema. */
    private final ReadOnlyObjectWrapper<List<String>> restorationAdjustments =
            new ReadOnlyObjectWrapper<>(List.of());
    /** Filter columns shared by {@code headerMenu()} and {@code configureFilter()}. */
    private final Map<String, FilterColumn> filterColumns = new LinkedHashMap<>();
    /** Built-in or application-provided registry used when opening a column filter. */
    private FilterEditors filterEditors = FilterEditors.builtIns(Set.of(), messages);
    /** Default checklist shared by {@code configureFilter()} and {@code openFilter()}. */
    private FilterColumn.Checklist defaultChecklist = FilterColumn.Checklist.DISABLED;
    /** Filter popup options used by {@code openFilter()}. */
    private FilterPopup.Options filterPopupOptions = FilterPopup.Options.defaults();
    /** Filter popup shared by {@code openFilter()} and {@code closeFilter()}. */
    private FilterPopup filterPopup;
    /** Observable filter disposal failure exposed to JavaFX bindings. */
    private final ReadOnlyObjectWrapper<RuntimeException> filterDisposalFailure =
            new ReadOnlyObjectWrapper<>();
    /** Updating shared by {@code initialize()} and {@code updateControls()}. */
    private boolean updating;
    /** Set after the owner releases its resources. */
    private boolean closed;
    /** Visible source version used by {@code changed()}. */
    private long visibleSourceVersion;
    /** Pending alert shared by {@code changed()} and {@code confirmAll()}. */
    private Alert pendingAlert;
    /** Alert generation shared by {@code changed()} and {@code confirmAll()}. */
    private long alertGeneration;

    /** Grouping bar shared by {@code initialize()} and {@code drawGroupingBar()}. */
    private final HBox groupingBar = new HBox(8);
    /** Filter summary shared by {@code initialize()} and {@code updateControls()}. */
    private final HBox filterSummary = new HBox(8);
    /** Active filters shared by {@code initialize()} and {@code updateControls()}. */
    private final Label activeFilters = new Label();
    /** Interaction status shared by {@code initialize()} and {@code regroup()}. */
    private final Label interactionStatus = new Label();
    /** Opens layout and filter actions, including any attached persistence commands. */
    private final MenuButton setupMenu = new MenuButton();
    /** Column menu shared by {@code initialize()} and {@code updateColumnMenu()}. */
    private final MenuButton columnMenu = new MenuButton();
    /** Observable column visibility revision exposed to JavaFX bindings. */
    private final ReadOnlyLongWrapper columnVisibilityRevision = new ReadOnlyLongWrapper();
    /** Revision identifying the last committed grid state. */
    private final ReadOnlyLongWrapper committedRevision = new ReadOnlyLongWrapper();
    /** Default grouping shared by {@code restoreSetup()} and {@code configureGrouping()}. */
    private List<String> defaultGrouping = List.of();
    /** Developer defaults shared by {@code developerDefaults()} and {@code configureGrouping()}. */
    private GridSetup developerDefaults;
    /** Has published shared by {@code changed()} and {@code configureDefaults()}. */
    private boolean hasPublished;
    /** Restored publication shared by {@code restoreSetup()} and {@code changed()}. */
    private boolean restoredPublication;
    /** Last published query used by {@code changed()}. */
    private GridQuery lastPublishedQuery;
    /** Restore serial shared by {@code restoreSetup()} and {@code restoreSetupAsync()}. */
    private long restoreSerial;
    /** Last restored serial shared by {@code restoreSetup()} and {@code awaitOperation()}. */
    private long lastRestoredSerial;
    /** Persistence attachment exercised by this fixture. */
    private GridPersistenceAttachment<K, T> attachment;
    /** Column settings shared by {@code initialize()} and {@code close()}. */
    private GridColumnSettings<K, T> columnSettings;

    /**
     * Creates a named, outlined action button using a grid message key.
     * @param key message key for tooltip and accessible name
     * @param path SVG icon path
     * @return localized action button
     */
    private Button actionButton(String key, String path) {
        var button = new Button();
        de.neitzel.fx.control.ActionIcon.install(button, messages.text(key), path);
        bindIcon(button, key);
        return button;
    }

    /**
     * Creates a filled paging icon with a localized tooltip and accessible name.
     * @param key message key for the paging direction
     * @param path SVG icon path
     * @return localized page navigation button
     */
    private Button pagingButton(String key, String path) {
        var button = new Button();
        var icon = new SVGPath();
        icon.setContent(path);
        icon.fillProperty().bind(button.textFillProperty());
        var graphic = new StackPane(icon);
        graphic.setMinSize(18, 16);
        graphic.setPrefSize(18, 16);
        graphic.setMaxSize(18, 16);
        graphic.setMouseTransparent(true);
        button.setGraphic(graphic);
        button.setMinSize(36, 30);
        button.setTooltip(new Tooltip());
        bindIcon(button, key);
        return button;
    }

    /** Declaration shared by {@code itemsProperty()} and {@code sourceProperty()}. */
    private final DataGridDeclaration<K, T> declaration = new DataGridDeclaration<>(this);
    /** Grid selection observed by the fixture controller. */
    private final ReadOnlyObjectWrapper<GridSelection<K, T>> selection =
            new ReadOnlyObjectWrapper<>(GridSelection.empty());
    /** Stable identity of the selected row. */
    private final ReadOnlyObjectWrapper<K> selectedKey = new ReadOnlyObjectWrapper<>();
    /** Model represented by the selected row. */
    private final ReadOnlyObjectWrapper<T> selectedElement = new ReadOnlyObjectWrapper<>();
    /** Stable identities included in the current selection. */
    private final ReadOnlyListWrapper<K> selectedKeys = new ReadOnlyListWrapper<>(
            FXCollections.emptyObservableList());
    /** Models represented by the selected rows. */
    private final ReadOnlyListWrapper<T> selectedElements = new ReadOnlyListWrapper<>(
            FXCollections.emptyObservableList());
    /** Policy for choosing one or several rows. */
    private final ObjectProperty<RowSelectionMode> selectionMode =
            new SimpleObjectProperty<>(this, "selectionMode", RowSelectionMode.SINGLE) {
                @Override public void set(RowSelectionMode value) {
                    requireFx();
                    if (closed) throw new IllegalStateException("Grid is closed");
                    super.set(Objects.requireNonNull(value));
                }
            };

    /** Creates a query-free FXML control. Columns are visible before a source is attached. */
    public DataGrid() {
        requireFx();
        getStyleClass().add("data-grid");
        selectionMode.addListener((property, old, mode) -> {
            if (renderer != null) renderer.setSelectionMode(mode);
        });
        setSpacing(8);
        getChildren().addAll(declaration.preview(), status);
    }

    /**
     * Selects the language for grid controls, status and subsequently opened dialogs.
     * The default is English. Application-provided column headings and values retain their own language.
     * Switching the locale preserves the query, page and selection.
     * @param locale requested display locale
     */
    public void setLocale(Locale locale) {
        requireFx();
        if (closed) throw new IllegalStateException("Grid is closed");
        messages.localizer().setLocale(Objects.requireNonNull(locale));
        if (renderer == null) {
            status.setText(messages.text("idle"));
        } else {
            renderer.setMessages(messages);
            drawGroupingBar();
            updateControls(coordinator.state());
        }
    }

    /**
     * Reads the current display locale.
     * @return locale selected for grid controls
     */
    public Locale getLocale() {
        return messages.getLocale();
    }

    /**
     * Binds the tooltip and accessible name of an icon to the current display language.
     * @param button already initialized icon button
     * @param key message key for its description
     */
    private void bindIcon(ButtonBase button, String key) {
        var description = messages.observable(key);
        button.accessibleTextProperty().bind(description);
        button.getTooltip().textProperty().bind(description);
    }

    /**
     * Exposes the column definitions in display order.
     *
     * @return column definitions in their declared order
     */
    public ObservableList<DataGridColumn> getColumns() {
        return declaration.columns();
    }

    /**
     * Exposes models backing the displayed rows for JavaFX observation and binding.
     *
     * @return observable models backing the displayed rows
     */
    public ObjectProperty<ObservableList<T>> itemsProperty() {
        return declaration.itemsProperty();
    }

    /**
     * Reads models backing the displayed rows.
     *
     * @return models backing the displayed rows
     */
    public ObservableList<T> getItems() {
        return itemsProperty().get();
    }

    /**
     * Updates models backing the displayed rows.
     *
     * @param items models backing the displayed rows
     */
    public void setItems(ObservableList<T> items) {
        requireFx();
        if (closed) throw new IllegalStateException("Grid is closed");
        if (getSource() != null) throw new IllegalStateException("Choose items or source");
        itemsProperty().set(items);
    }

    /**
     * Reads source of the values used by the operation.
     *
     * @return source of the values used by the operation
     */
    public GridSource<K, T> getSource() {
        return declaration.sourceProperty().get();
    }

    /**
     * Exposes source of the values used by the operation for JavaFX observation and binding.
     *
     * @return observable source of the values used by the operation
     */
    public ObjectProperty<GridSource<K, T>> sourceProperty() {
        return declaration.sourceProperty();
    }

    /**
     * Reads factory constructing the presentation of a row.
     *
     * @return factory constructing the presentation of a row
     */
    public Function<T, ResultRow> getRowFactory() {
        return declaration.rowFactory;
    }

    /**
     * Updates factory constructing the presentation of a row.
     *
     * @param factory creates a fresh instance when the owner needs it
     */
    public void setRowFactory(Function<T, ResultRow> factory) {
        declaration.beforeOpen();
        declaration.rowFactory = factory;
    }

    /**
     * Reads function assigning a stable identity to each row.
     *
     * @return function assigning a stable identity to each row
     */
    public Function<T, K> getKeyFactory() {
        return declaration.keyFactory;
    }

    /**
     * Updates function assigning a stable identity to each row.
     *
     * @param factory creates a fresh instance when the owner needs it
     */
    public void setKeyFactory(Function<T, K> factory) {
        declaration.beforeOpen();
        declaration.keyFactory = factory;
    }

    /**
     * Reads ordering used to compare stable row keys.
     *
     * @return ordering used to compare stable row keys
     */
    public Comparator<K> getKeyComparator() {
        return declaration.keyComparator;
    }

    /**
     * Updates ordering used to compare stable row keys.
     *
     * @param comparator ordering of stable row keys used as a deterministic tie-breaker
     */
    public void setKeyComparator(Comparator<K> comparator) {
        declaration.beforeOpen();
        declaration.keyComparator = comparator;
    }

    /**
     * Reads model attribute supplying a stable row key.
     *
     * @return model attribute supplying a stable row key
     */
    public String getKeyAttribute() {
        return declaration.keyAttribute;
    }

    /**
     * Updates model attribute supplying a stable row key.
     *
     * @param attribute property key to read from the model or native element
     */
    public void setKeyAttribute(String attribute) {
        declaration.beforeOpen();
        declaration.keyAttribute = attribute;
    }

    /**
     * Reads stable identifier for persisting and restoring this grid.
     *
     * @return stable identifier for persisting and restoring this grid
     */
    public String getSetupId() {
        return declaration.setupId;
    }

    /**
     * Updates stable identifier for persisting and restoring this grid.
     *
     * @param id identifier used to look up this entry
     */
    public void setSetupId(String id) {
        declaration.beforeOpen();
        declaration.setupId = id;
    }

    /**
     * Reads version used to migrate saved column settings.
     *
     * @return version used to migrate saved column settings
     */
    public int getSetupVersion() {
        return declaration.setupVersion;
    }

    /**
     * Updates version used to migrate saved column settings.
     *
     * @param version format or schema version used to interpret the data
     */
    public void setSetupVersion(int version) {
        declaration.beforeOpen();
        declaration.setupVersion = version;
    }

    /**
     * Reads largest permitted bounded page size.
     *
     * @return largest permitted bounded page size
     */
    public int getMaximumPageSize() {
        return declaration.maximumPageSize;
    }

    /**
     * Updates largest permitted bounded page size.
     *
     * @param size number of entries or dimensions requested by the caller
     */
    public void setMaximumPageSize(int size) {
        declaration.beforeOpen();
        if (size < 1) throw new IllegalArgumentException("Positive maximum page size required");
        declaration.maximumPageSize = size;
    }

    /**
     * Reads columns used to build grouped result rows.
     *
     * @return columns used to build grouped result rows
     */
    public String getGroupBy() {
        return declaration.groupBy;
    }

    /**
     * Updates columns used to build grouped result rows.
     *
     * @param columns column definitions in their declared order
     */
    public void setGroupBy(String columns) {
        declaration.beforeOpen();
        declaration.groupBy = columns;
    }

    /**
     * Reports whether new groups initially appear collapsed.
     *
     * @return whether new groups initially appear collapsed
     */
    public boolean isGroupsCollapsed() {
        return declaration.groupsCollapsed;
    }

    /**
     * Updates whether new groups initially appear collapsed.
     *
     * @param collapsed whether the group is collapsed to its tab rail
     */
    public void setGroupsCollapsed(boolean collapsed) {
        declaration.beforeOpen();
        declaration.groupsCollapsed = collapsed;
    }

    /**
     * Reads maximum number of inactive expansion choices retained.
     *
     * @return maximum number of inactive expansion choices retained
     */
    public int getInactiveGroupHistoryLimit() {
        return declaration.inactiveGroupHistoryLimit;
    }

    /**
     * Updates maximum number of inactive expansion choices retained.
     *
     * @param limit maximum number of entries to return
     */
    public void setInactiveGroupHistoryLimit(int limit) {
        declaration.beforeOpen();
        if (limit < 0) throw new IllegalArgumentException("Negative group history limit");
        declaration.inactiveGroupHistoryLimit = limit;
    }

    /** Completes declarative configuration without executing a query. */
    public void initialize() {
        requireFx();
        if (closed) throw new IllegalStateException("Grid is closed");
        if (coordinator == null) {
            try {
                declaration.open();
            } catch (RuntimeException failure) {
                try {
                    close();
                } catch (RuntimeException cleanup) {
                    failure.addSuppressed(cleanup);
                }
                throw failure;
            }
        }
    }

    /**
     * Creates the data grid with column definitions in their declared order, factory constructing the presentation of a row.
     *
     * @param columns column definitions in their declared order
     * @param rowFactory factory constructing the presentation of a row
     * @param source source of the values used by the operation
     */
    public DataGrid(
            List<ResultColumn> columns,
            Function<T, ResultRow> rowFactory,
            GridSource<K, T> source) {
        this();
        declaration.setInitialSource(source);
        initialize(columns, rowFactory, source);
    }

    /**
     * Connects the result renderer, source and localized controls before the first request.
     * @param columns ordered display columns
     * @param rowFactory creates the view for one model
     * @param source query source for this grid
     */
    void initialize(
            List<ResultColumn> columns,
            Function<T, ResultRow> rowFactory,
            GridSource<K, T> source) {
        requireFx();
        getChildren().clear();
        columnDefinitions = List.copyOf(columns);
        Objects.requireNonNull(source);
        initial =
                new GridQuery(
                        List.of(),
                        List.of(),
                        new PageRequest.Paged(
                                0, Math.min(50, source.capabilities().maximumPageSize())));
        renderer = table.openResults(columns, rowFactory, columnMenu);
        renderer.setMessages(messages);
        columnMenu.getStyleClass().add("data-grid-column-menu");
        columnMenu.setTooltip(new Tooltip());
        bindIcon(columnMenu, "columns");
        columnMenu.setOnShowing(event -> updateColumnMenu());
        renderer.setHeaderMenuFactory(this::headerMenu);
        renderer.setSelectionMode(getSelectionMode());
        selectedKeys.bind(renderer.selectedKeysProperty());
        selectedElements.bind(renderer.selectedElementsProperty());
        renderer.enableColumnSeparators();
        selectedKey.bind(renderer.selectedKeyProperty());
        selectedElement.bind(renderer.selectedElementProperty());
        selection.bind(renderer.selectionProperty());
        coordinator =
                new GridCoordinator<>(
                        source, Platform::runLater, this::changed, result -> publishRows(result));
        coordinator.setConfirmation(this::confirmAll);
        renderer.setOnSortRequest(id -> {
            var q = query();
            SortKey.Direction direction =
                    q.sort().size() == 1
                                    && q.sort().getFirst().columnId().equals(id)
                                    && q.sort().getFirst().direction()
                                            == SortKey.Direction.ASCENDING
                            ? SortKey.Direction.DESCENDING
                            : SortKey.Direction.ASCENDING;
            setSort(new SortKey(id, direction));
        });
        first.setOnAction(e -> first());
        previous.setOnAction(e -> previous());
        next.setOnAction(e -> next());
        last.setOnAction(e -> last());
        retry.setOnAction(e -> coordinator.retry());
        refresh.setOnAction(e -> refresh());
        pageSize.setOnAction(e -> {
            if (updating || pageSize.getValue() == null) return;
            setPageRequest(
                    pageSize.getValue().equals(messages.text("all"))
                            ? new PageRequest.All()
                            : new PageRequest.Paged(0, Integer.parseInt(pageSize.getValue())));
        });
        status.setWrapText(true);
        status.getStyleClass().add("data-grid-status");
        Label rowLabel = new Label();
        rowLabel.textProperty().bind(messages.observable("rows"));
        HBox controls =
                new HBox(
                        8,
                        first,
                        previous,
                        next,
                        last,
                        rowLabel,
                        pageSize,
                        refresh,
                        retry);
        controls.getStyleClass().add("data-grid-paging");
        renderer.setOnLayoutCommitted(this::layoutCommitted);
        renderer.setOnInteractionMessage(interactionStatus::setText);
        groupingBar.getStyleClass().add("data-grid-grouping");
        groupingBar.accessibleTextProperty().bind(messages.observable("grouping"));
        groupingBar.setFocusTraversable(true);
        groupingBar.setVisible(false);
        groupingBar.setManaged(false);
        renderer.gestures().groupTarget(groupingBar);
        MenuItem columnsItem = new MenuItem();
        columnsItem.textProperty().bind(messages.observable("settings"));
        columnsItem.setOnAction(e -> {
            if (columnSettings != null) columnSettings.close();
            columnSettings = new GridColumnSettings<>(this, renderer, messages);
            columnSettings.show();
        });
        MenuItem resetExpansion = new MenuItem();
        resetExpansion.textProperty().bind(messages.observable("resetExpansion"));
        resetExpansion.setOnAction(e -> resetExpansion());
        MenuItem clearFilters = new MenuItem();
        clearFilters.textProperty().bind(messages.observable("clearFilters"));
        clearFilters.setOnAction(e -> setFilters(List.of()));
        setupMenu.getItems().addAll(columnsItem, resetExpansion, clearFilters);
        controls.getChildren().add(setupMenu);
        interactionStatus.setWrapText(true);
        interactionStatus.getStyleClass().add("data-grid-interaction-status");
        de.neitzel.fx.control.ActionIcon.install(setupMenu, messages.text("setup"),
                "M2 4 H14 M2 8 H14 M2 12 H14 M5 2 V6 M11 6 V10 M7 10 V14");
        bindIcon(setupMenu, "setup");
        setupMenu.textProperty().bind(messages.observable("setup"));
        var css = DataGrid.class.getResource("data-grid.css");
        if (css != null) getStylesheets().add(css.toExternalForm());
        Button clearActiveFilters = actionButton("clearFilters",
                "M1 2 H15 L9 8 V14 L6 12 V8 Z M11 10 L15 14 M15 10 L11 14");
        clearActiveFilters.setOnAction(e -> setFilters(List.of()));
        filterSummary.getChildren().addAll(activeFilters, clearActiveFilters);
        filterSummary.setVisible(false);
        filterSummary.setManaged(false);
        getChildren()
                .addAll(groupingBar, table, filterSummary, controls, status, interactionStatus);
        VBox.setVgrow(table, Priority.ALWAYS);
        state.set(coordinator.state());
        updateControls(coordinator.state());
    }

    /**
     * Exposes current immutable operation status for JavaFX observation and binding.
     *
     * @return observable current immutable operation status
     */
    public ReadOnlyObjectProperty<GridCoordinator.State<K, T>> stateProperty() {
        return state.getReadOnlyProperty();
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
     * Exposes policy for choosing one or several rows for JavaFX observation and binding.
     *
     * @return observable policy for choosing one or several rows
     */
    public ObjectProperty<RowSelectionMode> selectionModeProperty() { return selectionMode; }

    /**
     * Reads policy for choosing one or several rows.
     *
     * @return policy for choosing one or several rows
     */
    public RowSelectionMode getSelectionMode() { return selectionMode.get(); }

    /**
     * Updates policy for choosing one or several rows.
     *
     * @param mode policy controlling behavior for this request
     */
    public void setSelectionMode(RowSelectionMode mode) { selectionMode.set(mode); }

    /**
     * Exposes stable identities included in the current selection for JavaFX observation and binding.
     *
     * @return observable stable identities included in the current selection
     */
    public ReadOnlyListProperty<K> selectedKeysProperty() { return selectedKeys.getReadOnlyProperty(); }

    /**
     * Exposes models represented by the selected rows for JavaFX observation and binding.
     *
     * @return observable models represented by the selected rows
     */
    public ReadOnlyListProperty<T> selectedElementsProperty() { return selectedElements.getReadOnlyProperty(); }

    /**
     * Observes selection as one snapshot from the current state, including before the first load.
     * The caller owns the adapter and closes it when the observing ViewModel stops using it.
     *
     * @return an independently closeable selection adapter for this grid
     */
    public DataGridSelection<K, T> observeSelection() {
        requireFx();
        if (closed) throw new IllegalStateException("Grid is closed");
        return new DataGridSelection<>(this, selection.getReadOnlyProperty());
    }

    /**
     * Selects rows by stable source key.
     *
     * @param keys stable row identities to select or examine
     */
    public void selectKeys(Collection<? extends K> keys) {
        check();
        renderer.selectKeys(keys);
    }

    /**
     * Selects a displayed result using its stable row identity.
     *
     * @param key stable key identifying the entry
     */
    public void select(K key) {
        check();
        renderer.select(key);
    }

    /**
     * Removes confirmed deleted keys from retained selection.
     *
     * @param key stable key identifying the entry
     */
    public void confirmedDeleted(K key) {
        check();
        renderer.deselect(key);
        refresh();
    }

    /**
     * Installs the decision required before an operation can discard a pending edit.
     *
     * @param guard decision callback consulted before changing the active query
     */
    public void setEditGuard(Function<GridQuery, CompletionStage<Boolean>> guard) {
        check();
        coordinator.setGuard(guard);
    }

    /**
     * Installs the consent prompt for an unbounded result exceeding the threshold.
     *
     * @param handler callback invoked when the event occurs
     */
    public void setAllConfirmation(BiFunction<GridQuery, Long, CompletionStage<Boolean>> handler) {
        check();
        coordinator.setConfirmation(handler);
    }

    /**
     * Sets the row count above which the source must request consent for an unbounded result.
     *
     * @param count number of matching or collected entries
     */
    public void setAllWarningThreshold(long count) {
        check();
        coordinator.setAllWarningThreshold(count);
    }

    /**
     * Updates the display order using stable column identifiers.
     *
     * @param ids stable identifiers in their requested order
     */
    public void setColumnOrder(List<String> ids) {
        check();
        closeFilter();
        coordinator.cancelRestore();
        renderer.setColumnOrder(ids);
    }

    /** Returns whether this grid currently displays the column.
     * @param id identifier used to look up this entry
     * @return whether this grid currently displays the column
     */
    public boolean isColumnVisible(String id) {
        check();
        return renderer.isColumnVisible(id);
    }

    /** Shows or hides a column without fetching rows or changing the saved grid setup.
     * @param id identifier used to look up this entry
     * @param visible whether the target should participate in the displayed layout
     */
    public void setColumnVisible(String id, boolean visible) {
        if (visible == isColumnVisible(id)) return;
        closeFilter();
        renderer.setColumnVisible(id, visible);
        columnVisibilityRevision.set(columnVisibilityRevision.get() + 1);
    }

    /** Observes effective visibility changes, which are independent of saved grid setups.
     * @return observable column visibility revision
     */
    public ReadOnlyLongProperty columnVisibilityRevisionProperty() {
        return columnVisibilityRevision.getReadOnlyProperty();
    }

    /** Rebuilds available column actions for the current definitions. */
    private void updateColumnMenu() {
        columnMenu.getItems().setAll(renderer.columnOrder().stream().map(id -> {
            CheckMenuItem item = new CheckMenuItem(renderer.columnHeader(id));
            item.setSelected(isColumnVisible(id));
            item.setOnAction(e -> setColumnVisible(id, item.isSelected()));
            return item;
        }).toList());
    }

    /**
     * Creates actions available for the current column state.
     * @param id stable column identifier
     * @param cell header cell anchoring the filter popup
     * @return localized column menu
     */
    private ContextMenu headerMenu(String id, HBox cell) {
        var menu = new ContextMenu(
                menuItem(messages.text("ascending"), () -> setSort(new SortKey(id, SortKey.Direction.ASCENDING))),
                menuItem(messages.text("descending"), () -> setSort(new SortKey(id, SortKey.Direction.DESCENDING))));
        if (query().sort().stream().anyMatch(key -> key.columnId().equals(id)))
            menu.getItems().add(menuItem(messages.text("clearSort"), () -> setSort(null)));
        if (filterColumns.containsKey(id)) {
            var filterButton = cell.lookup(".filter-button");
            menu.getItems().add(menuItem(messages.text("filterMenu"), () -> openFilter(id, filterButton)));
        }
        if (renderer.canGroup(id)) {
            boolean grouped = renderer.groupingColumns().contains(id);
            menu.getItems().add(menuItem(grouped ? messages.text("ungroup") : messages.text("group"), () -> {
                var nextGroups = new ArrayList<>(renderer.groupingColumns());
                if (grouped) nextGroups.remove(id);
                else if (!nextGroups.contains(id)) nextGroups.add(id);
                setGroupingColumns(nextGroups);
            }));
        }
        menu.getItems().addAll(
                menuItem(messages.text("resetWidth"), () -> setColumnWidth(id, new ColumnWidth.Default())),
                new SeparatorMenuItem(),
                menuItem(messages.text("hideColumn"), () -> setColumnVisible(id, false)));
        return menu;
    }

    /**
     * Creates the column menu action for the supplied setting.
     *
     * @param text characters read or displayed by the operation
     * @param action operation to execute when the caller is ready
     * @return the column menu action for the supplied setting
     */
    private static MenuItem menuItem(String text, Runnable action) {
        var item = new MenuItem(text);
        item.setOnAction(e -> action.run());
        return item;
    }

    /**
     * Applies a width to the identified result column.
     *
     * @param id identifier used to look up this entry
     * @param width extent in logical pixels
     * @return the resulting double
     */
    public double setColumnWidth(String id, ColumnWidth width) {
        check();
        closeFilter();
        coordinator.cancelRestore();
        return renderer.setColumnWidth(id, width);
    }

    /**
     * Exposes disposal failure for JavaFX observation and binding.
     *
     * @return observable disposal failure
     */
    public ReadOnlyObjectProperty<RuntimeException> disposalFailureProperty() {
        return renderer.disposalFailureProperty();
    }

    /** Submits the initial query to the configured grid source. */
    public void load() {
        check();
        coordinator.request(query());
    }

    /** Requests fresh rows for the current query. */
    public void refresh() {
        load();
    }

    /** Repeats the last requested operation after a failure. */
    public void retry() {
        check();
        coordinator.retry();
    }

    /**
     * Updates source of the values used by the operation.
     *
     * @param source source of the values used by the operation
     */
    public void setSource(GridSource<K, T> source) {
        requireFx();
        if (closed) throw new IllegalStateException("Grid is closed");
        if (getItems() != null) throw new IllegalStateException("Choose items or source");
        Objects.requireNonNull(source);
        if (coordinator != null && source == getSource()) replaceSource(source);
        else sourceProperty().set(source);
    }

    /**
     * Switches the grid to the new data source and reconciles query state.
     *
     * @param source source of the values used by the operation
     */
    void replaceSource(GridSource<K, T> source) {
        check();
        closeFilter();
        var q = query();
        coordinator.request(source, new GridQuery(q.filters(), q.sort(), firstPage(q.page())));
    }

    /**
     * Submits the new set of column conditions as a grid query.
     *
     * @param filters column conditions combined in the query
     */
    public void setFilters(List<FilterCondition> filters) {
        check();
        coordinator.validateFilters(filters);
        var q = query();
        coordinator.request(new GridQuery(filters, q.sort(), firstPage(q.page())));
    }

    /**
     * Definition type IDs are stable schema identifiers, not display labels or Java class names.
     * @param id identifier used to look up this entry
     * @param version format or schema version used to interpret the data
     * @param types stored type identifiers indexed by column identity
     * @param migrations schema transformations indexed by the starting version
     */
    public void configureSetups(
            String id,
            int version,
            Map<String, String> types,
            Map<Integer, java.util.function.UnaryOperator<GridSetup>> migrations) {
        check();
        if (!types.keySet().equals(new HashSet<>(renderer.columnOrder())))
            throw new IllegalArgumentException("Declare a type for every column");
        GridDefinition definition =
                new GridDefinition(
                        id,
                        version,
                        columnDefinitions.stream()
                                .map(c ->
                                        new GridDefinition.Column(
                                                c.id(),
                                                types.get(c.id()),
                                                c.defaultWidth(),
                                                c.minimumWidth(),
                                                c.maximumWidth(),
                                                c.fixedPosition()))
                                .toList());
        Map<Integer, java.util.function.UnaryOperator<GridSetup>> next = Map.copyOf(migrations);
        if (coordinator.isRestoring())
            throw new IllegalStateException("Cannot change definition during restoration");
        setupDefinition = definition;
        setupMigrations = next;
    }

    /** Snapshots committed settings only; never accepts or cancels an open draft.
     * @return the resulting grid setup
     */
    public GridSetup snapshotSetup() {
        check();
        if (setupDefinition == null)
            throw new IllegalStateException("Configure the grid definition before saving");
        var committed =
                coordinator.state().displayed() == null ? initial : coordinator.state().displayed();
        Map<String, String> types = new HashMap<>();
        setupDefinition.columns().forEach(c -> types.put(c.id(), c.type()));
        return new GridSetup(
                2,
                setupDefinition.id(),
                setupDefinition.version(),
                renderer.columnOrder().stream()
                        .map(id ->
                                new GridSetup.ColumnState(
                                        id, types.get(id), renderer.columnWidths().get(id)))
                        .toList(),
                committed.sort(),
                committed.filters(),
                firstPage(committed.page()),
                renderer.groupingSetup());
    }

    /**
     * Exposes adjustments needed to restore the saved setup against the current schema for JavaFX observation and binding.
     *
     * @return observable adjustments needed to restore the saved setup against the current schema
     */
    public ReadOnlyObjectProperty<List<String>> restorationAdjustmentsProperty() {
        return restorationAdjustments.getReadOnlyProperty();
    }

    /** Decode through a supplier so parse errors receive the same visible, query-free rollback.
     * @param decode supplies the decoded setup at the appropriate restore stage
     */
    public void restoreSetup(java.util.function.Supplier<GridSetup> decode) {
        check();
        try {
            restoreSetup(Objects.requireNonNull(decode.get()));
        } catch (RuntimeException error) {
            coordinator.rejectSetup(error);
        }
    }

    /**
     * Applies a saved setup against the current column definitions.
     *
     * @param saved previously captured configuration used for restore
     */
    public void restoreSetup(GridSetup saved) {
        check();
        try {
            if (setupDefinition == null)
                throw new IllegalStateException("Configure the grid definition before restoring");
            var prepared =
                    setupDefinition.prepare(
                            saved,
                            setupMigrations,
                            coordinator.capabilities(),
                            condition -> coordinator.validateFilters(List.of(condition)));
            var setup = prepared.setup();
            var grouping =
                    setup.grouping() == null
                            ? new GroupingSetup(defaultGrouping, List.of())
                            : setup.grouping();
            renderer.validateGrouping(grouping);
            long serial = restoreSerial;
            Map<String, ColumnWidth> widths = new LinkedHashMap<>();
            setup.columns().forEach(c -> widths.put(c.id(), c.width()));
            coordinator.restoreSetup(
                    new GridQuery(setup.filters(), setup.sort(), setup.page()),
                    this::closeFilter,
                    result -> {
                        renderer.show(
                                result.rows(),
                                setup.columns().stream().map(GridSetup.ColumnState::id).toList(),
                                widths,
                                grouping);
                        lastRestoredSerial = serial;
                        restoredPublication = true;
                        drawGroupingBar();
                        restorationAdjustments.set(prepared.adjustments());
                    });
        } catch (RuntimeException error) {
            coordinator.rejectSetup(error);
        }
    }

    /**
     * Registers the filter editors available to the column popup.
     *
     * @param editors registry of factories for editing supported conditions
     */
    public void setFilterEditors(FilterEditors editors) {
        check();
        Objects.requireNonNull(editors);
        filterColumns.values().forEach(c -> editors.require(c.editorId()));
        closeFilter();
        filterEditors = editors;
    }

    /**
     * Installs the default provider used for checklist candidates.
     *
     * @param mode policy controlling behavior for this request
     */
    public void setDefaultChecklist(FilterColumn.Checklist mode) {
        check();
        Objects.requireNonNull(mode);
        if (mode == FilterColumn.Checklist.INHERIT)
            throw new IllegalArgumentException("Grid default cannot inherit");
        for (var entry : filterColumns.values())
            if (entry.checklist() == FilterColumn.Checklist.INHERIT
                    && mode != FilterColumn.Checklist.DISABLED
                    && entry.candidates() == null)
                throw new IllegalArgumentException(
                        "Each enabled column needs a candidate provider");
        closeFilter();
        defaultChecklist = mode;
    }

    /**
     * Configures how the filter popup handles dismissal and action buttons.
     *
     * @param options options controlling how the operation runs
     */
    public void setFilterPopupOptions(FilterPopup.Options options) {
        check();
        closeFilter();
        filterPopupOptions = Objects.requireNonNull(options);
    }

    /**
     * Associates a column with its filter-editor configuration.
     *
     * @param column column definition or identifier for the target value
     * @param configuration settings applied to the target operation
     */
    public void configureFilter(String column, FilterColumn configuration) {
        check();
        Objects.requireNonNull(configuration);
        if (!renderer.columnOrder().contains(column))
            throw new IllegalArgumentException("Unknown filter column: " + column);
        filterEditors.require(configuration.editorId());
        if (configuration.checklist() == FilterColumn.Checklist.INHERIT
                && defaultChecklist != FilterColumn.Checklist.DISABLED
                && configuration.candidates() == null)
            throw new IllegalArgumentException("Enabled checklist requires a provider");
        closeFilter();
        filterColumns.put(column, configuration);
        renderer.setFilterActions(filterColumns.keySet(), this::openFilter);
    }

    /**
     * Opens a draft editor for the selected column and commits through the coordinator.
     * @param column column identifier
     * @param opener attached control that anchors the popup
     */
    private void openFilter(String column, javafx.scene.Node opener) {
        check();
        if (filterPopup != null && filterPopup.isOpen()) {
            filterPopup.outside();
            return;
        }
        var config = filterColumns.get(column);
        var registration = filterEditors.require(config.editorId());
        var current = query().filters();
        var committed =
                current.stream().filter(f -> f.columnId().equals(column)).findFirst().orElse(null);
        var others = current.stream().filter(f -> !f.columnId().equals(column)).toList();
        FilterEditor editor = null;
        try {
            editor =
                    registration
                            .factory()
                            .apply(
                                    new FilterEditorContext(
                                            column,
                                            config,
                                            committed,
                                            others,
                                            config.checklist() == FilterColumn.Checklist.INHERIT
                                                    ? defaultChecklist
                                                    : config.checklist()));
            filterPopup =
                    new FilterPopup(
                            opener,
                            editor,
                            filterPopupOptions,
                            messages,
                            condition -> {
                                registration.validate(condition);
                                if (condition != null) {
                                    registration.requireEvaluation(coordinator.filterExecutionId());
                                    if (!condition.columnId().equals(column))
                                        throw new IllegalArgumentException(
                                                "Editor returned another column");
                                    coordinator.validateFilters(List.of(condition));
                                }
                            },
                            condition -> {
                                // Preserve current other-column state, even if it changed while
                                // this editor was open.
                                List<FilterCondition> nextFilters =
                                        new ArrayList<>(
                                                query().filters().stream()
                                                        .filter(f -> !f.columnId().equals(column))
                                                        .toList());
                                if (condition != null) nextFilters.add(condition);
                                setFilters(nextFilters);
                            });
            filterPopup
                    .disposalFailureProperty()
                    .addListener((o, old, failure) -> filterDisposalFailure.set(failure));
            filterPopup.show();
        } catch (RuntimeException error) {
            if (editor != null) editor.close();
            status.setText(messages.text("openFilterError", error.getMessage()));
        }
    }

    /**
     * Exposes filter disposal failure for JavaFX observation and binding.
     *
     * @return observable filter disposal failure
     */
    public ReadOnlyObjectProperty<RuntimeException> filterDisposalFailureProperty() {
        return filterDisposalFailure.getReadOnlyProperty();
    }

    /** Dismisses the active filter editor and releases its resources. */
    private void closeFilter() {
        if (filterPopup != null) {
            filterPopup.close();
            filterPopup = null;
        }
    }

    /**
     * Submits the ordered sort keys to the grid source.
     *
     * @param sort ordered keys determining result ordering
     */
    public void setSort(SortKey sort) {
        check();
        var q = query();
        coordinator.request(
                new GridQuery(
                        q.filters(),
                        sort == null ? List.of() : List.of(sort),
                        firstPage(q.page())));
    }

    /**
     * Reads maximum number of rows in one bounded page.
     *
     * @return maximum number of rows in one bounded page
     */
    public int getPageSize() {
        return coordinator == null
                ? declaration.pageSize
                : query().page() instanceof PageRequest.Paged page ? page.pageSize() : 0;
    }

    /**
     * Updates maximum number of rows in one bounded page.
     *
     * @param size number of entries or dimensions requested by the caller
     */
    public void setPageSize(int size) {
        requireFx();
        if (closed) throw new IllegalStateException("Grid is closed");
        if (size < 1) throw new IllegalArgumentException("Positive page size required");
        if (coordinator == null) {
            declaration.pageSize = size;
            return;
        }
        setPageRequest(new PageRequest.Paged(0, size));
    }

    /**
     * Configures the page size used by the first query.
     *
     * @param size number of entries or dimensions requested by the caller
     */
    void setInitialPageSize(int size) {
        coordinator.capabilities().validate(new PageRequest.Paged(0, size));
        initial = new GridQuery(initial.filters(), initial.sort(), new PageRequest.Paged(0, size));
        updateControls(coordinator.state());
    }

    /** Requests an unbounded result subject to the grid's confirmation policy. */
    public void showAll() {
        setPageRequest(new PageRequest.All());
    }

    /**
     * Submits a new page selection with the active filter and sort settings.
     *
     * @param page bounded page or all-row selection
     */
    public void setPageRequest(PageRequest page) {
        check();
        var q = query();
        coordinator.request(new GridQuery(q.filters(), q.sort(), page));
    }

    /** Navigates to the first page under the active query. */
    public void first() {
        check();
        if (query().page() instanceof PageRequest.Paged p)
            setPageRequest(new PageRequest.Paged(0, p.pageSize()));
    }

    /** Navigates to the preceding page under the active query. */
    public void previous() {
        check();
        if (query().page() instanceof PageRequest.Paged p && p.pageIndex() > 0)
            setPageRequest(new PageRequest.Paged(p.pageIndex() - 1, p.pageSize()));
    }

    /** Navigates to the following page under the active query. */
    public void next() {
        check();
        if (query().page() instanceof PageRequest.Paged p) {
            var s = coordinator.state();
            if (s.phase() == GridCoordinator.Phase.READY && !s.result().hasNext()) return;
            setPageRequest(new PageRequest.Paged(Math.incrementExact(p.pageIndex()), p.pageSize()));
        }
    }

    /** Navigates to the last page under the active query. */
    public void last() {
        check();
        var s = coordinator.state();
        if (s.phase() == GridCoordinator.Phase.READY
                && s.result().total().isPresent()
                && query().page() instanceof PageRequest.Paged p) {
            long count = s.result().total().getAsLong();
            if (count > 0)
                setPageRequest(new PageRequest.Paged((count - 1) / p.pageSize(), p.pageSize()));
        }
    }

    /**
     * Builds a query from the grid's current filters, sorting and page settings.
     *
     * @return a query from the grid's current filters, sorting and page settings
     */
    private GridQuery query() {
        if (coordinator.isRestoring())
            return coordinator.state().displayed() == null
                    ? initial
                    : coordinator.state().displayed();
        return coordinator.state().requested() == null ? initial : coordinator.state().requested();
    }

    /**
     * Builds the request for the first page with the active page size.
     *
     * @param page bounded page or all-row selection
     * @return the request for the first page with the active page size
     */
    private static PageRequest firstPage(PageRequest page) {
        return page instanceof PageRequest.Paged p ? new PageRequest.Paged(0, p.pageSize()) : page;
    }

    /**
     * Handles a change to the grid's requested or displayed state.
     *
     * @param value value to read or apply
     */
    private void changed(GridCoordinator.State<K, T> value) {
        if (pendingAlert != null && value.generation() != alertGeneration) {
            pendingAlert.close();
            pendingAlert = null;
        }
        if (!closed) {
            pseudoClassStateChanged(
                    javafx.css.PseudoClass.getPseudoClass("loading"),
                    value.phase() == GridCoordinator.Phase.LOADING);
            pseudoClassStateChanged(
                    javafx.css.PseudoClass.getPseudoClass("error"),
                    value.phase() == GridCoordinator.Phase.ERROR);
            if (value.displayed() != null) {
                renderer.setFilteredColumns(
                        value.displayed().filters().stream()
                                .map(FilterCondition::columnId)
                                .collect(java.util.stream.Collectors.toSet()));
                renderer.setSortKeys(value.displayed().sort());
            }
            if (visibleSourceVersion != value.sourceVersion()) {
                visibleSourceVersion = value.sourceVersion();
                renderer.select(null);
            }
            renderer.setRowsInteractive(value.phase() == GridCoordinator.Phase.READY);
            updateControls(value);
        }
        state.set(value);
        if (!closed && value.phase() == GridCoordinator.Phase.READY) {
            GridQuery published =
                    new GridQuery(
                            value.displayed().filters(),
                            value.displayed().sort(),
                            firstPage(value.displayed().page()));
            boolean changedQuery = hasPublished && !Objects.equals(published, lastPublishedQuery);
            hasPublished = true;
            lastPublishedQuery = published;
            if (changedQuery && !restoredPublication) fireCommitted();
            restoredPublication = false;
        }
    }

    /**
     * Renders current query progress, paging actions and active filters.
     * @param s latest coordinator state
     */
    private void updateControls(GridCoordinator.State<K, T> s) {
        GridQuery requested = s.requested() == null ? initial : s.requested();
        boolean ready = s.phase() == GridCoordinator.Phase.READY;
        boolean empty = ready && s.result().rows().isEmpty();
        long index = requested.page() instanceof PageRequest.Paged p ? p.pageIndex() : 0;
        boolean paged = requested.page() instanceof PageRequest.Paged;
        first.setDisable(!paged || index == 0 || empty);
        previous.setDisable(first.isDisabled());
        next.setDisable(!paged || empty || (ready && !s.result().hasNext()));
        last.setDisable(
                !paged || empty || !ready || s.result().total().isEmpty() || !s.result().hasNext());
        retry.setDisable(s.phase() != GridCoordinator.Phase.ERROR);
        updating = true;
        try {
            int max = coordinator.capabilities().maximumPageSize();
            List<String> sizes = new ArrayList<>();
            for (int n : new int[] {25, 50, 100, 250}) if (n <= max) sizes.add(Integer.toString(n));
            if (requested.page() instanceof PageRequest.Paged p
                    && !sizes.contains(Integer.toString(p.pageSize())))
                sizes.add(Integer.toString(p.pageSize()));
            if (coordinator.capabilities().all()) sizes.add(messages.text("all"));
            pageSize.getItems().setAll(sizes);
            pageSize.setValue(
                    requested.page() instanceof PageRequest.All
                            ? messages.text("all")
                            : Integer.toString(((PageRequest.Paged) requested.page()).pageSize()));
        } finally {
            updating = false;
        }
        String shown =
                s.result() == null
                        ? ""
                        : " " + messages.text("displayed", pageLabel(s.displayed().page()), s.result().rows().size());
        String message =
                switch (s.phase()) {
                    case IDLE -> messages.text("idle");
                    case GUARD -> messages.text("guard", pageLabel(requested.page())) + shown;
                    case LOADING -> messages.text("loading", pageLabel(requested.page())) + shown;
                    case CONFIRMATION -> messages.text("confirmation") + shown;
                    case ERROR -> messages.text("error", s.error().getMessage()) + shown;
                    case CLOSED -> messages.text("closed");
                    case READY -> {
                        if (empty) yield messages.text("empty");
                        if (s.result().total().isEmpty()) yield messages.text("unknownTotal", pageLabel(requested.page()));
                        long total = s.result().total().getAsLong();
                        yield requested.page() instanceof PageRequest.Paged p
                                ? messages.text("pages", p.pageIndex() + 1, Math.ceilDiv(total, p.pageSize()), total)
                                : messages.text("allResults", total);
                    }
                };
        List<String> filtered =
                s.displayed() == null
                        ? List.of()
                        : s.displayed().filters().stream()
                                .map(f ->
                                        columnDefinitions.stream()
                                                .filter(c -> c.id().equals(f.columnId()))
                                                .findFirst()
                                                .orElseThrow()
                                                .header())
                                .toList();
        activeFilters.setText(messages.text("filters", String.join(", ", filtered)));
        filterSummary.setVisible(!filtered.isEmpty());
        filterSummary.setManaged(!filtered.isEmpty());
        status.setText(
                message
                        + (renderer.groupingEnabled() && !renderer.groupingColumns().isEmpty()
                                ? (requested.page() instanceof PageRequest.All
                                        ? " · " + messages.text("groupResult")
                                        : " · " + messages.text("groupPage"))
                                : ""));
    }

    /**
     * Formats the requested page for status messages.
     * @param page page request
     * @return localized page description
     */
    private String pageLabel(PageRequest page) {
        return page instanceof PageRequest.Paged p ? messages.text("page", p.pageIndex() + 1) : messages.text("allRows");
    }

    /**
     * Requests consent to show all matching rows for a query.
     * @param query pending unpaged query
     * @param count estimated matching row count
     * @return completion indicating whether the user accepted
     */
    private CompletionStage<Boolean> confirmAll(GridQuery query, long count) {
        CompletableFuture<Boolean> answer = new CompletableFuture<>();
        ButtonType proceed = new ButtonType(messages.text("proceed"), ButtonBar.ButtonData.OK_DONE);
        Alert alert =
                new Alert(
                        Alert.AlertType.CONFIRMATION,
                        messages.text("confirmText", count),
                        proceed,
                        new ButtonType(messages.text("cancel"), ButtonBar.ButtonData.CANCEL_CLOSE));
        alert.setTitle(messages.text("confirmTitle"));
        alert.setHeaderText(messages.text("confirmHeader"));
        if (getScene() != null && getScene().getWindow() != null)
            alert.initOwner(getScene().getWindow());
        pendingAlert = alert;
        alertGeneration = coordinator.state().generation();
        alert.setOnHidden(e -> {
            if (pendingAlert == alert) pendingAlert = null;
            answer.complete(alert.getResult() == proceed);
        });
        alert.show();
        return answer;
    }

    /**
     * Begins loading saved state and exposes completion to the caller.
     *
     * @return completion of the requested operation, including a failure if it cannot finish
     */
    public CompletionStage<Void> loadAsync() {
        return awaitOperation(this::load, -1);
    }

    /**
     * Begins restoring saved grid configuration and exposes its completion.
     *
     * @param setup grid configuration to apply or persist
     * @return completion of the requested operation, including a failure if it cannot finish
     */
    public CompletionStage<Void> restoreSetupAsync(GridSetup setup) {
        long serial = ++restoreSerial;
        return awaitOperation(() -> restoreSetup(setup), serial);
    }

    /**
     * Observes the coordinator until the requested operation reaches a terminal state.
     *
     * @param action operation to execute when the caller is ready
     * @param serial operation identity captured before asynchronous completion
     * @return completion of the requested operation, including a failure if it cannot finish
     */
    private CompletionStage<Void> awaitOperation(Runnable action, long serial) {
        check();
        action.run();
        long generation = coordinator.state().generation();
        CompletableFuture<Void> future = new CompletableFuture<>();
        javafx.beans.value.ChangeListener<GridCoordinator.State<K, T>> listener =
                (observable, before, value) -> {
                    if (value.generation() != generation
                            || value.phase() == GridCoordinator.Phase.CLOSED)
                        future.completeExceptionally(
                                new CancellationException("Grid operation superseded"));
                    else if (value.phase() == GridCoordinator.Phase.ERROR)
                        future.completeExceptionally(value.error());
                    else if (value.phase() == GridCoordinator.Phase.READY) {
                        if (serial < 0 || lastRestoredSerial == serial) future.complete(null);
                        else
                            future.completeExceptionally(
                                    new CancellationException("Restore declined"));
                    }
                };
        state.addListener(listener);
        future.whenComplete((ok, error) -> state.removeListener(listener));
        listener.changed(state, state.get(), state.get());
        return future;
    }

    /**
     * Captures the initial grid configuration used by reset.
     *
     * @return the initial grid configuration used by reset
     */
    GridSetup developerDefaults() {
        return developerDefaults == null ? snapshotSetup() : developerDefaults;
    }

    /**
     * Cancels an outstanding restore owned by this grid.
     *
     * @param generation serial distinguishing the current operation from superseded work
     */
    void cancelOwnedRestore(long generation) {
        if (!closed && state.get().generation() == generation) coordinator.cancelRestore();
    }

    /**
     * Exposes revision identifying the last committed grid state for JavaFX observation and binding.
     *
     * @return observable revision identifying the last committed grid state
     */
    public ReadOnlyLongProperty committedRevisionProperty() {
        return committedRevision.getReadOnlyProperty();
    }

    /**
     * Reports the columns selected for grouping in nesting order.
     *
     * @return the columns selected for grouping in nesting order
     */
    public List<String> groupingColumns() {
        return renderer.groupingColumns();
    }

    /**
     * Reports whether the results currently use grouped presentation.
     *
     * @return whether the results currently use grouped presentation
     */
    public boolean groupingEnabled() {
        return renderer.groupingEnabled();
    }

    /**
     * Applies the grouping behavior to the result presentation.
     *
     * @param columns column definitions in their declared order
     * @param enabled whether to activate this behavior
     * @param defaults settings to use when no explicit override is present
     * @param collapsed whether the group is collapsed to its tab rail
     * @param inactiveHistoryLimit maximum number of inactive group choices kept for later reuse
     */
    public void configureGrouping(
            List<GroupColumn<T>> columns,
            boolean enabled,
            List<String> defaults,
            boolean collapsed,
            int inactiveHistoryLimit) {
        check();
        renderer.configureGrouping(columns, enabled, defaults, collapsed, inactiveHistoryLimit);
        defaultGrouping = List.copyOf(defaults);
        developerDefaults = null;
        drawGroupingBar();
    }

    /**
     * Applies the requested hierarchy to the rows currently shown and cancels any pending layout restore.
     * @param columns column IDs from the outermost to the innermost group, or an empty list for a flat view
     * @throws RuntimeException if the hierarchy is invalid or a grouping projection fails
     */
    public void setGroupingColumns(List<String> columns) {
        check();
        closeFilter();
        coordinator.cancelRestore();
        try {
            renderer.setGroupingColumns(columns);
        } catch (RuntimeException failure) {
            interactionStatus.setText(messages.text("groupChangeError", failure.getMessage()));
            throw failure;
        }
    }

    /**
     * Reports grouping enabled.
     *
     * @return {@code true} when {@code coordinator == null ? declaration.groupingEnabled : groupingEnabled()} evaluates to true
     */
    public boolean isGroupingEnabled() {
        return coordinator == null ? declaration.groupingEnabled : groupingEnabled();
    }

    /**
     * Enables or disables grouping in the results view.
     *
     * @param enabled whether to activate this behavior
     */
    public void setGroupingEnabled(boolean enabled) {
        requireFx();
        if (coordinator == null) {
            declaration.groupingEnabled = enabled;
            return;
        }
        check();
        coordinator.cancelRestore();
        renderer.setGroupingEnabled(enabled);
        drawGroupingBar();
        updateControls(coordinator.state());
    }

    /** Restores the default expansion choice for group headings. */
    public void resetExpansion() {
        check();
        coordinator.cancelRestore();
        renderer.resetExpansion();
    }

    /**
     * Updates the expansion choice for the specified group path.
     *
     * @param path location or hierarchy used to identify the target
     * @param expanded whether to show the group's children
     */
    public void setExpanded(GroupPath path, boolean expanded) {
        check();
        coordinator.cancelRestore();
        renderer.setExpanded(path, expanded);
    }

    /**
     * Recomputes the current page's groups from the displayed models after their grouping values change.
     * @throws RuntimeException if a grouping projection fails
     */
    public void regroup() {
        check();
        coordinator.cancelRestore();
        try {
            renderer.regroup();
            interactionStatus.setText("");
        } catch (RuntimeException failure) {
            interactionStatus.setText(messages.text("groupUpdateError", failure.getMessage()));
            throw failure;
        }
    }

    /**
     * Projects committed result rows into the visible presentation.
     *
     * @param result outcome produced by the operation
     */
    private void publishRows(PageResult<K, T> result) {
        renderer.show(result.rows());
        drawGroupingBar();
    }

    /** Handles a committed change to the results layout. */
    private void layoutCommitted() {
        if (closed) return;
        coordinator.cancelRestore();
        drawGroupingBar();
        updateControls(coordinator.state());
        fireCommitted();
    }

    /** Notifies listeners of a newly committed grid revision. */
    private void fireCommitted() {
        committedRevision.set(committedRevision.get() + 1);
    }

    /**
     * Rebuilds localized group chips while retaining focus on the active grouping control.
     */
    private void drawGroupingBar() {
        groupingBar.setVisible(renderer.groupingEnabled());
        groupingBar.setManaged(renderer.groupingEnabled());
        NodeFocus focus = new NodeFocus(groupingBar);
        groupingBar.getChildren().clear();
        if (renderer.groupingColumns().isEmpty())
            groupingBar
                    .getChildren()
                    .add(new Label(messages.text("groupHelp")));
        for (String id : renderer.groupingColumns()) {
            String label =
                    columnDefinitions.stream()
                            .filter(c -> c.id().equals(id))
                            .findFirst()
                            .orElseThrow()
                            .header();
            Label text = new Label(label);
            Button remove = new Button("×");
            remove.setAccessibleText(messages.text("removeGroup", label));
            remove.setOnAction(e ->
                    setGroupingColumns(
                            renderer.groupingColumns().stream()
                                    .filter(c -> !c.equals(id))
                                    .toList()));
            remove.addEventHandler(
                    javafx.scene.input.MouseEvent.DRAG_DETECTED, javafx.event.Event::consume);
            HBox chip = new HBox(6, text, remove);
            chip.getStyleClass().add("grouping-chip");
            chip.setAccessibleText(
                    messages.text("groupLevel", groupingBar.getChildren().size() + 1, label));
            chip.setFocusTraversable(true);
            renderer.gestures().chip(chip, id);
            groupingBar.getChildren().add(chip);
        }
        focus.restore(groupingBar);
    }

    /** Preserves the results surface's focus state across a refresh. */
    private static final class NodeFocus {
        /** Inside used by {@code restore()}. */
        private final boolean inside;

        /**
         * Initializes {@code NodeFocus} for {@code DataGrid}.
         *
         * @param parent enclosing node or owner used for lookup
         */
        NodeFocus(javafx.scene.Parent parent) {
            javafx.scene.Node focus =
                    parent.getScene() == null ? null : parent.getScene().getFocusOwner();
            boolean found = false;
            for (var node = focus; node != null; node = node.getParent())
                if (node == parent) found = true;
            inside = found;
        }

        /**
         * Applies prepared settings to the open grid.
         *
         * @param parent enclosing node or owner used for lookup
         */
        void restore(javafx.scene.Parent parent) {
            if (inside) parent.requestFocus();
        }
    }

    /**
     * Configure defaults without fetching. Call after column/group definitions, before
     * attachment/load.
     * @param defaults settings to use when no explicit override is present
     */
    public void configureDefaults(GridSetup defaults) {
        check();
        if (hasPublished || attachment != null || state.get().phase() != GridCoordinator.Phase.IDLE)
            throw new IllegalStateException("Configure defaults before attachment or loading");
        if (setupDefinition == null)
            throw new IllegalStateException("Configure the grid definition first");
        var prepared =
                setupDefinition
                        .prepare(
                                defaults,
                                setupMigrations,
                                coordinator.capabilities(),
                                condition -> coordinator.validateFilters(List.of(condition)))
                        .setup();
        var groups =
                prepared.grouping() == null
                        ? new GroupingSetup(defaultGrouping, List.of())
                        : prepared.grouping();
        renderer.validateGrouping(groups);
        var widths = new LinkedHashMap<String, ColumnWidth>();
        prepared.columns().forEach(c -> widths.put(c.id(), c.width()));
        renderer.show(
                List.of(),
                prepared.columns().stream().map(GridSetup.ColumnState::id).toList(),
                widths,
                groups);
        initial = new GridQuery(prepared.filters(), prepared.sort(), firstPage(prepared.page()));
        defaultGrouping = groups.columns();
        developerDefaults = snapshotSetup();
        drawGroupingBar();
        updateControls(coordinator.state());
    }

    /**
     * Builds the setup derived from the column declarations.
     *
     * @return the setup derived from the column declarations
     */
    public GridSetup defaultSetup() {
        check();
        if (developerDefaults == null) developerDefaults = snapshotSetup();
        return developerDefaults;
    }

    /**
     * Connects this grid's configuration changes to a persistence store.
     *
     * @param config settings applied to the target operation
     * @param gridId stable identifier for persisting and restoring this grid
     * @return the resulting grid persistence attachment
     */
    public GridPersistenceAttachment<K, T> attachPersistence(
            GridApplicationConfiguration config, String gridId) {
        return attachPersistence(config, gridId, null);
    }

    /**
     * Connects this grid's configuration changes to a persistence store.
     *
     * @param config settings applied to the target operation
     * @param gridId stable identifier for persisting and restoring this grid
     * @param context context in which the operation resolves its inputs
     * @return the resulting grid persistence attachment
     */
    public GridPersistenceAttachment<K, T> attachPersistence(
            GridApplicationConfiguration config, String gridId, String context) {
        check();
        if (attachment != null) throw new IllegalStateException("Persistence already attached");
        if (developerDefaults == null) developerDefaults = snapshotSetup();
        attachment =
                new GridPersistenceAttachment<>(
                        this, config, new GridSetupStore.Key(gridId, context));
        return attachment;
    }

    /**
     * Updates the grid actions associated with the persistence attachment.
     *
     * @param feedback node presenting persistence status and recovery actions
     * @param items models backing the displayed rows
     */
    void addPersistenceControls(javafx.scene.Node feedback, List<MenuItem> items) {
        getChildren().add(feedback);
        setupMenu.getItems().addAll(items);
    }

    /**
     * Updates the grid actions associated with the persistence attachment.
     *
     * @param feedback node presenting persistence status and recovery actions
     * @param items models backing the displayed rows
     */
    void removePersistenceControls(javafx.scene.Node feedback, List<MenuItem> items) {
        getChildren().remove(feedback);
        setupMenu.getItems().removeAll(items);
    }

    /**
     * Releases the grid's connection to its persistence attachment.
     *
     * @param handle native resource identifier used by the operating system
     */
    void detached(GridPersistenceAttachment<K, T> handle) {
        if (attachment == handle) attachment = null;
    }

    /** Rejects calls from outside the JavaFX application thread. */
    private static void requireFx() {
        if (!Platform.isFxApplicationThread())
            throw new IllegalStateException("Use the JavaFX application thread");
    }

    /** Checks that the grid is open and the caller can manipulate its JavaFX state. */
    private void check() {
        requireFx();
        if (closed) throw new IllegalStateException("Grid is closed");
        initialize();
    }

    /** Refreshes the grid after its local items change. */
    void refreshItems() {
        if (coordinator == null
                || closed
                || coordinator.state().phase() == GridCoordinator.Phase.IDLE) return;
        if (attachment != null) {
            var ready = attachment.ready().toCompletableFuture();
            if (!ready.isDone() || ready.isCompletedExceptionally()) return;
        }
        refresh();
    }

    /**
     * Reports initialized.
     *
     * @return {@code true} when {@code coordinator != null} evaluates to true
     */
    boolean isInitialized() {
        return coordinator != null;
    }

    /**
     * Reports set after the owner releases its resources.
     *
     * @return {@code true} when {@code closed} evaluates to true
     */
    boolean isClosed() {
        return closed;
    }

    /** Releases the resources owned by {@code DataGrid}. */
    public void close() {
        requireFx();
        if (closed) return;
        if (columnSettings != null) {
            columnSettings.close();
            columnSettings = null;
        }
        if (attachment != null) attachment.close();
        closed = true;
        columnMenu.hide();
        closeFilter();
        declaration.close();
        if (coordinator != null) coordinator.close();
        if (pendingAlert != null) {
            pendingAlert.close();
            pendingAlert = null;
        }
        if (renderer != null) renderer.close();
        selectedKey.unbind();
        selectedElement.unbind();
        selection.unbind();
        selectedKeys.unbind();
        selectedElements.unbind();
        selectedKeys.set(FXCollections.emptyObservableList());
        selectedElements.set(FXCollections.emptyObservableList());
        selectedKey.set(null);
        selectedElement.set(null);
        getChildren().clear();
    }
}
