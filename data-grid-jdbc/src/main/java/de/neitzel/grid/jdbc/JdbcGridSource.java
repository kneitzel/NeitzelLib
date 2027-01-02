package de.neitzel.grid.jdbc;

import de.neitzel.grid.*;

import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

import javax.sql.DataSource;

/** Mapped, parameterized queries. The application owns the DataSource and executor.
 * @param <K> type of the stable lookup key
 * @param <T> element type handled by this operation
 */
public final class JdbcGridSource<K, T> implements GridSource<K, T> {
    /**
     * Builds an application row from the current JDBC result-set position.
     *
     * @param <K> type of the stable lookup key
     * @param <T> element type handled by this operation
     */
    @FunctionalInterface
    public interface RowMapper<K, T> {
        /**
         * Maps the current JDBC row into its application representation.
         *
         * @param result result set positioned on the row to map
         * @return application row mapped from the current result-set position
         * @throws SQLException if the database rejects the query or JDBC resource access fails
         */
        GridRow<K, T> read(ResultSet result) throws SQLException;
    }

    /** Supplies the connection used for a JDBC query. */
    private final DataSource dataSource;
    /** Executor on which work is scheduled. */
    private final Executor executor;
    /** Paging, isolation and execution rules for the configured database. */
    private final JdbcDialect dialect;
    /** Validated SQL table identifier. */
    private final String table;
    /** Mapped SQL expression for stable row identity. */
    private final String key;
    /** SQL projection used by the row mapper. */
    private final String projection;
    /** Column definitions in their declared order. */
    private final Map<String, JdbcColumn> columns;
    /** Converts the current JDBC result row to the application model. */
    private final RowMapper<K, T> mapper;
    /** Maximum wait in seconds. */
    private final int timeoutSeconds;
    /** Operations and evaluations supported by the source or editor. */
    private final SourceCapabilities capabilities;

    /**
     * Creates a source that runs parameterized queries on the supplied executor and maps the selected columns to grid rows.
     *
     * @param dataSource connection provider used for each JDBC query
     * @param executor executor on which work is scheduled
     * @param dialect paging, isolation and execution rules for the configured database
     * @param table validated SQL table name underlying this data source
     * @param key physical database column providing stable row identities
     * @param columns column definitions in their declared order
     * @param mapper mapping function for the source representation
     * @param maximumPageSize largest permitted bounded page size
     * @param timeoutSeconds maximum wait in seconds
     */
    public JdbcGridSource(
            DataSource dataSource,
            Executor executor,
            JdbcDialect dialect,
            String table,
            String key,
            List<JdbcColumn> columns,
            RowMapper<K, T> mapper,
            int maximumPageSize,
            int timeoutSeconds) {
        this.dataSource = Objects.requireNonNull(dataSource);
        this.executor = Objects.requireNonNull(executor);
        this.dialect = Objects.requireNonNull(dialect);
        this.table = JdbcColumn.identifier(table);
        this.key = JdbcColumn.identifier(key);
        this.mapper = Objects.requireNonNull(mapper);
        if (timeoutSeconds < 1)
            throw new IllegalArgumentException("A positive query timeout is required");
        this.timeoutSeconds = timeoutSeconds;
        capabilities = new SourceCapabilities(true, true, maximumPageSize);
        var mapped = new LinkedHashMap<String, JdbcColumn>();
        var selected = new LinkedHashSet<String>();
        selected.add(key);
        for (var c : columns) {
            if (mapped.put(c.id(), c) != null)
                throw new IllegalArgumentException("Duplicate column");
            selected.add(c.sqlName());
        }
        this.columns = Map.copyOf(mapped);
        projection = String.join(",", selected);
    }

    /**
     * Describes the operations and typed conditions this source can execute.
     *
     * @return operations and evaluations supported by the source or editor
     */
    public SourceCapabilities capabilities() {
        return capabilities;
    }

    /**
     * Identifies the filter evaluator used by the selected data source.
     *
     * @return stable identifier of the evaluator used to execute conditions
     */
    public String filterExecutionId() {
        return dialect.executionId();
    }

    /**
     * Resolves an explicitly mapped column before constructing SQL.
     *
     * @param id identifier used to look up this entry
     * @return an explicitly mapped column before constructing SQL
     */
    private JdbcColumn column(String id) {
        var c = columns.get(id);
        if (c == null) throw new IllegalArgumentException("Unknown column: " + id);
        return c;
    }

    /**
     * Checks the requested condition against the source's supported semantics before execution.
     *
     * @param filter typed condition applied to a mapped column
     */
    public void validateFilter(FilterCondition filter) {
        compile(filter, new ArrayList<>());
    }

    /**
     * Submits the validated query to the JDBC executor.
     *
     * @param query requested filters, sort order and page selection
     * @return cancellable execution whose completion supplies the requested page or failure
     */
    public QueryExecution<K, T> query(GridQuery query) {
        return query(query, QueryOptions.defaults());
    }

    /**
     * Submits the validated query to the JDBC executor.
     *
     * @param query requested filters, sort order and page selection
     * @param options options controlling how the operation runs
     * @return cancellable execution whose completion supplies the requested page or failure
     */
    public QueryExecution<K, T> query(GridQuery query, QueryOptions options) {
        Objects.requireNonNull(query);
        Objects.requireNonNull(options);
        var execution = new Execution();
        try {
            capabilities.validate(query.page());
            var parameters = new ArrayList<Object>();
            String where = where(query.filters(), parameters);
            var order = new ArrayList<String>();
            for (var sort : query.sort()) {
                var c = column(sort.columnId());
                order.add(
                        (c.kind() == JdbcColumn.Kind.TEXT ? c.comparisonKey() : c.sqlName())
                                + (sort.direction() == SortKey.Direction.ASCENDING
                                        ? " ASC"
                                        : " DESC")
                                + " NULLS LAST");
            }
            order.add(key + " ASC");
            String rows =
                    "SELECT "
                            + projection
                            + " FROM "
                            + table
                            + where
                            + " ORDER BY "
                            + String.join(",", order)
                            + (query.page() instanceof PageRequest.Paged ? dialect.paging() : "");
            executor.execute(
                    () -> {
                        try {
                            execution.check();
                            execution.result.complete(
                                    execute(execution, query, options, where, rows, parameters));
                        } catch (Error failure) {
                            execution.result.completeExceptionally(failure);
                            throw failure;
                        } catch (Exception failure) {
                            execution.result.completeExceptionally(failure);
                        }
                    });
        } catch (RuntimeException failure) {
            execution.result.completeExceptionally(failure);
        }
        return execution;
    }

    /**
     * Executes the count and row reads within the source query.
     *
     * @param execution handle retaining the current work and its cancellation state
     * @param query requested filters, sort order and page selection
     * @param options options controlling how the operation runs
     * @param where parameterized predicate used in the count and data queries
     * @param sql prepared SQL text using positional bind parameters
     * @param parameters values bound in the same order as SQL placeholders
     * @return page assembled from matching rows and count information in the query snapshot
     * @throws SQLException if the database rejects the query or JDBC resource access fails
     */
    private PageResult<K, T> execute(
            Execution execution,
            GridQuery query,
            QueryOptions options,
            String where,
            String sql,
            List<Object> parameters)
            throws SQLException {
        try (var connection = dataSource.getConnection()) {
            boolean auto = connection.getAutoCommit();
            int isolation = connection.getTransactionIsolation();
            if (!auto)
                throw new SQLException("Borrowed connection must be idle with autoCommit=true");
            Throwable primary = null;
            try {
                dialect.beginSnapshot(connection, timeoutSeconds);
                execution.check();
                long count;
                try (var statement =
                                execution.prepare(
                                        connection,
                                        "SELECT COUNT(*) FROM " + table + where,
                                        parameters);
                        var rs = statement.executeQuery()) {
                    rs.next();
                    count = rs.getLong(1);
                }
                execution.active.set(null);
                execution.check();
                if (query.page() instanceof PageRequest.All
                        && count > options.allWarningThreshold()
                        && !options.allApproved()) throw new AllRowsConfirmationRequired(count);
                var values = new ArrayList<>(parameters);
                if (query.page() instanceof PageRequest.Paged p) {
                    values.add(p.offset());
                    values.add(p.pageSize());
                }
                var result = new ArrayList<GridRow<K, T>>();
                try (var statement = execution.prepare(connection, sql, values);
                        var rs = statement.executeQuery()) {
                    while (rs.next()) {
                        execution.check();
                        result.add(mapper.read(rs));
                    }
                }
                execution.active.set(null);
                execution.check();
                var page =
                        new PageResult<>(
                                query.page(),
                                result,
                                OptionalLong.of(count),
                                query.page() instanceof PageRequest.Paged p
                                        && JdbcPaging.hasMore(count, p.offset(), p.pageSize()));
                connection.commit();
                return page;
            } catch (SQLException | RuntimeException | Error failure) {
                primary = failure;
                throw failure;
            } finally {
                execution.active.set(null);
                SQLException cleanup = null;
                try {
                    connection.rollback();
                } catch (SQLException ex) {
                    cleanup = ex;
                }
                try {
                    connection.setTransactionIsolation(isolation);
                } catch (SQLException ex) {
                    if (cleanup == null) cleanup = ex;
                    else cleanup.addSuppressed(ex);
                }
                try {
                    connection.setAutoCommit(auto);
                } catch (SQLException ex) {
                    if (cleanup == null) cleanup = ex;
                    else cleanup.addSuppressed(ex);
                }
                if (cleanup != null) {
                    if (primary != null) primary.addSuppressed(cleanup);
                    else throw cleanup;
                }
            }
        }
    }

    /**
     * Builds the parameterized predicate for the active column filters.
     *
     * @param filters column conditions combined in the query
     * @param args arguments passed by the launcher
     * @return the parameterized predicate for the active column filters
     */
    private String where(List<FilterCondition> filters, List<Object> args) {
        if (filters.isEmpty()) return "";
        return " WHERE "
                + String.join(
                        " AND ", filters.stream().map(f -> "(" + compile(f, args) + ")").toList());
    }

    /**
     * Translates a supported filter into its SQL predicate and bound parameters.
     *
     * @param f typed condition to compile
     * @param args arguments passed by the launcher
     * @return parameterized predicate for the supplied condition
     */
    private String compile(FilterCondition f, List<Object> args) {
        var c = column(f.columnId());
        String field = c.sqlName();
        if (f instanceof MissingFilter m)
            return field + (m.missing() ? " IS NULL" : " IS NOT NULL");
        if (f instanceof TextFilter t) {
            if (c.kind() != JdbcColumn.Kind.TEXT)
                throw new IllegalArgumentException("Text filter requires text column");
            field = t.caseSensitive() ? field : c.comparisonKey();
            String operand = t.caseSensitive() ? t.operand() : t.operand().toLowerCase(Locale.ROOT);
            if (t.operator() == TextFilter.Operator.EQUALS) {
                args.add(operand);
                return field + " = ?";
            }
            operand = operand.replace("!", "!!").replace("%", "!%").replace("_", "!_");
            args.add(
                    switch (t.operator()) {
                        case CONTAINS -> "%" + operand + "%";
                        case STARTS_WITH -> operand + "%";
                        case ENDS_WITH -> "%" + operand;
                        default -> throw new IllegalStateException();
                    });
            return field + " LIKE ? ESCAPE '!'";
        }
        if (f instanceof NumericFilter n) {
            c.number(n.operand());
            args.add(n.operand());
            if (n.operator() == NumericFilter.Operator.RANGE) {
                c.number(n.upper());
                args.add(n.upper());
                return field + " BETWEEN ? AND ?";
            }
            return field
                    + switch (n.operator()) {
                        case EQUALS -> " = ?";
                        case LESS -> " < ?";
                        case LESS_OR_EQUAL -> " <= ?";
                        case GREATER -> " > ?";
                        case GREATER_OR_EQUAL -> " >= ?";
                        default -> throw new IllegalStateException();
                    };
        }
        if (f instanceof ValueFilter v) {
            var marks = new ArrayList<String>();
            for (var value : v.values()) {
                args.add(c.value(value));
                marks.add("?");
            }
            String membership =
                    marks.isEmpty() ? "1=0" : field + " IN (" + String.join(",", marks) + ")";
            return membership + (v.includeMissing() ? " OR " + field + " IS NULL" : "");
        }
        throw new UnsupportedOperationException("JDBC does not support filter: " + f.typeId());
    }

    /** Owns the completion and cancellation state for one JDBC query. */
    private final class Execution implements QueryExecution<K, T> {

        /** Creates an instance of {@code Execution}. */
        private Execution() {}

        /** Completion signal for outcome produced by the operation. */
        final CompletableFuture<PageResult<K, T>> result = new CompletableFuture<>();
        /** Remembers cancellation before and after statement creation. */
        final AtomicBoolean cancelled = new AtomicBoolean();
        /** Statement available for canceling an in-flight query. */
        final AtomicReference<Statement> active = new AtomicReference<>();

        /**
         * Obtains the asynchronous query result for assertions.
         *
         * @return outcome produced by the operation
         */
        public CompletionStage<PageResult<K, T>> result() {
            return result;
        }

        /** Requests cancellation of in-flight JDBC work. */
        public void cancel() {
            cancelled.set(true);
            var statement = active.get();
            if (statement != null)
                try {
                    statement.cancel();
                } catch (SQLException ignored) {
                    /* Best effort; obsolete publication is independently rejected. */
                }
            result.cancel(false);
        }

        /** Checks for cancellation before proceeding with JDBC work. */
        void check() {
            if (cancelled.get()) throw new CancellationException("JDBC request cancelled");
        }

        /**
         * Prepares the JDBC statement and binds its ordered filter parameters.
         *
         * @param connection open JDBC connection used for this operation
         * @param sql prepared SQL text using positional bind parameters
         * @param parameters values bound in the same order as SQL placeholders
         * @return statement with query parameters bound in order
         * @throws SQLException if the database rejects the query or JDBC resource access fails
         */
        PreparedStatement prepare(Connection connection, String sql, List<Object> parameters)
                throws SQLException {
            check();
            var statement = connection.prepareStatement(sql);
            try {
                statement.setQueryTimeout(timeoutSeconds);
                for (int i = 0; i < parameters.size(); i++)
                    statement.setObject(i + 1, parameters.get(i));
                active.set(statement);
                check();
                return statement;
            } catch (SQLException | RuntimeException failure) {
                try {
                    statement.close();
                } catch (SQLException close) {
                    failure.addSuppressed(close);
                }
                throw failure;
            }
        }
    }
}
