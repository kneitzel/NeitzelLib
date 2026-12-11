package de.neitzel.core.sql;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Checks the Query and trimming contracts at the JDBC boundary. */
final class QueryContractTest {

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
        when(rows.getStatement()).thenReturn(statement);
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
    @Test
    void closesResourcesEvenWhenTheHandlerStopsEarly() throws SQLException {
        var connection = mock(Connection.class);
        var statement = mock(PreparedStatement.class);
        var rows = mock(ResultSet.class);
        when(connection.prepareStatement("select score")).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(rows);
        when(rows.getStatement()).thenReturn(statement);
        when(rows.next()).thenReturn(true);
        var query = new Query<Integer>(connection).setQueryText("select score").factory(Query.INTEGER_FACTORY);
        assertTrue(query.withStream(Stream::findFirst).isPresent());
        var failure = new IllegalStateException("handler failed");
        assertSame(failure, assertThrows(IllegalStateException.class, () -> query.withStream(stream -> {
            throw failure;
        })));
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
            assertEquals(17, rows.getInt(2));
            assertTrue(rows.getBoolean("active"));
        }
    }
}
