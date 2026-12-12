package de.neitzel.fx.view;

import static org.junit.jupiter.api.Assertions.*;

import de.neitzel.fx.grid.filter.FilterColumn;
import de.neitzel.grid.*;

import javafx.animation.AnimationTimer;
import javafx.application.Platform;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.*;

import org.junit.jupiter.api.*;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Exercises data grid setup through its observable behavior and failure cases. */
class DataGridSetupTest {

    /** Creates the DataGridSetupTest fixture. */
    DataGridSetupTest() {}

    /**
     * Starts the JavaFX toolkit before exercising the fixture.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @BeforeAll
    static void start() throws Exception {
        DataGridTest.start();
        DataGridTest.fx(() -> Platform.setImplicitExit(false));
    }

    /** Supplies the source fixture for {@code DataGridSetupTest}. */
    static class Source implements GridSource<Integer, String> {

        /** Creates the Source fixture. */
        Source() {}

        /** Counter recording submitted queries. */
        List<GridQuery> queries = new ArrayList<>();
        /** Options controlling how the operation runs. */
        List<QueryOptions> options = new ArrayList<>();
        /** Operation retained until its decision or result becomes available. */
        List<CompletableFuture<PageResult<Integer, String>>> pending = new ArrayList<>();

        /**
         * Describes the operations and typed conditions this source can execute.
         *
         * @return the operations and typed conditions this source can execute
         */
        public SourceCapabilities capabilities() {
            return new SourceCapabilities(true, true, 100);
        }

        /**
         * Identifies the filter evaluator used by the selected data source.
         *
         * @return stable identifier of the evaluator used to execute conditions
         */
        public String filterExecutionId() {
            return "local";
        }

        /**
         * Checks the requested condition against the source's supported semantics before execution.
         *
         * @param filter typed condition applied to a mapped column
         */
        public void validateFilter(FilterCondition filter) {
            if (!(filter instanceof TextFilter))
                throw new UnsupportedOperationException("Only text comparisons supported");
        }

        /**
         * Provides the query step used by {@code DataGridSetupTest}.
         *
         * @param q requested filtering, ordering and page
         * @return the query step used by {@code DataGridSetupTest}
         */
        public QueryExecution<Integer, String> query(GridQuery q) {
            return query(q, QueryOptions.defaults());
        }

        /**
         * Provides the query step used by {@code DataGridSetupTest}.
         *
         * @param q requested filtering, ordering and page
         * @param o consent and threshold settings for the requested execution
         * @return the query step used by {@code DataGridSetupTest}
         */
        public QueryExecution<Integer, String> query(GridQuery q, QueryOptions o) {
            queries.add(q);
            options.add(o);
            var f = new CompletableFuture<PageResult<Integer, String>>();
            pending.add(f);
            return new QueryExecution<>() {
                /** {@inheritDoc} */
                public CompletionStage<PageResult<Integer, String>> result() {
                    return f;
                }

                /** {@inheritDoc} */
                public void cancel() {}
            };
        }

        /**
         * Builds a successful result for the simulated source operation.
         *
         * @param index zero-based position within the ordered items
         * @param model application object represented by the view or result row
         */
        void success(int index, String model) {
            pending.get(index)
                    .complete(
                            new PageResult<>(
                                    queries.get(index).page(),
                                    List.of(new GridRow<>(9, model)),
                                    OptionalLong.of(1),
                                    false));
        }
    }

    /** Supplies the harness fixture for {@code DataGridSetupTest}. */
    static class Harness {
        /** Source of the values used by the operation. */
        Source source = new Source();
        /** Set after listeners and UI resources have been detached. */
        AtomicInteger disposed = new AtomicInteger();
        /** Grid whose query or presentation is being exercised. */
        DataGrid<Integer, String> grid;

        /** Initializes the harness fixture for {@code DataGridSetupTest}. */
        Harness() {
            grid =
                    new DataGrid<>(
                            List.of(
                                    new ResultColumn("a", "A", 100, 50, 200, -1),
                                    new ResultColumn("b", "B", 80, 40, 200, -1)),
                            value -> {
                                if (value.equals("bad"))
                                    throw new IllegalArgumentException("Cannot construct row");
                                var a = new Label(value);
                                var b = new Label(value);
                                return new ResultRow(
                                        new HBox(a, b),
                                        Map.of("a", a, "b", b),
                                        disposed::incrementAndGet);
                            },
                            source);
            grid.configureSetups("items", 1, Map.of("a", "text", "b", "text"), Map.of());
        }

        /**
         * Builds the candidate setup used for the restore scenario.
         *
         * @param page bounded page or all-row selection
         * @return the candidate setup used for the restore scenario
         */
        GridSetup candidate(PageRequest page) {
            return new GridSetup(
                    1,
                    "items",
                    1,
                    List.of(
                            new GridSetup.ColumnState("b", "text", new ColumnWidth.Explicit(999)),
                            new GridSetup.ColumnState("a", "text", new ColumnWidth.Default())),
                    List.of(new SortKey("b", SortKey.Direction.DESCENDING)),
                    List.of(new TextFilter("a", TextFilter.Operator.CONTAINS, "v", false)),
                    page);
        }
    }

    /**
     * Provides the create step used by {@code DataGridSetupTest}.
     *
     * @return the create step used by {@code DataGridSetupTest}
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    static Harness create() throws Exception {
        var ref = new AtomicReference<Harness>();
        DataGridTest.fx(() -> ref.set(new Harness()));
        return ref.get();
    }

    /**
     * Reports whether the requested fixture data or document has finished loading.
     *
     * @param h fixture containing the grid and its controlled source
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    static void loaded(Harness h) throws Exception {
        DataGridTest.fx(h.grid::load);
        DataGridTest.drain();
        DataGridTest.fx(() -> h.source.success(0, "old"));
        DataGridTest.drain();
    }

    /**
     * Checks that startup restore issues one query and publishes layout and rows together.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Test
    void startupRestoreIssuesOneQueryAndPublishesLayoutAndRowsTogether() throws Exception {
        var h = create();
        var original = new AtomicReference<GridSetup>();
        DataGridTest.fx(
                () -> {
                    original.set(h.grid.snapshotSetup());
                    h.grid.select(9);
                    h.grid.restoreSetup(h.candidate(new PageRequest.Paged(0, 25)));
                    assertTrue(h.source.queries.isEmpty());
                    assertEquals(original.get(), h.grid.snapshotSetup());
                });
        DataGridTest.drain();
        DataGridTest.fx(
                () -> {
                    assertEquals(1, h.source.queries.size());
                    assertEquals(new PageRequest.Paged(0, 25), h.source.queries.getFirst().page());
                    h.source.success(0, "value");
                });
        DataGridTest.drain();
        DataGridTest.fx(
                () -> {
                    var saved = h.grid.snapshotSetup();
                    assertEquals(
                            List.of("b", "a"),
                            saved.columns().stream().map(GridSetup.ColumnState::id).toList());
                    assertEquals(new ColumnWidth.Explicit(200), saved.columns().getFirst().width());
                    assertEquals(1, h.grid.restorationAdjustmentsProperty().get().size());
                    assertEquals("value", h.grid.selectedElementProperty().get());
                    h.grid.close();
                });
    }

    /**
     * Checks that decode validation query and row construction failures preserve committed state.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Test
    void decodeValidationQueryAndRowConstructionFailuresPreserveCommittedState() throws Exception {
        var h = create();
        loaded(h);
        var before = new AtomicReference<GridSetup>();
        DataGridTest.fx(
                () -> {
                    before.set(h.grid.snapshotSetup());
                    h.grid.restoreSetup(
                            () -> {
                                throw new IllegalArgumentException("Malformed JSON");
                            });
                    assertEquals(1, h.source.queries.size());
                    assertEquals(before.get(), h.grid.snapshotSetup());
                    var invalid = h.candidate(new PageRequest.Paged(0, 25));
                    h.grid.restoreSetup(
                            new GridSetup(
                                    1,
                                    "wrong",
                                    1,
                                    invalid.columns(),
                                    invalid.sort(),
                                    invalid.filters(),
                                    invalid.page()));
                    assertEquals(1, h.source.queries.size());
                    h.grid.restoreSetup(invalid);
                });
        DataGridTest.drain();
        DataGridTest.fx(
                () ->
                        h.source
                                .pending
                                .getLast()
                                .completeExceptionally(new IllegalStateException("offline")));
        DataGridTest.drain();
        DataGridTest.fx(
                () -> {
                    assertEquals(before.get(), h.grid.snapshotSetup());
                    assertEquals(GridCoordinator.Phase.ERROR, h.grid.stateProperty().get().phase());
                    assertEquals(
                            "old", h.grid.stateProperty().get().result().rows().getFirst().model());
                    h.grid.restoreSetup(h.candidate(new PageRequest.Paged(0, 25)));
                });
        DataGridTest.drain();
        DataGridTest.fx(() -> h.source.success(h.source.queries.size() - 1, "bad"));
        DataGridTest.drain();
        DataGridTest.fx(
                () -> {
                    assertEquals(before.get(), h.grid.snapshotSetup());
                    assertEquals(0, h.disposed.get());
                    assertTrue(
                            h.grid.stateProperty()
                                    .get()
                                    .error()
                                    .getMessage()
                                    .contains("construct"));
                    h.grid.close();
                });
    }

    /**
     * Checks that newer query and layout changes supersede restore and late approval.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Test
    void newerQueryAndLayoutChangesSupersedeRestoreAndLateApproval() throws Exception {
        var h = create();
        loaded(h);
        var guard = new CompletableFuture<Boolean>();
        DataGridTest.fx(
                () -> {
                    h.grid.setEditGuard(q -> guard);
                    h.grid.restoreSetup(h.candidate(new PageRequest.Paged(0, 25)));
                });
        DataGridTest.drain();
        DataGridTest.fx(
                () -> {
                    h.grid.setEditGuard(q -> CompletableFuture.completedFuture(true));
                    h.grid.setFilters(
                            List.of(new TextFilter("a", TextFilter.Operator.EQUALS, "new", true)));
                    guard.complete(true);
                });
        DataGridTest.drain();
        DataGridTest.fx(
                () -> {
                    assertEquals(2, h.source.queries.size());
                    assertEquals(new PageRequest.Paged(0, 50), h.source.queries.getLast().page());
                    h.source.success(1, "new");
                });
        DataGridTest.drain();
        DataGridTest.fx(() -> h.grid.restoreSetup(h.candidate(new PageRequest.Paged(0, 25))));
        DataGridTest.drain();
        DataGridTest.fx(
                () -> {
                    h.grid.setColumnWidth("a", new ColumnWidth.Explicit(150));
                    h.source.success(2, "late");
                });
        DataGridTest.drain();
        DataGridTest.fx(
                () -> {
                    assertEquals(
                            "new", h.grid.stateProperty().get().result().rows().getFirst().model());
                    assertEquals("a", h.grid.snapshotSetup().columns().getFirst().id());
                    assertEquals(
                            new ColumnWidth.Explicit(150),
                            h.grid.snapshotSetup().columns().getFirst().width());
                    h.grid.close();
                });
    }

    /**
     * Checks that all restore requires fresh confirmation and cancel does not install layout.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Test
    void allRestoreRequiresFreshConfirmationAndCancelDoesNotInstallLayout() throws Exception {
        var h = create();
        loaded(h);
        var before = new AtomicReference<GridSetup>();
        var confirmation = new CompletableFuture<Boolean>();
        DataGridTest.fx(
                () -> {
                    before.set(h.grid.snapshotSetup());
                    h.grid.setAllConfirmation((q, n) -> confirmation);
                    h.grid.restoreSetup(h.candidate(new PageRequest.All()));
                });
        DataGridTest.drain();
        DataGridTest.fx(
                () ->
                        h.source
                                .pending
                                .getLast()
                                .completeExceptionally(new AllRowsConfirmationRequired(1001)));
        DataGridTest.drain();
        DataGridTest.fx(
                () -> {
                    assertEquals(before.get(), h.grid.snapshotSetup());
                    confirmation.complete(false);
                });
        DataGridTest.drain();
        DataGridTest.fx(
                () -> {
                    assertEquals(before.get(), h.grid.snapshotSetup());
                    h.grid.setAllConfirmation((q, n) -> CompletableFuture.completedFuture(true));
                    h.grid.restoreSetup(h.candidate(new PageRequest.All()));
                });
        DataGridTest.drain();
        DataGridTest.fx(
                () -> {
                    assertFalse(h.source.options.getLast().allApproved());
                    h.source
                            .pending
                            .getLast()
                            .completeExceptionally(new AllRowsConfirmationRequired(1001));
                });
        DataGridTest.drain();
        DataGridTest.fx(
                () -> {
                    assertTrue(h.source.options.getLast().allApproved());
                    h.source.success(h.source.queries.size() - 1, "all");
                });
        DataGridTest.drain();
        DataGridTest.fx(
                () -> {
                    assertInstanceOf(PageRequest.All.class, h.grid.snapshotSetup().page());
                    h.grid.close();
                });
    }

    /**
     * Checks that saving leaves draft open and restore cancels it only after guard allows.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Test
    void savingLeavesDraftOpenAndRestoreCancelsItOnlyAfterGuardAllows() throws Exception {
        var h = create();
        loaded(h);
        var stage = new AtomicReference<Stage>();
        var guard = new CompletableFuture<Boolean>();
        var ownerPresented = new CompletableFuture<Void>();
        var popup = new AtomicReference<Window>();
        try {
            DataGridTest.fx(
                    () -> {
                        h.grid.configureFilter("a", FilterColumn.text());
                        var window = new Stage();
                        window.setScene(new Scene(h.grid, 600, 400));
                        stage.set(window);
                        window.show();
                        new AnimationTimer() {
                            /** Counts presentation pulses before the filter is opened. */
                            private int frames;

                            /** {@inheritDoc} */
                            @Override public void handle(long now) {
                                if (++frames < 2) return;
                                stop();
                                ownerPresented.complete(null);
                            }
                        }.start();
                    });
            // Present the owner before opening its auto-hiding popup on a later pulse.
            ownerPresented.get(10, TimeUnit.SECONDS);
            DataGridTest.fx(
                    () -> {
                        var window = stage.get();
                        ((Button) h.grid.lookup(".filter-button")).fire();
                        popup.set(
                                Window.getWindows().stream()
                                        .filter(
                                                w ->
                                                        w != window
                                                                && w.getScene()
                                                                                .getRoot()
                                                                                .lookup("#filter-ok")
                                                                        != null)
                                        .findFirst()
                                        .orElseThrow());
                        h.grid.snapshotSetup();
                        assertTrue(popup.get().isShowing());
                        h.grid.setEditGuard(q -> guard);
                        h.grid.restoreSetup(h.candidate(new PageRequest.Paged(0, 25)));
                    });
            DataGridTest.drain();
            DataGridTest.fx(
                    () -> {
                        assertTrue(popup.get().isShowing());
                        guard.complete(false);
                    });
            DataGridTest.drain();
            DataGridTest.fx(
                    () -> {
                        assertTrue(popup.get().isShowing());
                        h.grid.setEditGuard(q -> CompletableFuture.completedFuture(true));
                        h.grid.restoreSetup(h.candidate(new PageRequest.Paged(0, 25)));
                    });
            DataGridTest.drain();
            DataGridTest.fx(
                    () -> {
                        assertFalse(popup.get().isShowing());
                        assertEquals(2, h.source.queries.size());
                    });
        } finally {
            DataGridTest.fx(() -> {
                try {
                    h.grid.close();
                } finally {
                    if (stage.get() != null) stage.get().close();
                }
            });
        }
    }
}
