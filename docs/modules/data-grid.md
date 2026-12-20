# Queries, snapshots and published pages

[Handbook](../README.md) · [Integration paths](../integration.md) · [Packages](../packages.md#data-grid) · [Build and diagnosis](../operations.md)

**`de.neitzel.lib:data-grid`** · [Module POM](../../data-grid/pom.xml)

Use this toolkit-independent module to share one query model between a local collection and a remote source. Each row has an application key. A position on the current page is transient.

## Integration
<!-- doc: id=data-grid.use kind=task audience=developer -->
<!-- relates: GRID-01 GRID-02 GRID-03 GRID-04 -->

1. Map each sortable field to an immutable scalar snapshot. Choose a stable unique key and comparator. Supply a collection snapshot on its owner thread and an application-owned worker executor.
2. Create `GridCoordinator` on its owner thread. Queue callbacks back to that thread. Use zero-based pages and keep requested filters separate from the page already displayed.
3. For an unpaged request, confirm the warning before fetching all rows. Approval triggers a fresh snapshot. A cancelled request can still complete on the worker.

## Functional specification

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| GRID-01 | Search for a literal text fragment containing pattern characters. | The fragment is literal and a missing value differs from empty text. |
| GRID-02 | Request all filtered rows above the warning threshold, then approve. | The first attempt requests confirmation and the new attempt checks the current data. |
| GRID-03 | Complete obsolete work after a newer request. | Stale results cannot replace the current page. |
| GRID-04 | A replacement query fails and the user retries. | The previous page survives and retry targets the latest query. |

## Implementation
<!-- doc: id=data-grid.structure kind=implementation audience=developer -->
<!-- relates: GRID-01 GRID-02 GRID-03 GRID-04 -->

`GridQuery` combines per-column conditions with AND. `MemoryGridSource` captures membership, keys and scalar values before worker processing. Stable keys break ties. The result retains references to the original models. `GridCoordinator` owns request ordering, error state and recovery. The [JDBC source](data-grid-jdbc.md) implements a database snapshot and [Gson](gson.md) stores portable setup state.

## Operations
<!-- doc: id=data-grid.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: GRID-01 GRID-02 GRID-03 GRID-04 -->

Rehearse two rapid filter changes and complete the older request last. The newer page must remain visible. For a stalled screen, check owner-thread delivery and the guard or confirmation callback before retrying. Drain the worker executor when the application shuts down.

Run `./mvnw -pl data-grid -am test` from the repository root. Inspect [the run conditions](../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=data-grid.check kind=reference audience=developer -->
<!-- relates: GRID-01 GRID-02 GRID-03 GRID-04 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| GRID-01 | [TextFilter](../../data-grid/src/main/java/de/neitzel/grid/TextFilter.java#L58) | [GridContractsTest](../../data-grid/src/test/java/de/neitzel/grid/GridContractsTest.java#L18-L27) | No database wildcard semantics. |
| GRID-02 | [MemoryGridSource](../../data-grid/src/main/java/de/neitzel/grid/MemoryGridSource.java#L96) | [MemoryGridSourceTest](../../data-grid/src/test/java/de/neitzel/grid/MemoryGridSourceTest.java#L130-L162) | Approval belongs to that attempt. |
| GRID-03 | [GridCoordinator](../../data-grid/src/main/java/de/neitzel/grid/GridCoordinator.java#L276) | [GridCoordinatorTest](../../data-grid/src/test/java/de/neitzel/grid/GridCoordinatorTest.java#L136-L160) | Include late failures and confirmations. |
| GRID-04 | [GridCoordinator](../../data-grid/src/main/java/de/neitzel/grid/GridCoordinator.java#L585) | [GridCoordinatorTest](../../data-grid/src/test/java/de/neitzel/grid/GridCoordinatorTest.java#L164-L180) | Requested and displayed states can diverge. |

## Further reading

[Module guide](../../data-grid/README.md)
