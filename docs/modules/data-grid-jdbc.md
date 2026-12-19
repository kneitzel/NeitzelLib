# Consistent H2 pages

[Handbook](../README.md) · [Integration paths](../integration.md) · [Packages](../packages.md#data-grid-jdbc) · [Build and diagnosis](../operations.md)

**`de.neitzel.lib:data-grid-jdbc`** · [Module POM](../../data-grid-jdbc/pom.xml)

Use this adapter with the [grid contracts](data-grid.md) when the complete dataset lives in H2. The application supplies the driver, pool, executor, schema and mapper. The tested dialect is H2 2.5.252.

## Integration
<!-- doc: id=data-grid-jdbc.use kind=task audience=developer -->
<!-- relates: JDBC-01 JDBC-02 -->

1. Map approved simple column names in Java. Use a unique non-null key. Keep a companion lower-case text column synchronized using `Locale.ROOT` and retain the original value for exact checklists.
2. Create `JdbcGridSource` with `JdbcDialect.h2()`, page limit and statement timeout. Return a `GridRow` with the database key. A mapper should only read the current row.
3. Compare a two-page search containing a literal percent sign with a memory source. Check tie order across page boundaries. Supply a separate provider for source-wide checklist choices.

## Functional specification

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| JDBC-01 | Apply a text filter containing wildcard characters and page the sorted matches. | The adapter returns the literal matches in page order. |
| JDBC-02 | A database query fails after borrowing a connection. | The adapter releases the connection on failure. |

## Implementation
<!-- doc: id=data-grid-jdbc.structure kind=implementation audience=developer -->
<!-- relates: JDBC-01 JDBC-02 -->

The translator validates mapping and precision and binds user operands. A worker borrows an idle auto-commit connection, checks the dialect, counts and selects under H2 snapshot isolation, then restores the connection. Requests for All can return a confirmation requirement after counting. Confirmation starts a new transaction.

Direct library dependencies · [data-grid](data-grid.md)

## Operations
<!-- doc: id=data-grid-jdbc.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: JDBC-01 JDBC-02 -->

When text results differ, compare paired original and comparison columns and verify the database collation. Reject a pooled connection already in a transaction. After cancellation wait for workers to finish before closing the pool. Check suppressed exceptions when the original error concerns cleanup.

Run `./mvnw -pl data-grid-jdbc -am test` from the repository root. Inspect [the run conditions](../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=data-grid-jdbc.check kind=reference audience=developer -->
<!-- relates: JDBC-01 JDBC-02 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| JDBC-01 | [JdbcGridSource](../../data-grid-jdbc/src/main/java/de/neitzel/grid/jdbc/JdbcGridSource.java#L324) | [JdbcGridSourceTest](../../data-grid-jdbc/src/test/java/de/neitzel/grid/jdbc/JdbcGridSourceTest.java#L37-L51) | H2 only. |
| JDBC-02 | [JdbcGridSource](../../data-grid-jdbc/src/main/java/de/neitzel/grid/jdbc/JdbcGridSource.java#L216) | [JdbcGridSourceTest](../../data-grid-jdbc/src/test/java/de/neitzel/grid/jdbc/JdbcGridSourceTest.java#L59-L71) | Check the actual pool reset policy independently. |

## Further reading

[Module guide](../../data-grid-jdbc/README.md) · [Product DataGrid: memory and H2](../../fx-example/docs/product-grid.md)
