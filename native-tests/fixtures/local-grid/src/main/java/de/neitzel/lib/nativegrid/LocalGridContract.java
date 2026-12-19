package de.neitzel.lib.nativegrid;

import de.neitzel.fx.grid.filter.FilterColumn;
import de.neitzel.fx.grid.filter.FilterEditors;
import de.neitzel.fx.view.DataGrid;
import de.neitzel.fx.view.ResultRow;
import de.neitzel.gson.grid.GridSetupJson;
import de.neitzel.gson.grid.JsonGridSetupStore;
import de.neitzel.grid.ColumnWidth;
import de.neitzel.grid.FilterCapabilities;
import de.neitzel.grid.FilterValue;
import de.neitzel.grid.GridCoordinator;
import de.neitzel.grid.GridRow;
import de.neitzel.grid.GridSetup;
import de.neitzel.grid.GridSetupStore;
import de.neitzel.grid.GroupPath;
import de.neitzel.grid.GroupingSetup;
import de.neitzel.grid.SortKey;
import de.neitzel.grid.TextFilter;
import javafx.animation.AnimationTimer;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Labeled;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.stage.Stage;
import javafx.stage.Window;
import us.hebi.graalvm.reachability.annotations.ReachableFxResources;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Cold-process contract for the JDBC-free packaged DataGrid. */
@ReachableFxResources(value = "/de/neitzel/lib/nativegrid/*.fxml", condition = Object.class)
public final class LocalGridContract {

    /** Application-owned identifier for the custom prefix editor. */
    private static final String PREFIX_EDITOR = "catalog.prefix";

    /** Persisted layout key shared by both process invocations. */
    private static final GridSetupStore.Key SETUP = new GridSetupStore.Key("recordGrid", null);

    /** Group that contains the first filtered record. */
    private static final GroupPath TOOLS =
            new GroupPath(List.of(new GroupPath.Segment("caption", new FilterValue.Text("Tools"))));

    /** Deterministic rows exposing declaration accessors and paging boundaries. */
    private static final List<CatalogItem> ITEMS = List.of(
            new CatalogItem(7, "Alpine", "Tools"), new CatalogItem(9, "Apricot", "Fruit"),
            new CatalogItem(3, "Apple", "Fruit"), new CatalogItem(2, "Berry", "Fruit"));

    /** Prevents construction of this command-line entry point. */
    private LocalGridContract() {}

    /**
     * Starts the packaged fixture in either save or restore mode.
     * @param args operation and common setup-storage directory
     * @throws Exception if the UI or storage operation fails
     */
    public static void main(String[] args) throws Exception {
        if (args.length != 2 || !Set.of("save", "restore").contains(args[0])) {
            throw new IllegalArgumentException("Expected save|restore and storage directory");
        }
        var storage = new JsonGridSetupStore(Path.of(args[1]), new GridSetupJson());
        Locale.setDefault(Locale.ENGLISH);
        Platform.startup(() -> Platform.setImplicitExit(false));
        try {
            if (args[0].equals("save")) {
                exerciseBeanGrid();
                var priorRevision = storage.revision(SETUP);
                storage.save(SETUP, priorRevision, saveRecordGrid());
            } else {
                restoreRecordGrid(storage.load(SETUP).setup());
            }
            System.out.println("Local DataGrid " + args[0] + " passed");
        } finally {
            Platform.exit();
        }
    }

    /**
     * Verifies the default presentation reads JavaBean accessors and an ID-only column.
     * @throws Exception if the declarative grid cannot load or render
     */
    private static void exerciseBeanGrid() throws Exception {
        var grid = fx(() -> load("BeanGrid.fxml", List.of(new StockItem(42, "Bean title", "B-42", "Bean group"))));
        var window = fx(() -> show(grid));
        try {
            fx(grid::loadAsync).toCompletableFuture().get(15, TimeUnit.SECONDS);
            fx(() -> {
                rows(grid, 1, List.of(42L));
                require(label(grid, "Bean title") && label(grid, "B-42"), "JavaBean value and ID fallback");
                require(group(grid, "Bean group").isVisible(), "JavaBean grouping attribute");
                return null;
            });
        } finally {
            close(grid, window);
        }
    }

    /**
     * Interacts with the typed row and editor factories and captures a configured setup.
     * @return layout and query state obtained from the visible grid
     * @throws Exception if the UI does not complete the expected operations
     */
    private static GridSetup saveRecordGrid() throws Exception {
        var grid = fx(LocalGridContract::recordGrid);
        var window = fx(() -> show(grid));
        try {
            awaitPresentation();
            fx(() -> {
                require(grid.groupingColumns().isEmpty(), "fresh grid starts ungrouped");
                grid.setGroupingColumns(List.of("caption"));
                return grid.loadAsync();
            }).toCompletableFuture().get(15, TimeUnit.SECONDS);
            fx(() -> {
                rows(grid, 4, List.of(2L, 3L));
                grid.setSort(new SortKey("caption", SortKey.Direction.ASCENDING));
                return null;
            });
            await(() -> keys(grid).equals(List.of(7L, 3L)));
            fx(() -> {
                button(grid, ".filter-button").fire();
                var popup = Window.getWindows().stream().filter(Window::isShowing)
                        .map(Window::getScene).map(Scene::getRoot)
                        .filter(root -> root.lookup("#prefix") != null).findFirst().orElseThrow();
                ((TextField) popup.lookup("#prefix")).setText("A");
                button(popup, "#filter-ok").fire();
                return null;
            });
            await(() -> grid.stateProperty().get().result().total().orElseThrow() == 3);
            fx(() -> {
                rows(grid, 3, List.of(7L, 3L));
                grid.select(7L);
                require(grid.selectedElementProperty().get().id() == 7, "selection by record key");
                require(label(grid, "row: Alpine"), "typed row factory renders the record");
                group(grid, "Tools").fire();
                require(grid.selectedElementProperty().get() == null && grid.selectedKeyProperty().get() == 7,
                        "collapse hides the row while preserving its key");
                group(grid, "Tools").fire();
                require(grid.selectedElementProperty().get().id() == 7, "expansion restores visible selection");
                page(grid, "Next page").fire();
                return null;
            });
            await(() -> keys(grid).equals(List.of(9L)));
            fx(() -> {
                rows(grid, 3, List.of(9L));
                require(grid.selectedKeyProperty().get() == 7 && grid.selectedElementProperty().get() == null,
                        "paging preserves the off-page key");
                page(grid, "Previous page").fire();
                return null;
            });
            await(() -> keys(grid).equals(List.of(7L, 3L)));
            return fx(() -> {
                group(grid, "Tools").fire();
                grid.setColumnOrder(List.of("id", "caption"));
                grid.setColumnWidth("caption", new ColumnWidth.Explicit(210));
                return grid.snapshotSetup();
            });
        } finally {
            close(grid, window);
        }
    }

    /**
     * Restores the first process's setup in a newly opened, independent grid.
     * @param setup setup decoded from the application-owned JSON store
     * @throws Exception if a setup value is unavailable or not applied
     */
    private static void restoreRecordGrid(GridSetup setup) throws Exception {
        require(setup != null, "previous process saved a setup");
        var grid = fx(LocalGridContract::recordGrid);
        var window = fx(() -> show(grid));
        try {
            fx(() -> {
                require(grid.groupingColumns().isEmpty(), "restart uses an ungrouped declaration");
                return grid.restoreSetupAsync(setup);
            }).toCompletableFuture().get(15, TimeUnit.SECONDS);
            fx(() -> {
                rows(grid, 3, List.of(7L, 3L));
                var current = grid.snapshotSetup();
                require(current.columns().stream().map(GridSetup.ColumnState::id).toList().equals(List.of("id", "caption")),
                        "restored column order");
                require(current.columns().getLast().width().equals(new ColumnWidth.Explicit(210)),
                        "restored column width");
                require(current.filters().equals(List.of(new TextFilter("caption", TextFilter.Operator.STARTS_WITH, "A", false))),
                        "restored filter");
                require(grid.groupingColumns().equals(List.of("caption"))
                        && current.grouping().choices().contains(new GroupingSetup.Choice(TOOLS, false)) && !label(grid, "row: Alpine"), "restored group layout and collapse");
                group(grid, "Tools").fire();
                require(label(grid, "row: Alpine"), "restored groups remain interactive");
                return null;
            });
        } finally {
            close(grid, window);
        }
    }

    /**
     * Creates the FXML grid with the application's typed row and filter factories.
     * @return grid whose data source is the local observable collection
     * @throws IOException if the packaged FXML cannot be loaded
     */
    private static DataGrid<Long, CatalogItem> recordGrid() throws IOException {
        var grid = load("RecordGrid.fxml", ITEMS);
        grid.setRowFactory(item -> {
            var id = new Label(Long.toString(item.id()));
            var title = new Label("row: " + item.title());
            return new ResultRow(new HBox(id, title), Map.of("id", id, "caption", title), () -> {});
        });
        grid.initialize();
        var editors = FilterEditors.builtIns();
        editors.register(new FilterEditors.Registration(PREFIX_EDITOR,
                new FilterCapabilities(true, true, Set.of()), Set.of("neitzel.text"), PrefixEditor::new));
        grid.setFilterEditors(editors);
        grid.configureFilter("caption", new FilterColumn(PREFIX_EDITOR, Locale.ENGLISH, false,
                false, null, null, FilterColumn.Checklist.DISABLED, null));
        return grid;
    }

    /**
     * Loads a packaged FXML control with application-supplied rows.
     * @param <T> row model type
     * @param resource FXML document name
     * @param items rows supplied through the loader namespace
     * @return declarative grid configured for those rows
     * @throws IOException if the FXML root cannot be loaded
     */
    private static <T> DataGrid<Long, T> load(String resource, List<T> items) throws IOException {
        var loader = new FXMLLoader(LocalGridContract.class.getResource(resource));
        loader.getNamespace().put("rows", FXCollections.observableArrayList(items));
        return loader.load();
    }

    /**
     * Shows the grid with real JavaFX skins and CSS.
     * @param grid control to display
     * @return window owning the grid and its popup
     */
    private static Stage show(DataGrid<?, ?> grid) {
        var stage = new Stage();
        stage.setScene(new Scene(grid, 700, 500));
        stage.show();
        grid.applyCss();
        grid.layout();
        return stage;
    }

    /**
     * Closes the grid resources and its window on the toolkit thread.
     * @param grid grid to close
     * @param window window that owns the grid
     * @throws Exception if the toolkit cannot perform cleanup
     */
    private static void close(DataGrid<?, ?> grid, Stage window) throws Exception {
        fx(() -> {
            try {
                grid.close();
            } finally {
                window.close();
            }
            return null;
        });
    }

    /**
     * Reads the current result's stable row keys in display order.
     * @param grid grid offering the displayed result
     * @return ordered row keys, or an empty list before a result exists
     */
    private static List<Long> keys(DataGrid<Long, ?> grid) {
        var result = grid.stateProperty().get().result();
        return result == null ? List.of() : result.rows().stream().map(GridRow::key).toList();
    }

    /**
     * Asserts published state matches the expected count and sequence of keys.
     * @param grid grid offering the displayed result
     * @param count expected exact filtered count
     * @param keys expected keys of the visible page
     */
    private static void rows(DataGrid<Long, ?> grid, long count, List<Long> keys) {
        var state = grid.stateProperty().get();
        require(state.phase() == GridCoordinator.Phase.READY && state.result().total().orElseThrow() == count
                && keys(grid).equals(keys), "displayed page and exact count: " + state);
    }

    /**
     * Looks up a real control button in its displayed scene.
     * @param root container to search
     * @param selector JavaFX CSS selector for the button
     * @return button associated with the selector
     */
    private static Button button(Parent root, String selector) {
        return (Button) Objects.requireNonNull(root.lookup(selector), selector);
    }

    /**
     * Finds the grid's real pagination action by its accessible name.
     * @param grid displayed control
     * @param name accessible action name
     * @return the paging button
     */
    private static Button page(DataGrid<?, ?> grid, String name) {
        return grid.lookupAll(".button").stream().filter(Button.class::isInstance)
                .map(Button.class::cast).filter(button -> name.equals(button.getAccessibleText()))
                .findFirst().orElseThrow();
    }

    /**
     * Looks up the heading for a specific group on the current page.
     * @param grid displayed control
     * @param name displayed group name
     * @return group heading button
     */
    private static Button group(DataGrid<?, ?> grid, String name) {
        return grid.lookupAll(".group-heading").stream().filter(Button.class::isInstance)
                .map(Button.class::cast).filter(button -> button.getText().contains(name))
                .findFirst().orElseThrow();
    }

    /**
     * Checks whether a rendered control contains the expected visible text.
     * @param grid displayed control
     * @param text exact text to find
     * @return whether the text appears in a labeled control
     */
    private static boolean label(DataGrid<?, ?> grid, String text) {
        return grid.lookupAll(".label").stream().filter(Labeled.class::isInstance)
                .map(Labeled.class::cast).anyMatch(label -> text.equals(label.getText()));
    }

    /**
     * Waits for queued page and filter updates from outside the FX thread.
     * @param condition predicate evaluated against the current published state
     * @throws Exception if the predicate remains false or toolkit execution fails
     */
    private static void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        do {
            if (fx(condition::getAsBoolean)) return;
            Thread.sleep(25);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("Grid result did not reach the requested state");
    }

    /**
     * Lets the owner window render before an auto-hiding popup can be opened.
     * @throws Exception if the FX toolkit does not present the scene
     */
    private static void awaitPresentation() throws Exception {
        var presented = new CompletableFuture<Void>();
        fx(() -> {
            new AnimationTimer() {
                /** Number of presentation pulses received since the stage was shown. */
                private int frames;

                /** {@inheritDoc} */
                @Override public void handle(long now) {
                    if (++frames < 2) return;
                    stop();
                    presented.complete(null);
                }
            }.start();
            return null;
        });
        presented.get(10, TimeUnit.SECONDS);
    }

    /**
     * Executes a fixture action on the JavaFX application thread.
     * @param <T> action result type
     * @param action action to execute
     * @return completed action result
     * @throws Exception if the action fails or times out
     */
    private static <T> T fx(Callable<T> action) throws Exception {
        var result = new FutureTask<>(action);
        Platform.runLater(result);
        return result.get(15, TimeUnit.SECONDS);
    }

    /**
     * Exposes a failed runtime assertion through the process exit code.
     * @param condition observed result
     * @param description operation that should have succeeded
     */
    private static void require(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }
}
