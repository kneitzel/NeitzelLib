package de.neitzel.lib.nativeproduct;

import de.neitzel.fx.example.grid.Product;
import de.neitzel.fx.example.grid.ProductCatalog;
import de.neitzel.fx.example.grid.ProductGridDemo;
import de.neitzel.grid.GridCoordinator;
import de.neitzel.grid.GridQuery;
import de.neitzel.grid.GridRow;
import de.neitzel.grid.PageRequest;
import de.neitzel.grid.PageResult;
import de.neitzel.grid.SortKey;
import de.neitzel.grid.TextFilter;
import javafx.animation.AnimationTimer;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.stage.Stage;
import javafx.stage.Window;
import us.hebi.graalvm.reachability.annotations.ReachableFxResources;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/** Exercises the packaged product grid on a real JavaFX display and through its H2 source. */
@ReachableFxResources(value = "/de/neitzel/fx/example/grid/*.fxml", condition = Object.class)
public final class ProductGridContract {
    /** Size of the example's deterministic catalog used by this UI qualification. */
    private static final int CATALOG_SIZE = 200;

    /** Prevents construction of the process entry point. */
    private ProductGridContract() {}

    /**
     * Opens the original product demo and saves or reloads its setup.
     *
     * @param args save or restore and the shared setup path
     * @throws Exception if a control, query or shutdown step fails
     */
    public static void main(String[] args) throws Exception {
        if (args.length != 2 || !Set.of("save", "restore").contains(args[0])) {
            throw new IllegalArgumentException("Expected save|restore and setup path");
        }
        Locale.setDefault(Locale.ENGLISH);
        var setup = Path.of(args[1]);
        var failure = new CompletableFuture<Throwable>();
        var ready = new CompletableFuture<Void>();
        Platform.startup(() -> {
            Thread.currentThread().setUncaughtExceptionHandler((thread, error) -> failure.complete(error));
            Platform.setImplicitExit(false);
            ready.complete(null);
        });
        try {
            ready.get(15, TimeUnit.SECONDS);
            var catalog = new ProductCatalog(CATALOG_SIZE);
            try (catalog) {
                var stage = fx(Stage::new);
                var demo = fx(() -> new ProductGridDemo(catalog, setup));
                try {
                    fx(() -> {
                        var scene = new Scene(demo, 1120, 900);
                        demo.install(scene);
                        stage.setScene(scene);
                        stage.show();
                        return null;
                    });
                    awaitPresentation();
                    await(() -> matches(demo, List.of(), List.of(), 0, CATALOG_SIZE), failure);
                    checkPage(demo, List.of(1L));
                    if (args[0].equals("save")) {
                        save(demo, setup, failure);
                    } else {
                        restore(demo, failure);
                    }
                } finally {
                    fx(() -> {
                        try {
                            demo.close();
                        } finally {
                            stage.close();
                        }
                        return null;
                    });
                }
            }
            require(catalog.workers.isTerminated(), "catalog workers terminated after the window closed");
            try (var connection = catalog.database.getConnection()) {
                throw new AssertionError("Closed catalog pool accepted another connection");
            } catch (IllegalStateException disposed) {
                require(catalog.database.getActiveConnections() == 0, "closed pool has no borrowed connections");
            }
            if (failure.isDone()) throw new AssertionError("JavaFX application thread failed", failure.getNow(null));
            System.out.println("Product DataGrid " + args[0] + " passed");
        } finally {
            Platform.exit();
        }
    }

    /**
     * Edits the built-in filter, pages the result and saves a non-default configuration.
     *
     * @param demo the real product demo
     * @param setup path of the saved setup
     * @param failure records uncaught FX thread errors
     * @throws Exception if a query or UI action fails
     */
    private static void save(ProductGridDemo demo, Path setup, CompletableFuture<Throwable> failure) throws Exception {
        filter(demo, "Product");
        var product = text("Product");
        await(() -> matches(demo, product, List.of(), 0, 182), failure);
        fx(() -> {
            Node header = header(demo, "name").lookup(".column-header");
            header.fireEvent(new MouseEvent(MouseEvent.MOUSE_CLICKED, 1, 1, 1, 1, MouseButton.PRIMARY,
                    1, false, false, false, false, false, false, false, false, false, true, null));
            return null;
        });
        var sorted = List.of(new SortKey("name", SortKey.Direction.ASCENDING));
        await(() -> matches(demo, product, sorted, 0, 182), failure);
        fire(demo, "Next page", true);
        await(() -> matches(demo, product, sorted, 1, 182), failure);
        checkPage(demo, List.of(139L));

        fire(demo, "Previous page", true);
        await(() -> matches(demo, product, sorted, 0, 182), failure);
        checkPage(demo, List.of(137L));

        filter(demo, "%");
        await(() -> matches(demo, text("%"), sorted, 0, 1), failure);
        checkPage(demo, List.of(9L));
        filter(demo, "no such product #9813");
        await(() -> matches(demo, text("no such product #9813"), sorted, 0, 0), failure);
        checkPage(demo, List.of());

        filter(demo, "Product");
        await(() -> matches(demo, product, sorted, 0, 182), failure);
        var baselineGeneration = fx(() -> demo.grid.stateProperty().get().generation());
        fire(demo, "Late failure then success", false);
        await(() -> demo.grid.stateProperty().get().generation() > baselineGeneration
                && matches(demo, product, sorted, 0, 182), failure);
        fire(demo, "Next page", true);
        await(() -> demo.diagnostics.getText().contains("obsolete completion")
                && matches(demo, product, sorted, 1, 182), failure);
        checkPage(demo, List.of(139L));
        fire(demo, "Save setup", false);
        require(Files.isRegularFile(setup), "product demo persisted the setup");
    }

    /**
     * Restores the previous process's sorted and filtered second page.
     *
     * @param demo fresh product demo
     * @param failure records uncaught FX thread errors
     * @throws Exception if the restored result cannot be displayed
     */
    private static void restore(ProductGridDemo demo, CompletableFuture<Throwable> failure) throws Exception {
        fire(demo, "Load setup", false);
        var product = text("Product");
        var sorted = List.of(new SortKey("name", SortKey.Direction.ASCENDING));
        await(() -> matches(demo, product, sorted, 0, 182), failure);
        checkPage(demo, List.of(137L));
        fire(demo, "Next page", true);
        await(() -> matches(demo, product, sorted, 1, 182), failure);
        checkPage(demo, List.of(139L));
    }

    /**
     * Enters a literal text condition through the real built-in popup and its Apply button.
     *
     * @param demo live product demo
     * @param operand text searched case-insensitively
     * @throws Exception if the editor cannot be opened
     */
    private static void filter(ProductGridDemo demo, String operand) throws Exception {
        fx(() -> {
            ((Button) header(demo, "name").lookup(".filter-button")).fire();
            Parent popup = Window.getWindows().stream().filter(Window::isShowing).map(Window::getScene)
                    .map(Scene::getRoot).filter(root -> root.lookup("#operand") instanceof TextField)
                    .findFirst().orElseThrow();
            require(((Label) popup.lookup("#scope")).getText().contains("Current page only"),
                    "name filter advertises its current-page checklist");
            var mode = (ComboBox<?>) popup.lookup("#mode");
            mode.getSelectionModel().select(mode.getItems().indexOf("Comparison"));
            var operator = (ComboBox<?>) popup.lookup("#operator");
            ((CheckBox) popup.lookup("#caseSensitive")).setSelected(false);
            operator.getSelectionModel().select(operator.getItems().indexOf("CONTAINS"));
            var input = (TextField) popup.lookup("#operand");
            input.replaceText(0, input.getLength(), operand);
            Button apply = (Button) popup.lookup("#filter-ok");
            require(!apply.isDisabled(), "valid comparison can be applied");
            apply.fire();
            return null;
        });
    }

    /**
     * Finds the rendered sortable cell that owns the named column's controls.
     *
     * @param demo active product demo
     * @param column stable column identifier
     * @return column header cell
     */
    private static Node header(ProductGridDemo demo, String column) {
        return demo.grid.lookupAll(".column-cell").stream().filter(node -> column.equals(node.getUserData())
                && node.lookup(".column-header") != null).findFirst().orElseThrow();
    }

    /**
     * Activates an actual paging or demo button.
     *
     * @param demo active product demo
     * @param label visible or accessible caption
     * @param accessible whether the button has an icon instead of text
     * @throws Exception if no enabled button is found
     */
    private static void fire(ProductGridDemo demo, String label, boolean accessible) throws Exception {
        fx(() -> {
            Button button = demo.lookupAll(".button").stream().filter(Button.class::isInstance)
                    .map(Button.class::cast).filter(b -> label.equals(accessible ? b.getAccessibleText() : b.getText()))
                    .findFirst().orElseThrow(() -> new AssertionError("Button unavailable: " + label));
            require(!button.isDisabled(), "enabled button " + label);
            button.fire();
            return null;
        });
    }

    /**
     * Builds the expected comparison selected by the filter controls.
     *
     * @param operand literal substring
     * @return requested filter list
     */
    private static List<TextFilter> text(String operand) {
        return List.of(new TextFilter("name", TextFilter.Operator.CONTAINS, operand, false));
    }

    /**
     * Checks the settled query for the requested interaction and count.
     *
     * @param demo active product demo
     * @param filters expected conditions
     * @param sort expected sort order
     * @param index expected zero-based page index
     * @param total expected matching rows
     * @return whether the requested result is actually displayed
     */
    private static boolean matches(
            ProductGridDemo demo, List<TextFilter> filters, List<SortKey> sort, int index, long total) {
        var state = demo.grid.stateProperty().get();
        if (state.phase() == GridCoordinator.Phase.ERROR) throw new AssertionError("Grid query failed", state.error());
        GridQuery displayed = state.displayed();
        return state.phase() == GridCoordinator.Phase.READY && displayed != null
                && displayed.page() instanceof PageRequest.Paged page && page.pageIndex() == index
                && displayed.filters().equals(filters) && displayed.sort().equals(sort)
                && state.result().total().orElseThrow() == total;
    }

    /**
     * Compares a completed JDBC page and the rendered FXML rows to the same memory query.
     *
     * @param demo active product demo
     * @param knownKeys independently known first row keys for small or initial pages
     * @throws Exception if the results differ or rendering fails
     */
    private static void checkPage(ProductGridDemo demo, List<Long> knownKeys) throws Exception {
        var query = fx(() -> demo.grid.stateProperty().get().displayed());
        PageResult<Long, Product> memory = demo.catalog.memory.query(query).result()
                .toCompletableFuture().get(15, TimeUnit.SECONDS);
        fx(() -> {
            require("jdbc-h2".equals(demo.grid.getSource().filterExecutionId()), "selected GridSource speaks H2");
            require(memory.equals(demo.grid.stateProperty().get().result()), "displayed JDBC page equals memory");
            var expected = memory.rows().stream().map(GridRow::key).toList();
            require(expected.subList(0, knownKeys.size()).equals(knownKeys), "known deterministic product keys");
            demo.applyCss();
            demo.layout();
            var visible = new ArrayList<Map.Entry<Long, String>>();
            collectRows(demo.grid, visible);
            var expectedLabels = memory.rows().stream().map(row -> Map.entry(row.key(),
                    row.model().name() == null ? "(missing)" : row.model().name())).toList();
            require(visible.equals(expectedLabels), "physical FXML row keys, names and order: " + visible);
            return null;
        });
    }

    /**
     * Reads the actual FXML row keys and names in scene-graph order.
     *
     * @param node root of the subtree being inspected
     * @param rows identifiers and labels accumulated in visible row order
     */
    private static void collectRows(Node node, List<Map.Entry<Long, String>> rows) {
        if (node.getStyleClass().contains("result-row") && node.isVisible()) {
            var key = Long.parseLong(((Label) node.lookup("#id")).getText());
            rows.add(Map.entry(key, ((Label) node.lookup("#name")).getText()));
        } else if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) collectRows(child, rows);
        }
    }

    /**
     * Lets native window presentation settle before opening an auto-hide popup.
     *
     * @throws Exception if window presentation fails or exceeds the deadline
     */
    private static void awaitPresentation() throws Exception {
        var completed = new CompletableFuture<Void>();
        fx(() -> {
            new AnimationTimer() {
                /** Number of presentation callbacks seen by the pending window. */
                private int frames;

                /** {@inheritDoc} */
                @Override public void handle(long now) {
                    if (++frames == 2) {
                        stop();
                        completed.complete(null);
                    }
                }
            }.start();
            return null;
        });
        completed.get(10, TimeUnit.SECONDS);
    }

    /**
     * Waits for an observable result without blocking the application thread.
     *
     * @param condition JavaFX state to observe
     * @param failure records uncaught FX thread errors
     * @throws Exception if the condition cannot be observed within the deadline
     */
    private static void await(BooleanSupplier condition, CompletableFuture<Throwable> failure) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (System.nanoTime() < deadline) {
            if (failure.isDone()) throw new AssertionError("JavaFX application thread failed", failure.getNow(null));
            if (fx(condition::getAsBoolean)) return;
            Thread.sleep(25);
        }
        throw new AssertionError("Timed out waiting for the displayed grid result");
    }

    /**
     * Dispatches a bounded operation to the JavaFX application thread.
     *
     * @param action UI operation
     * @param <T> action result type
     * @return produced result
     * @throws Exception if dispatch, execution or completion fails
     */
    private static <T> T fx(Callable<T> action) throws Exception {
        var task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(15, TimeUnit.SECONDS);
    }

    /**
     * Fails with a label that identifies the observable contract.
     *
     * @param condition test outcome
     * @param behavior expected behavior
     */
    private static void require(boolean condition, String behavior) {
        if (!condition) throw new AssertionError(behavior);
    }
}
