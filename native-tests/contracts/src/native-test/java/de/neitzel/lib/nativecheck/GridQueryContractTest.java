package de.neitzel.lib.nativecheck;

import de.neitzel.grid.FilterCondition;
import de.neitzel.grid.FilterValue;
import de.neitzel.grid.GridCoordinator;
import de.neitzel.grid.GridQuery;
import de.neitzel.grid.GridRow;
import de.neitzel.grid.MemoryColumn;
import de.neitzel.grid.MemoryGridSource;
import de.neitzel.grid.NumericFilter;
import de.neitzel.grid.PageRequest;
import de.neitzel.grid.PageResult;
import de.neitzel.grid.SortKey;
import de.neitzel.grid.TextFilter;
import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Qualifies local DataGrid query behavior with the same assertions on the JVM and in Native Image. */
class GridQueryContractTest {

    /** Creates the fixture used by Jupiter. */
    GridQueryContractTest() {}

    /** Publishes successive sorted pages filtered by both text and quantity. */
    @Test
    void publishesFilteredPagesWithStableKeys() {
        var callbacks = new ArrayDeque<Runnable>();
        var published = new ArrayList<PageResult<Integer, Item>>();
        try (var coordinator = new GridCoordinator<>(source(Runnable::run), callbacks::add, state -> {}, published::add)) {
            coordinator.request(query(0, "book-"));
            drain(callbacks);
            coordinator.request(query(1, "book-"));
            drain(callbacks);

            assertEquals(2, published.size());
            assertPage(published.getFirst(), 0, List.of(7, 5), 4, true);
            assertPage(published.getLast(), 1, List.of(2, 4), 4, false);
            assertEquals(GridCoordinator.Phase.READY, coordinator.state().phase());
        }
    }

    /** Publishes an empty ready page with a known zero total when no row matches both filters. */
    @Test
    void publishesAnEmptyFilteredPage() {
        var callbacks = new ArrayDeque<Runnable>();
        var published = new ArrayList<PageResult<Integer, Item>>();
        try (var coordinator = new GridCoordinator<>(source(Runnable::run), callbacks::add, state -> {}, published::add)) {
            coordinator.request(query(0, "book-rare"));
            drain(callbacks);

            assertEquals(1, published.size());
            assertPage(published.getFirst(), 0, List.of(), 0, false);
            assertEquals(GridCoordinator.Phase.READY, coordinator.state().phase());
        }
    }

    /** Suppresses a real memory-source success delivered after the next page was published. */
    @Test
    void suppressesLatePagesAfterANewerRequest() {
        var callbacks = new ArrayDeque<Runnable>();
        var workers = new ArrayDeque<Runnable>();
        var published = new ArrayList<PageResult<Integer, Item>>();
        try (var coordinator = new GridCoordinator<>(source(workers::add), callbacks::add, state -> {}, published::add)) {
            coordinator.request(query(0, "book-"));
            drain(callbacks);
            workers.removeFirst().run();
            // Hold the first successful result while processing the second request and its result.
            var lateResult = callbacks.removeFirst();
            coordinator.request(query(1, "book-"));
            drain(callbacks);
            workers.removeFirst().run();
            drain(callbacks);
            lateResult.run();

            assertEquals(1, published.size());
            assertPage(published.getFirst(), 1, List.of(2, 4), 4, false);
            assertEquals(query(1, "book-"), coordinator.state().displayed());
        }
    }

    /** Creates the real local source with deliberately unsorted rows and case-insensitive sort ties.
     * @param worker executor used for query execution
     * @return the local source for this test
     */
    private static MemoryGridSource<Integer, Item> source(Executor worker) {
        var items = List.of(new Item(4, "Book-alpha", 5), new Item(9, "book-rare", 1),
                new Item(7, "book-zulu", 8), new Item(10, "garden", 12),
                new Item(2, "BOOK-alpha", 5), new Item(5, "book-beta", 4));
        return new MemoryGridSource<>(() -> items, Item::key, Integer::compare,
                List.of(new MemoryColumn<>("name", MemoryColumn.Kind.TEXT,
                                item -> new FilterValue.Text(item.name())),
                        new MemoryColumn<>("quantity", MemoryColumn.Kind.INTEGER,
                                item -> new FilterValue.IntegerValue(item.quantity()))), worker, 10);
    }

    /** Builds a two-condition query with two rows per page.
     * @param page zero-based page index
     * @param prefix case-insensitive name prefix to match
     * @return the request for names with sufficient stock
     */
    private static GridQuery query(long page, String prefix) {
        List<FilterCondition> filters = List.of(new TextFilter("name", TextFilter.Operator.STARTS_WITH, prefix, false),
                new NumericFilter("quantity", NumericFilter.Operator.GREATER_OR_EQUAL, BigDecimal.valueOf(4), null));
        return new GridQuery(filters, List.of(new SortKey("name", SortKey.Direction.DESCENDING)),
                new PageRequest.Paged(page, 2));
    }

    /** Runs pending coordinator callbacks on the owner thread.
     * @param callbacks work submitted to the coordinator dispatcher
     */
    private static void drain(ArrayDeque<Runnable> callbacks) {
        while (!callbacks.isEmpty()) callbacks.removeFirst().run();
    }

    /** Verifies the complete observable page against literal expected keys and totals.
     * @param actual page published by the coordinator
     * @param page expected page index
     * @param keys expected keys in display order
     * @param total expected matching rows across all pages
     * @param next whether another page should be available
     */
    private static void assertPage(PageResult<Integer, Item> actual, long page, List<Integer> keys, long total,
                                   boolean next) {
        assertEquals(new PageRequest.Paged(page, 2), actual.request());
        assertEquals(keys, actual.rows().stream().map(GridRow::key).toList());
        assertEquals(OptionalLong.of(total), actual.total());
        assertEquals(next, actual.hasNext());
    }

    /** A local query row.
     * @param key stable row identifier
     * @param name displayed and sortable item name
     * @param quantity available stock
     */
    private record Item(int key, String name, long quantity) {}
}
