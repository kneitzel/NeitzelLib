package de.neitzel.fx.example.grid;

import de.neitzel.grid.*;
import de.neitzel.grid.jdbc.*;

import org.h2.jdbcx.JdbcConnectionPool;

import java.math.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;

/** Application-owned database, fixture service and execution pool. */
public final class ProductCatalog implements AutoCloseable {
    /** Executor resources owned by the catalog. */
    public final ExecutorService workers;
    /** JDBC location of the demonstration catalog. */
    public final JdbcConnectionPool database;
    /** Source used for the corresponding local or JDBC execution path. */
    public final MemoryGridSource<Long, Product> memory;
    /** Source used for the corresponding local or JDBC execution path. */
    public final JdbcGridSource<Long, Product> jdbc;
    /** Example catalog rows available for display. */
    private List<Product> products = List.of();
    /** Number of entries or dimensions requested by the caller. */
    private final int size;
    // Keeps this in-memory database alive without DB_CLOSE_DELAY=-1 leaking it after close.
    /** Connection keeping the example database alive for the catalog lifetime. */
    private final Connection anchor;

    /**
     * Creates the product catalog with number of entries or dimensions requested by the caller.
     *
     * @param size number of entries or dimensions requested by the caller
     * @throws SQLException if the database rejects the query or JDBC resource access fails
     */
    public ProductCatalog(int size) throws SQLException {
        this(
                size,
                JdbcConnectionPool.create("jdbc:h2:mem:grid_" + UUID.randomUUID(), "sa", ""),
                Executors.newFixedThreadPool(4));
    }

    /**
     * Creates the product catalog with number of entries or dimensions requested by the caller, JDBC location or connection used by the catalog.
     *
     * @param size number of entries or dimensions requested by the caller
     * @param database JDBC location or connection used by the catalog
     * @param workers executor handling catalog queries
     * @throws SQLException if the database rejects the query or JDBC resource access fails
     */
    ProductCatalog(int size, JdbcConnectionPool database, ExecutorService workers)
            throws SQLException {
        this.size = size;
        this.database = Objects.requireNonNull(database);
        this.workers = Objects.requireNonNull(workers);
        Connection borrowed = null;
        try {
            borrowed = database.getConnection();
            anchor = borrowed;
            try (var s = anchor.createStatement()) {
                s.execute(
                        "CREATE TABLE products (id BIGINT PRIMARY KEY, name VARCHAR(200), name_key"
                                + " VARCHAR(250), category VARCHAR(100), category_key VARCHAR(120),"
                                + " quantity BIGINT, price DECIMAL(12,2))");
            }
            reset();
            memory =
                    new MemoryGridSource<>(
                            this::snapshot,
                            Product::id,
                            Long::compare,
                            memoryColumns(),
                            workers,
                            250);
            jdbc =
                    new JdbcGridSource<>(
                            database,
                            workers,
                            JdbcDialect.h2(),
                            "products",
                            "id",
                            jdbcColumns(),
                            ProductCatalog::read,
                            250,
                            10);
        } catch (SQLException | RuntimeException error) {
            try {
                DemoResources.closeAll(borrowed, database::dispose, workers::shutdown);
            } catch (RuntimeException cleanup) {
                error.addSuppressed(cleanup);
            }
            throw error;
        }
    }

    /**
     * Supplies the deterministic catalog rows used by the demo.
     *
     * @param size number of entries or dimensions requested by the caller
     * @return the deterministic catalog rows used by the demo
     */
    public static List<Product> fixtures(int size) {
        var rows = new ArrayList<Product>();
        String[] specials = {
            null,
            "",
            "Alpha",
            "alpha",
            "Äpfel",
            "İstanbul",
            "ß",
            "ss",
            "a%b",
            "a_b",
            "!literal",
            "O'Reilly",
            "😀",
            "𐀀",
            "",
            "é",
            "é",
            " trailing "
        };
        for (int i = 1; i <= size; i++)
            rows.add(
                    new Product(
                            i,
                            i <= specials.length ? specials[i - 1] : "Product " + (i % 137),
                            i % 17 == 0
                                    ? null
                                    : List.of("Hardware", "Office", "Food", "").get(i % 4),
                            i % 19 == 0 ? null : (long) (i % 80),
                            i % 23 == 0 ? null : BigDecimal.valueOf(i % 10007, 2)));
        return List.copyOf(rows);
    }

    /**
     * Describes the product fields permitted in SQL queries.
     *
     * @return the product fields permitted in SQL queries
     */
    public static List<JdbcColumn> jdbcColumns() {
        return List.of(
                JdbcColumn.integer("id", "id"),
                JdbcColumn.text("name", "name", "name_key"),
                JdbcColumn.text("category", "category", "category_key"),
                JdbcColumn.integer("quantity", "quantity"),
                JdbcColumn.decimal("price", "price", 12, 2));
    }

    /**
     * Maps product model values to the in-memory query schema.
     *
     * @return mappings used by the in-memory product query source
     */
    public static List<MemoryColumn<Product>> memoryColumns() {
        return List.of(
                new MemoryColumn<>(
                        "id", MemoryColumn.Kind.INTEGER, p -> new FilterValue.IntegerValue(p.id())),
                new MemoryColumn<>(
                        "name",
                        MemoryColumn.Kind.TEXT,
                        p -> p.name() == null ? null : new FilterValue.Text(p.name()),
                        Map.of(
                                "demo.name-length",
                                f -> {
                                    if (!(f instanceof LocalNameLength))
                                        throw new IllegalArgumentException(
                                                "Wrong custom condition");
                                    return v ->
                                            v instanceof FilterValue.Text t
                                                    && t.value().length() <= 5;
                                })),
                new MemoryColumn<>(
                        "category",
                        MemoryColumn.Kind.TEXT,
                        p -> p.category() == null ? null : new FilterValue.Text(p.category())),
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
                        p -> p.price() == null ? null : new FilterValue.Decimal(p.price())));
    }

    /**
     * Maps the current database row to its product model.
     *
     * @param rs JDBC result set positioned on the product row
     * @return product model decoded from the current JDBC row
     * @throws SQLException if the database rejects the query or JDBC resource access fails
     */
    public static GridRow<Long, Product> read(ResultSet rs) throws SQLException {
        var p =
                new Product(
                        rs.getLong("id"),
                        rs.getString("name"),
                        rs.getString("category"),
                        (Long) rs.getObject("quantity"),
                        rs.getBigDecimal("price"));
        return new GridRow<>(p.id(), p);
    }

    /**
     * Captures the current state for use independently of later changes.
     *
     * @return example catalog rows available for display
     */
    public synchronized List<Product> snapshot() {
        return products;
    }

    /**
     * Restores the example catalog's initial product rows.
     *
     * @throws SQLException if the database rejects the query or JDBC resource access fails
     */
    public synchronized void reset() throws SQLException {
        replace(fixtures(size));
    }

    /**
     * Adds a product to the example database.
     *
     * @throws SQLException if the database rejects the query or JDBC resource access fails
     */
    public synchronized void insert() throws SQLException {
        var copy = new ArrayList<>(products);
        long id = copy.stream().mapToLong(Product::id).max().orElse(0) + 1;
        var p = new Product(id, "Inserted " + id, "Office", 1L, new BigDecimal("1.00"));
        try (var c = database.getConnection()) {
            insert(c, List.of(p));
        }
        copy.add(p);
        products = List.copyOf(copy);
    }

    /**
     * Deletes the identified product from the example database.
     *
     * @param id identifier used to look up this entry
     * @throws SQLException if the database rejects the query or JDBC resource access fails
     */
    public synchronized void delete(long id) throws SQLException {
        try (var c = database.getConnection();
                var s = c.prepareStatement("DELETE FROM products WHERE id=?")) {
            s.setLong(1, id);
            s.executeUpdate();
        }
        products = products.stream().filter(p -> p.id() != id).toList();
    }

    /**
     * Writes changed product values under their stable key.
     *
     * @param rows rows participating in this result
     * @throws SQLException if the database rejects the query or JDBC resource access fails
     */
    private void replace(List<Product> rows) throws SQLException {
        try (var c = database.getConnection()) {
            c.setAutoCommit(false);
            try (var s = c.createStatement()) {
                s.executeUpdate("DELETE FROM products");
            }
            insert(c, rows);
            c.commit();
        }
        products = List.copyOf(rows);
    }

    /**
     * Adds a product to the example database.
     *
     * @param c open JDBC connection used by this operation
     * @param rows rows participating in this result
     * @throws SQLException if the database rejects the query or JDBC resource access fails
     */
    public static void insert(Connection c, List<Product> rows) throws SQLException {
        try (var s = c.prepareStatement("INSERT INTO products VALUES (?,?,?,?,?,?,?)")) {
            for (var p : rows) {
                s.setLong(1, p.id());
                s.setString(2, p.name());
                s.setString(3, key(p.name()));
                s.setString(4, p.category());
                s.setString(5, key(p.category()));
                s.setObject(6, p.quantity());
                s.setBigDecimal(7, p.price());
                s.addBatch();
            }
            s.executeBatch();
        }
    }

    /**
     * Reads the product's stable database identifier.
     *
     * @param text characters read or displayed by the operation
     * @return the product's stable database identifier
     */
    private static String key(String text) {
        return text == null ? null : text.toLowerCase(Locale.ROOT);
    }

    /** Releases the resources owned by {@code ProductCatalog}. */
    public void close() {
        workers.shutdown();
        try {
            if (!workers.awaitTermination(15, TimeUnit.SECONDS))
                throw new IllegalStateException("Queries did not finish before database shutdown");
            DemoResources.closeAll(anchor, database::dispose);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(error);
        }
    }
}
