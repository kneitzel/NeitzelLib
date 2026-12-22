package de.neitzel.grid;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;

/** Exercises memory grid source through its observable behavior and failure cases. */
class MemoryGridSourceTest {

    /** Creates the MemoryGridSourceTest fixture. */
    MemoryGridSourceTest() {}

    /**
     * Test data carrying id, name, quantity, price for {@code MemoryGridSourceTest}.
     *
     * @param id identifier used to look up this entry
     * @param name product or item label used in the grid row
     * @param quantity number of product units represented by the row
     * @param price exact decimal unit price of the product
     */
    record Product(long id, String name, Long quantity, BigDecimal price) {}

    /**
     * Provides the source step used by {@code MemoryGridSourceTest}.
     *
     * @param rows rows participating in this result
     * @param executor executor on which work is scheduled
     * @return the source step used by {@code MemoryGridSourceTest}
     */
    static MemoryGridSource<Long, Product> source(List<Product> rows, Executor executor) {
        return new MemoryGridSource<>(
                () -> rows,
                Product::id,
                Long::compare,
                List.of(
                        new MemoryColumn<>(
                                "name",
                                MemoryColumn.Kind.TEXT,
                                p -> p.name() == null ? null : new FilterValue.Text(p.name())),
                        new MemoryColumn<>(
                                "quantity",
                                MemoryColumn.Kind.INTEGER,
                                p ->
                                        p.quantity() == null
                                                ? null
                                                : new FilterValue.IntegerValue(p.quantity())),
                        new MemoryColumn<>(
                                "price",
                                MemoryColumn.Kind.DECIMAL,
                                p ->
                                        p.price() == null
                                                ? null
                                                : new FilterValue.Decimal(p.price()))),
                executor,
                250);
    }

    /**
     * Provides the query step used by {@code MemoryGridSourceTest}.
     *
     * @param f ordered values supplied to the operation
     * @param p requested page window
     * @return the query step used by {@code MemoryGridSourceTest}
     */
    static GridQuery query(List<FilterCondition> f, PageRequest p) {
        return new GridQuery(f, List.of(new SortKey("name", SortKey.Direction.DESCENDING)), p);
    }

    /** Checks that filtering sorting and paging use whole snapshot and stable keys. */
    @Test
    void filteringSortingAndPagingUseWholeSnapshotAndStableKeys() {
        var rows =
                new ArrayList<>(
                        List.of(
                                new Product(3, "alpha", 3L, new BigDecimal("1.00")),
                                new Product(1, "Alpha", 1L, new BigDecimal("1.0")),
                                new Product(2, null, 2L, null),
                                new Product(4, "Zulu", 4L, new BigDecimal("2"))));
        var source = source(rows, Runnable::run);
        var page =
                source.query(query(List.of(), new PageRequest.Paged(1, 2)))
                        .result()
                        .toCompletableFuture()
                        .join();
        assertEquals(List.of(3L, 2L), page.rows().stream().map(GridRow::key).toList());
        assertEquals(4, page.total().orElseThrow());
        assertFalse(page.hasNext());
        var filtered =
                source.query(
                                query(
                                        List.of(
                                                new NumericFilter(
                                                        "price",
                                                        NumericFilter.Operator.EQUALS,
                                                        new BigDecimal("1"),
                                                        null)),
                                        new PageRequest.Paged(0, 1)))
                        .result()
                        .toCompletableFuture()
                        .join();
        assertEquals(1L, filtered.rows().getFirst().key());
        assertEquals(2, filtered.total().orElseThrow());
        assertTrue(filtered.hasNext());
        assertEquals(List.of(3L, 1L, 2L, 4L), rows.stream().map(Product::id).toList());
    }

    /** Checks that snapshot is captured before executor and cancellation does not interrupt. */
    @Test
    void snapshotIsCapturedBeforeExecutorAndCancellationDoesNotInterrupt() {
        var jobs = new ArrayDeque<Runnable>();
        var rows = new ArrayList<>(List.of(new Product(1, "original", 1L, null)));
        var source = source(rows, jobs::add);
        var request = source.query(query(List.of(), new PageRequest.Paged(0, 25)));
        rows.clear();
        jobs.remove().run();
        assertEquals(1, request.result().toCompletableFuture().join().rows().size());
        var cancelled = source.query(query(List.of(), new PageRequest.Paged(0, 25)));
        cancelled.cancel();
        jobs.remove().run();
        assertThrows(
                CancellationException.class, () -> cancelled.result().toCompletableFuture().join());
    }

    /** Checks that all checks filtered count before returning rows and rechecks on approval. */
    @Tag("GRID-02")
    @Test
    void allChecksFilteredCountBeforeReturningRowsAndRechecksOnApproval() {
        var rows =
                new ArrayList<>(
                        List.of(new Product(1, "a", 1L, null), new Product(2, "b", 2L, null)));
        var source = source(rows, Runnable::run);
        var q = query(List.of(), new PageRequest.All());
        var error =
                assertThrows(
                        CompletionException.class,
                        () ->
                                source.query(q, new QueryOptions(1, false))
                                        .result()
                                        .toCompletableFuture()
                                        .join());
        assertInstanceOf(AllRowsConfirmationRequired.class, error.getCause());
        rows.add(new Product(3, "c", 3L, null));
        assertEquals(
                3,
                source.query(q, new QueryOptions(1, true))
                        .result()
                        .toCompletableFuture()
                        .join()
                        .rows()
                        .size());
        assertEquals(
                3,
                source.query(q, new QueryOptions(3, false))
                        .result()
                        .toCompletableFuture()
                        .join()
                        .rows()
                        .size());
    }

    /** Verifies that the implementation types unsupported conditions and duplicate keys fail visibly. */
    @Test
    void typesUnsupportedConditionsAndDuplicateKeysFailVisibly() {
        var source = source(List.of(new Product(1, "a", 1L, null)), Runnable::run);
        assertThrows(
                CompletionException.class,
                () ->
                        source.query(
                                        query(
                                                List.of(
                                                        new NumericFilter(
                                                                "quantity",
                                                                NumericFilter.Operator.EQUALS,
                                                                new BigDecimal("1.5"),
                                                                null)),
                                                new PageRequest.Paged(0, 25)))
                                .result()
                                .toCompletableFuture()
                                .join());
        FilterCondition custom =
                new FilterCondition() {
                    /** {@inheritDoc} */
                    public String columnId() {
                        return "name";
                    }

                    /** {@inheritDoc} */
                    public String typeId() {
                        return "unsupported";
                    }
                };
        assertInstanceOf(
                UnsupportedOperationException.class,
                assertThrows(
                                CompletionException.class,
                                () ->
                                        source.query(
                                                        query(
                                                                List.of(custom),
                                                                new PageRequest.Paged(0, 25)))
                                                .result()
                                                .toCompletableFuture()
                                                .join())
                        .getCause());
        var dup =
                source(
                        List.of(new Product(1, "a", 1L, null), new Product(1, "b", 2L, null)),
                        Runnable::run);
        assertThrows(
                CompletionException.class,
                () ->
                        dup.query(query(List.of(), new PageRequest.Paged(0, 25)))
                                .result()
                                .toCompletableFuture()
                                .join());
    }

    /**
     * Test data carrying column id for {@code MemoryGridSourceTest}.
     *
     * @param columnId identifier of the column in the query schema
     */
    private record LongName(String columnId) implements FilterCondition {
        /**
         * Supplies the stable identifier used to match this condition to its evaluator or codec.
         *
         * @return the stable identifier used to match this condition to its evaluator or codec
         */
        public String typeId() {
            return "demo.long-name";
        }
    }

    /**
     * Checks that registered custom evaluation runs on application executor.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Test
    void registeredCustomEvaluationRunsOnApplicationExecutor() throws Exception {
        Thread caller = Thread.currentThread();
        var evaluatedOn = new java.util.concurrent.atomic.AtomicReference<Thread>();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            MemoryColumn<Product> name =
                    new MemoryColumn<>(
                            "name",
                            MemoryColumn.Kind.TEXT,
                            p -> {
                                assertSame(caller, Thread.currentThread());
                                return new FilterValue.Text(p.name());
                            },
                            Map.of(
                                    "demo.long-name",
                                    condition -> {
                                        if (!(condition instanceof LongName))
                                            throw new IllegalArgumentException(
                                                    "Unsupported custom condition");
                                        return value -> {
                                            evaluatedOn.set(Thread.currentThread());
                                            return value instanceof FilterValue.Text text
                                                    && text.value().length() > 3;
                                        };
                                    }));
            var source =
                    new MemoryGridSource<Long, Product>(
                            () ->
                                    List.of(
                                            new Product(1, "Alpha", 1L, null),
                                            new Product(2, "Bee", 2L, null)),
                            Product::id,
                            Long::compare,
                            List.of(name),
                            executor,
                            100);
            var result =
                    source.query(
                                    new GridQuery(
                                            List.of(new LongName("name")),
                                            List.of(),
                                            new PageRequest.Paged(0, 25)))
                            .result()
                            .toCompletableFuture()
                            .get(5, TimeUnit.SECONDS);
            assertEquals(List.of(1L), result.rows().stream().map(GridRow::key).toList());
            assertNotSame(caller, evaluatedOn.get());
            assertFalse(executor.isShutdown());
        } finally {
            executor.shutdownNow();
        }
    }
    /** An application predicate failing on the worker completes the query with its original error.
     * @throws Exception if the worker does not report the fatal error
     */
    @Test
    void completesAfterPredicateError() throws Exception {
        var failure = new AssertionError("predicate");
        var uncaught = new CompletableFuture<Throwable>();
        var worker = Thread.ofPlatform().uncaughtExceptionHandler((thread, error) -> uncaught.complete(error));
        var column = new MemoryColumn<String>("name", MemoryColumn.Kind.TEXT, FilterValue.Text::new,
                Map.of("broken", condition -> value -> { throw failure; }));
        var source = new MemoryGridSource<String, String>(() -> List.of("one"), value -> value,
                String::compareTo, List.of(column), worker::start, 10);
        var condition = new FilterCondition() {
            /** {@inheritDoc} */
            public String columnId() { return "name"; }
            /** {@inheritDoc} */
            public String typeId() { return "broken"; }
        };
        var result = source.query(query(List.of(condition), new PageRequest.Paged(0, 1))).result();
        assertSame(failure, assertThrows(ExecutionException.class,
                () -> result.toCompletableFuture().get(5, TimeUnit.SECONDS)).getCause());
        assertSame(failure, uncaught.get(5, TimeUnit.SECONDS));
    }

}
