package de.neitzel.fx.example.grid;

import de.neitzel.grid.GridQuery;
import de.neitzel.grid.GridRow;
import de.neitzel.grid.GridSource;
import de.neitzel.grid.PageRequest;
import de.neitzel.grid.PageResult;
import de.neitzel.grid.QueryOptions;
import de.neitzel.grid.SortKey;
import de.neitzel.grid.TextFilter;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Checks the example catalog through its ordinary connection pool in a packaged process. */
public final class CatalogContract {
    /** Prevents construction of the command-line entry point. */
    private CatalogContract() {}

    /**
     * Compares a page from the database with the in-memory product catalog.
     *
     * @param args unused command-line arguments
     * @throws Exception if the catalog or either query fails
     */
    public static void main(String[] args) throws Exception {
        try (var catalog = new ProductCatalog(10000)) {
            var query = new GridQuery(
                    List.of(new TextFilter("name", TextFilter.Operator.CONTAINS, "%", true)),
                    List.of(new SortKey("name", SortKey.Direction.ASCENDING)), new PageRequest.Paged(0, 3));
            var jdbc = page(catalog.jdbc, query);
            if (!jdbc.equals(page(catalog.memory, query))
                    || !jdbc.rows().stream().map(GridRow::key).toList().equals(List.of(9L))) {
                throw new AssertionError("Unexpected product page for literal percent: " + jdbc);
            }
        }
        System.out.println("H2 catalog contract passed");
    }

    /**
     * Waits for the application’s normal asynchronous query boundary.
     *
     * @param source product source to query
     * @param query requested page and filters
     * @return the resulting page
     * @throws Exception if the query fails or cannot finish within the deadline
     */
    private static PageResult<Long, Product> page(GridSource<Long, Product> source, GridQuery query)
            throws Exception {
        return source.query(query, new QueryOptions(1000, true)).result()
                .toCompletableFuture().get(20, TimeUnit.SECONDS);
    }
}
