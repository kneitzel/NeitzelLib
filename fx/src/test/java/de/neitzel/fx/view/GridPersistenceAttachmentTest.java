package de.neitzel.fx.view;

import static org.junit.jupiter.api.Assertions.*;

import de.neitzel.grid.*;

import javafx.application.Platform;

import org.junit.jupiter.api.*;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Exercises grid persistence attachment through its observable behavior and failure cases. */
class GridPersistenceAttachmentTest {

    /** Creates the GridPersistenceAttachmentTest fixture. */
    GridPersistenceAttachmentTest() {}

    /** Supplies the store fixture for {@code GridPersistenceAttachmentTest}. */
    static class Store implements GridSetupStore {

        /** Creates the Store fixture. */
        Store() {}

        /** Value to read or apply. */
        GridSetup value;
        /** Token compared with the store on the next write. */
        int revision;
        /** Number of writes observed by the in-memory setup store. */
        int writes;
        /** Makes the test store reject reads for the failure-recovery scenario. */
        boolean unreadable;

        /**
         * Provides the load step used by {@code GridPersistenceAttachmentTest}.
         *
         * @param key grid identifier and optional context selecting the stored setup
         * @return the load step used by {@code GridPersistenceAttachmentTest}
         */
        public synchronized Stored load(Key key) {
            if (unreadable) throw new IllegalArgumentException("Malformed document");
            return new Stored(value, "" + revision);
        }

        /**
         * Reads the revision token assigned by the test store.
         *
         * @param key grid identifier and optional context selecting the stored setup
         * @return the revision token assigned by the test store
         */
        public synchronized String revision(Key key) {
            return "" + revision;
        }

        /**
         * Stores the fixture setup and records its revision for conflict checks.
         *
         * @param key grid identifier and optional context selecting the stored setup
         * @param expected outcome expected from the exercised behavior
         * @param setup grid configuration to apply or persist
         * @return revision identifying the newly stored setup
         * @throws java.io.IOException if the input or output operation cannot be completed
         */
        public synchronized String save(Key key, String expected, GridSetup setup)
                throws java.io.IOException {
            if (!expected.equals("" + revision)) throw new Conflict();
            value = setup;
            unreadable = false;
            writes++;
            return "" + (++revision);
        }
    }

    /**
     * Starts the JavaFX toolkit before exercising the fixture.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @BeforeAll
    static void toolkit() throws Exception {
        DataGridTest.start();
        Platform.setImplicitExit(false);
    }

    /**
     * Test data carrying grid, attachment, queries for {@code GridPersistenceAttachmentTest}.
     *
     * @param grid grid whose query or presentation is being exercised
     * @param attachment persistence attachment exercised by this fixture
     * @param queries counter recording submitted queries
     */
    record View(
            DataGrid<Long, DataGridGroupingTest.Item> grid,
            GridPersistenceAttachment<Long, DataGridGroupingTest.Item> attachment,
            AtomicInteger queries) {}

    /**
     * Provides the view step used by {@code GridPersistenceAttachmentTest}.
     *
     * @param config settings applied to the target operation
     * @return the view step used by {@code GridPersistenceAttachmentTest}
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    static View view(GridApplicationConfiguration config) throws Exception {
        return DataGridGroupingTest.fx(() -> {
            AtomicInteger queries = new AtomicInteger();
            var grid = DataGridGroupingTest.grid(queries, new AtomicInteger(), new HashMap<>());
            var attachment = grid.attachPersistence(config, "records");
            return new View(grid, attachment, queries);
        });
    }

    /**
     * Checks that load precedes query and detached view leaves its accepted save with the service.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Test
    void loadPrecedesQueryAndDetachedViewLeavesItsAcceptedSaveWithTheService() throws Exception {
        var store = new Store();
        var config =
                new GridApplicationConfiguration(
                        "Example",
                        store,
                        Duration.ofHours(1),
                        Executors.newSingleThreadScheduledExecutor(),
                        true);
        var first = view(config);
        assertEquals(0, first.queries().get());
        DataGridGroupingTest.fx(first.attachment()::loadAsync)
                .toCompletableFuture()
                .get(5, TimeUnit.SECONDS);
        DataGridGroupingTest.fx(() -> {
            first.grid().setColumnWidth("type", new ColumnWidth.Explicit(270));
            first.grid().setExpanded(DataGridGroupingTest.path("A"), true);
            first.grid().close();
            return null;
        });
        config.flushAsync().toCompletableFuture().get(5, TimeUnit.SECONDS);
        assertEquals(1, store.writes);
        var second = view(config);
        DataGridGroupingTest.fx(second.attachment()::loadAsync)
                .toCompletableFuture()
                .get(5, TimeUnit.SECONDS);
        DataGridGroupingTest.fx(() -> {
            assertEquals(
                    new ColumnWidth.Explicit(270),
                    second.grid().snapshotSetup().columns().getFirst().width());
            assertTrue(
                    second.grid().snapshotSetup().grouping().choices().stream()
                            .anyMatch(c ->
                                    c.path().equals(DataGridGroupingTest.path("A"))
                                            && c.expanded()));
            assertEquals(1, second.queries().get());
            second.grid().close();
            return null;
        });
        config.closeAsync().toCompletableFuture().get(5, TimeUnit.SECONDS);
        assertEquals(1, store.writes);
    }

    /**
     * Checks that unreadable startup does not query or overwrite until explicit reset succeeds.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Tag("FX-05")
    @Test
    void unreadableStartupDoesNotQueryOrOverwriteUntilExplicitResetSucceeds() throws Exception {
        var store = new Store();
        store.unreadable = true;
        var config =
                new GridApplicationConfiguration(
                        "Example",
                        store,
                        Duration.ofHours(1),
                        Executors.newSingleThreadScheduledExecutor(),
                        true);
        var view = view(config);
        assertThrows(
                ExecutionException.class,
                () ->
                        DataGridGroupingTest.fx(view.attachment()::loadAsync)
                                .toCompletableFuture()
                                .get(5, TimeUnit.SECONDS));
        assertEquals(0, view.queries().get());
        assertEquals(0, store.writes);
        DataGridGroupingTest.fx(view.attachment()::resetAsync)
                .toCompletableFuture()
                .get(5, TimeUnit.SECONDS);
        config.flushAsync().toCompletableFuture().get(5, TimeUnit.SECONDS);
        assertEquals(1, view.queries().get());
        assertEquals(1, store.writes);
        DataGridGroupingTest.fx(() -> {
            view.grid().close();
            return null;
        });
        config.closeAsync().toCompletableFuture().get(5, TimeUnit.SECONDS);
    }

    /**
     * Checks that application close during restore completes the operation with a visible failure.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Test
    void applicationCloseDuringRestoreCompletesTheOperationWithAVisibleFailure() throws Exception {
        var config = new GridApplicationConfiguration("Example", new Store());
        var view = view(config);
        var guard = new CompletableFuture<Boolean>();
        var entered = new CountDownLatch(1);
        DataGridGroupingTest.fx(() -> {
            view.grid()
                    .setEditGuard(query -> {
                        entered.countDown();
                        return guard;
                    });
            return null;
        });
        var loading = DataGridGroupingTest.fx(view.attachment()::loadAsync);
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            config.closeAsync().toCompletableFuture().get(5, TimeUnit.SECONDS);
            guard.complete(true);
            assertThrows(
                    ExecutionException.class,
                    () -> loading.toCompletableFuture().get(5, TimeUnit.SECONDS));
            DataGridGroupingTest.fx(() -> {
                assertTrue(
                        view.grid().lookupAll(".grid-persistence-status").stream()
                                .map(javafx.scene.control.Label.class::cast)
                                .anyMatch(label -> label.getText().contains("unavailable")));
                return null;
            });
        } finally {
            guard.complete(false);
            DataGridGroupingTest.fx(() -> {
                view.grid().close();
                return null;
            });
            config.discardAndCloseAsync().toCompletableFuture().get(5, TimeUnit.SECONDS);
        }
    }
}
