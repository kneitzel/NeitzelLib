package de.neitzel.grid.jdbc;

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
import javax.sql.DataSource;
import org.h2.jdbcx.JdbcDataSource;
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
        }
    }

    /**
     * A SQL failure completes exceptionally and returns the borrowed connection.
     *
     * @throws SQLException if H2 cannot supply the fixture
     */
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
}
