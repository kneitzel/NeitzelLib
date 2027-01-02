package de.neitzel.grid.jdbc;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import de.neitzel.grid.GridQuery;
import de.neitzel.grid.GridRow;
import de.neitzel.grid.PageRequest;
import de.neitzel.grid.QueryOptions;
import de.neitzel.grid.SortKey;
import de.neitzel.grid.TextFilter;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Tests the JDBC adapter directly against H2 without a JavaFX consumer. */
final class JdbcGridSourceTest {

    /** Creates the test suite. */
    JdbcGridSourceTest() {
    }

    /**
     * Counts literal percent matches, sorts matching rows and returns the second page.
     *
     * @throws SQLException if H2 cannot create the fixture
     */
    @Tag("JDBC-01")
    @Tag("JDBC-03")
    @Test
    void filtersLiteralTextAndPagesTheSortedResult() throws SQLException {
        var h2 = new JdbcDataSource();
        h2.setURL("jdbc:h2:mem:" + UUID.randomUUID());
        try (var keepOpen = h2.getConnection(); var statement = keepOpen.createStatement()) {
            statement.execute("create table products(id bigint primary key, name varchar, name_key varchar)");
            statement.execute("insert into products values (1, 'Z%ed', 'z%ed'), (2, 'A%da', 'a%da'), (3, 'Other', 'other')");
            var source = source(h2);
            var query = new GridQuery(List.of(new TextFilter("name", TextFilter.Operator.CONTAINS, "%", false)),
                    List.of(new SortKey("name", SortKey.Direction.ASCENDING)), new PageRequest.Paged(1, 1));
            var result = source.query(query, new QueryOptions(10, true)).result().toCompletableFuture().join();
            assertEquals(List.of(new GridRow<>(1L, "Z%ed")), result.rows());
            assertEquals(2L, result.total().orElseThrow());
            assertFalse(result.hasNext());

            var firstPage = new GridQuery(query.filters(), query.sort(), new PageRequest.Paged(0, 1));
            var firstResult = source.query(firstPage, new QueryOptions(10, true))
                    .result().toCompletableFuture().join();
            assertTrue(firstResult.hasNext());
        }
    }

    /**
     * A SQL failure completes exceptionally and returns the borrowed connection.
     *
     * @throws SQLException if H2 cannot supply the fixture
     */
    @Tag("JDBC-02")
    @Test
    void releasesConnectionAfterAFailedQuery() throws SQLException {
        var h2 = new JdbcDataSource();
        h2.setURL("jdbc:h2:mem:" + UUID.randomUUID());
        try (Connection connection = h2.getConnection()) {
            var dataSource = mock(DataSource.class);
            when(dataSource.getConnection()).thenReturn(connection);
            var query = new GridQuery(List.of(), List.of(), new PageRequest.Paged(0, 1));
            var failure = assertThrows(CompletionException.class,
                    () -> source(dataSource).query(query, new QueryOptions(10, true)).result().toCompletableFuture().join());
            assertInstanceOf(SQLException.class, failure.getCause());
            assertTrue(connection.isClosed());
        }
    }

    /**
     * Creates an adapter that maps the single text column.
     *
     * @param dataSource application-supplied JDBC source
     * @return adapter under test
     */
    private static JdbcGridSource<Long, String> source(DataSource dataSource) {
        return new JdbcGridSource<>(dataSource, Runnable::run, JdbcDialect.h2(), "products", "id",
                List.of(JdbcColumn.text("name", "name", "name_key")),
                row -> new GridRow<>(row.getLong("id"), row.getString("name")), 5, 5);
    }
    /** A mapper error on a worker reaches both the query's future and the worker's error handler.
     * @throws Exception if the database fixture or worker cannot be started
     */
    @Test
    void completesAfterMapperError() throws Exception {
        var failure = new AssertionError("mapper");
        var uncaught = new CompletableFuture<Throwable>();
        var worker = Thread.ofPlatform().uncaughtExceptionHandler((thread, error) -> uncaught.complete(error));
        var h2 = new JdbcDataSource();
        h2.setURL("jdbc:h2:mem:" + UUID.randomUUID());
        try (var connection = h2.getConnection(); var schema = connection.createStatement()) {
            schema.execute("create table products(id bigint primary key, name varchar, name_key varchar)");
            schema.execute("insert into products values (1,'one','one')");
            var source = new JdbcGridSource<Long, String>(h2, worker::start, JdbcDialect.h2(), "products", "id",
                    List.of(JdbcColumn.text("name", "name", "name_key")), row -> { throw failure; }, 5, 5);
            var result = source.query(new GridQuery(List.of(), List.of(), new PageRequest.Paged(0, 1))).result();
            assertSame(failure, assertThrows(ExecutionException.class,
                    () -> result.toCompletableFuture().get(5, TimeUnit.SECONDS)).getCause());
            assertSame(failure, uncaught.get(5, TimeUnit.SECONDS));
        }
    }

    /** Checks the whole long range without constructing a large database. */
    @Tag("JDBC-03")
    @Test
    void comparesPageBoundsWithoutOverflow() {
        assertFalse(JdbcPaging.hasMore(0, Long.MAX_VALUE, Integer.MAX_VALUE));
        assertFalse(JdbcPaging.hasMore(Long.MAX_VALUE, Long.MAX_VALUE, Integer.MAX_VALUE));
        assertFalse(JdbcPaging.hasMore(Long.MAX_VALUE, Long.MAX_VALUE - 1, 1));
        assertTrue(JdbcPaging.hasMore(Long.MAX_VALUE, Long.MAX_VALUE - 2, 1));
    }

}
