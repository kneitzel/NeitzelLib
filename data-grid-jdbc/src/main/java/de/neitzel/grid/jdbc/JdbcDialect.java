package de.neitzel.grid.jdbc;

import java.sql.*;

/** Explicit dialect boundary; only H2 is qualified by this delivery. */
public interface JdbcDialect {
    /**
     * Identifies the adapter's filter execution semantics.
     *
     * @return the adapter's filter execution semantics
     */
    String executionId();

    /**
     * Establishes the database snapshot shared by the count and page reads.
     *
     * @param connection open JDBC connection used for this operation
     * @param timeoutSeconds maximum wait in seconds
     * @throws SQLException if the database rejects the query or JDBC resource access fails
     */
    void beginSnapshot(Connection connection, int timeoutSeconds) throws SQLException;

    /**
     * Builds the dialect-specific clause for a bounded result page.
     *
     * @return the dialect-specific clause for a bounded result page
     */
    String paging();

    /**
     * Applies the configured timeout and executes the prepared query.
     *
     * @param statement prepared statement used for this page read
     * @param timeoutSeconds maximum wait in seconds
     * @return open JDBC result set produced by the prepared statement
     * @throws SQLException if the database rejects the query or JDBC resource access fails
     */
    private static ResultSet execute(PreparedStatement statement, int timeoutSeconds)
            throws SQLException {
        statement.setQueryTimeout(timeoutSeconds);
        return statement.executeQuery();
    }

    /** H2 default binary/Java-string collation and its vendor snapshot isolation level.
     * @return dialect implementing the supported H2 paging and transaction semantics
     */
    static JdbcDialect h2() {
        return new JdbcDialect() {
            /** {@inheritDoc} */
            public String executionId() {
                return "jdbc-h2";
            }

            /** {@inheritDoc} */
            public void beginSnapshot(Connection connection, int timeoutSeconds)
                    throws SQLException {
                if (!connection.getMetaData().getDatabaseProductName().equals("H2"))
                    throw new SQLException("H2 dialect requires H2");
                try (var s =
                                connection.prepareStatement(
                                        "SELECT SETTING_VALUE FROM INFORMATION_SCHEMA.SETTINGS"
                                                + " WHERE SETTING_NAME = 'COLLATION'");
                        var rs = execute(s, timeoutSeconds)) {
                    if (rs.next() && !rs.getString(1).equals("OFF"))
                        throw new SQLException("Only H2 OFF collation is qualified");
                }
                connection.setTransactionIsolation(
                        6); // H2 TRANSACTION_SNAPSHOT, not JDBC REPEATABLE_READ.
                connection.setAutoCommit(false);
            }

            /** {@inheritDoc} */
            public String paging() {
                return " OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";
            }
        };
    }
}
