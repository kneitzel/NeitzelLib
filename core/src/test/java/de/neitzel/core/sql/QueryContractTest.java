package de.neitzel.core.sql;

import java.io.ByteArrayInputStream;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLWarning;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Checks the Query and trimming contracts at the JDBC boundary. */
final class QueryContractTest {
    /**
     * A SQL NULL can flow through the row factory and the stream handler.
     * @throws SQLException if the mock setup or query fails
     */
    @Test
    void preservesNullableRowsAndHandlerResults() throws SQLException {
        var connection = mock(Connection.class);
        var statement = mock(PreparedStatement.class);
        var rows = mock(ResultSet.class);
        when(connection.prepareStatement("select value")).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(rows);
        when(rows.next()).thenReturn(true, false);
        var query = new Query<@org.jspecify.annotations.Nullable String>(connection)
                .setQueryText("select value").factory(row -> {
                    try {
                        return row.getString(1);
                    } catch (SQLException failure) {
                        throw new AssertionError(failure);
                    }
                });
        String result = query.withStream(stream -> stream.toList().getFirst());
        assertNull(result);
        verify(rows).getString(1);
    }


    /** Creates the test suite. */
    QueryContractTest() {
    }

    /**
     * Binds a typed parameter and maps both populated and empty results.
     *
     * @throws SQLException if the query cannot run
     */
    @Test
    void bindsParametersAndMapsRows() throws SQLException {
        var connection = mock(Connection.class);
        var statement = mock(PreparedStatement.class);
        var rows = mock(ResultSet.class);
        when(connection.prepareStatement("select score where category = ?")).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(rows);
        when(rows.next()).thenReturn(true, true, false);
        when(rows.getInt(1)).thenReturn(7, 11);
        var query = new Query<Integer>(connection).setQueryText("select score where category = ?")
                .addParameter(1, "sample", PreparedStatement::setString).factory(Query.INTEGER_FACTORY);
        assertEquals(List.of(7, 11), query.withStream(Stream::toList));
        verify(statement).setString(1, "sample");
        assertEquals(List.of(), query.withStream(Stream::toList));
    }

    /**
     * Releases JDBC resources when a client stops early or throws.
     *
     * @throws SQLException if a fixture cannot be prepared
     */
    @Tag("CORE-03")
    @Test
    void closesResourcesEvenWhenTheHandlerStopsEarly() throws SQLException {
        var connection = mock(Connection.class);
        var statement = mock(PreparedStatement.class);
        var rows = mock(ResultSet.class);
        when(connection.prepareStatement("select score")).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(rows);
        when(rows.next()).thenReturn(true);
        var query = new Query<Integer>(connection).setQueryText("select score").factory(Query.INTEGER_FACTORY);
        assertTrue(query.withStream(Stream::findFirst).isPresent());
        var failure = new IllegalStateException("handler failed");
        assertSame(failure, assertThrows(IllegalStateException.class, () -> query.withStream(stream -> {
            throw failure;
        })));
        verify(rows).next();
        verify(statement, times(2)).close();
        verify(rows, times(2)).close();
    }

    /**
     * Checks trimming by label and index, SQL NULL and representative non-string delegation.
     *
     * @throws SQLException if the result cannot be read
     */
    @Test
    void trimsOnlyStringValues() throws SQLException {
        var delegate = mock(ResultSet.class);
        when(delegate.getString(1)).thenReturn("  alpha  ");
        when(delegate.getString("label")).thenReturn("  beta  ");
        when(delegate.getInt(2)).thenReturn(17);
        when(delegate.getBoolean("active")).thenReturn(true);
        try (var rows = new TrimmingResultSet(delegate)) {
            assertEquals("alpha", rows.getString(1));
            assertEquals("beta", rows.getString("label"));
            assertNull(rows.getString(3));
            assertNull(rows.getString("missing"));
            assertNull(rows.getNString(3));
            assertNull(rows.getNString("missing"));
            assertNull(rows.getBytes(3));
            assertNull(rows.getObject("missing", String.class));
            assertEquals(17, rows.getInt(2));
            assertTrue(rows.getBoolean("active"));
        }
    }
    /**
     * Binding and execution failures retain the original cause and close only the owned statement.
     * @throws SQLException if the mock setup fails
     */
    @Test
    void closesStatementsBeforeTheHandlerStarts() throws SQLException {
        for (boolean failOnBind : List.of(true, false)) {
            var connection = mock(Connection.class);
            var statement = mock(PreparedStatement.class);
            var failure = new SQLException("query");
            var cleanup = new SQLException("close");
            when(connection.prepareStatement("sql")).thenReturn(statement);
            var query = new Query<Integer>(connection).setQueryText("sql").factory(Query.INTEGER_FACTORY);
            if (failOnBind) query.addParameter(ps -> { throw failure; });
            else when(statement.executeQuery()).thenThrow(failure);
            doThrow(cleanup).when(statement).close();
            assertSame(failure, assertThrows(SQLException.class, () -> query.withStream(Stream::count)));
            assertArrayEquals(new Throwable[]{cleanup}, failure.getSuppressed());
            verify(statement).close();
            verify(connection, never()).close();
        }
    }

    /**
     * Both Unicode accessors and the warning chain expose the driver's objects and failures.
     * @throws SQLException if mock setup fails
     */
    @Test
    @SuppressWarnings("deprecation")
    void delegatesStreamsAndWarnings() throws SQLException {
        var delegate = mock(ResultSet.class);
        var stream = new ByteArrayInputStream(new byte[]{1, 2});
        var warning = new SQLWarning("first");
        warning.setNextWarning(new SQLWarning("second"));
        var failure = new SQLException("closed");
        when(delegate.getUnicodeStream(1)).thenReturn(stream).thenThrow(failure);
        when(delegate.getUnicodeStream("text")).thenReturn(stream).thenThrow(failure);
        when(delegate.getWarnings()).thenReturn(warning).thenThrow(failure);
        try (var rows = new TrimmingResultSet(delegate)) {
            assertSame(stream, rows.getUnicodeStream(1));
            assertSame(stream, rows.getUnicodeStream("text"));
            assertSame(warning, rows.getWarnings());
            assertSame(failure, assertThrows(SQLException.class, () -> rows.getUnicodeStream(1)));
            assertSame(failure, assertThrows(SQLException.class, () -> rows.getUnicodeStream("text")));
            assertSame(failure, assertThrows(SQLException.class, rows::getWarnings));
        }
    }

    /** Rejects absent and blank SQL on both execution paths before touching the connection. */
    @Tag("CORE-13")
    @Test
    void requiresNonblankSqlBeforeJdbc() {
        var connection = mock(Connection.class);
        var query = new Query<Integer>(connection);
        assertSqlRequired(query);
        query.setQueryText("");
        assertSqlRequired(query);
        query.setQueryText(" \t\n");
        assertSqlRequired(query);
        verifyNoInteractions(connection);
    }

    /**
     * Checks both entry points and verifies that the handler never starts.
     * @param query the query with missing or blank SQL
     */
    private static void assertSqlRequired(Query<Integer> query) {
        assertEquals("Configure nonblank SQL text before using the query.",
                assertThrows(IllegalStateException.class, query::execute).getMessage());
        assertEquals("Configure nonblank SQL text before using the query.",
                assertThrows(IllegalStateException.class,
                        () -> query.withStream(stream -> fail("Handler must not run"))).getMessage());
    }

    /** Requires a factory even when the handler would ignore the stream. */
    @Tag("CORE-13")
    @Test
    void requiresFactoryBeforeJdbc() {
        var connection = mock(Connection.class);
        var query = new Query<Integer>(connection).setQueryText("select 'synthetic secret'");
        assertEquals("Configure a row factory before streaming results.",
                assertThrows(IllegalStateException.class,
                        () -> query.withStream(stream -> fail("Handler must not run"))).getMessage());
        verifyNoInteractions(connection);
    }

    /**
     * Checks substitution order and validates the final SQL on execution.
     * @throws SQLException if the mock setup or query fails
     */
    @Tag("CORE-13")
    @Test
    void validatesSubstitutionAndExecutesWithoutFactory() throws SQLException {
        var connection = mock(Connection.class);
        var query = new Query<Integer>(connection);
        assertEquals("Configure nonblank SQL text before using the query.",
                assertThrows(IllegalStateException.class, () -> query.replace("TOKEN", "sql")).getMessage());
        query.setQueryText(" ");
        assertThrows(IllegalStateException.class, () -> query.replace(" ", "sql"));
        query.setQueryText("TOKEN").replace("TOKEN", "");
        assertSqlRequired(query);
        verifyNoInteractions(connection);

        var statement = mock(PreparedStatement.class);
        when(connection.prepareStatement("delete from sample")).thenReturn(statement);
        query.setQueryText("delete from TOKEN").replace("TOKEN", "sample").execute();
        verify(statement).execute();
        verify(statement).close();
        verify(connection, never()).close();
    }
}
