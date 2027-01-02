# Queries, snapshots and published pages

[Handbook](../../README.md) · [Integration paths](../../integration.md) · [Packages](../../packages.md#data-grid) · [Build and diagnosis](../../operations.md)

**`de.neitzel.lib:data-grid`** · [Module POM](../../../data-grid/pom.xml)

Use this toolkit-independent module to share one query model between a local collection and a remote source. Each row has an application key. A position on the current page is transient.

## Integration
<!-- doc: id=data-grid.use kind=task audience=developer -->
<!-- relates: GRID-01 GRID-02 GRID-03 GRID-04 GRID-05 GRID-06 -->

1. Map each sortable field to an immutable scalar snapshot. Choose a stable unique key and comparator. Supply a collection snapshot on its owner thread and an application-owned worker executor.
2. Create `GridCoordinator` on its owner thread. Queue callbacks back to that thread. Use zero-based pages and keep requested filters separate from the page already displayed.
3. For an unpaged request, confirm the warning before fetching all rows. Approval triggers a fresh snapshot. A cancelled request can still complete on the worker.

## Functional specification

[GRID-01 – GRID-06](../../SPECIFICATION.md#data-grid) · [Assessed outcomes](../../VERIFICATION.md#data-grid)

## Implementation
<!-- doc: id=data-grid.structure kind=implementation audience=developer -->
<!-- relates: GRID-01 GRID-02 GRID-03 GRID-04 GRID-05 GRID-06 -->

`GridQuery` combines per-column conditions with AND. `MemoryGridSource` captures membership, keys and scalar values before worker processing. Stable keys break ties. The result retains references to the original models. `GridCoordinator` owns request ordering, error state and recovery. The [JDBC source](../data-grid-jdbc/README.md) implements a database snapshot and [Gson](../gson/README.md) stores portable setup state.

GRID-05 keeps the compiled grid contracts independent of the JavaFX, JDBC
and Gson types and their NeitzelLib adapters. ArchUnit is a test dependency
of this module. The rule checks direct type references in production
bytecode. A class name passed as a string to reflection and an unused POM
dependency are outside that check.

## Operations
<!-- doc: id=data-grid.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: GRID-01 GRID-02 GRID-03 GRID-04 GRID-05 GRID-06 -->

Rehearse two rapid filter changes and complete the older request last. The newer page must remain visible. For a stalled screen, check owner-thread delivery and the guard or confirmation callback before retrying. Drain the worker executor when the application shuts down.

Run `./mvnw -pl data-grid -am test` from the repository root. Inspect [the run conditions](../../operations.md#read-the-evidence) before comparing results.

Run `./mvnw -pl data-grid -Dtest=GridArchitectureTest test` to check just the
architecture rule and its counterexample. A violation names the class or
member and the forbidden dependency. Keep toolkit, database and JSON
references in their adapters. The regular PR reactor runs this test too.

Run `python3 scripts/check-grid-openjml.py /path/to/openjml-21.0.30/openjml`
for the optional GRID-06 proof on Linux x86_64 with the
[pinned OpenJML release](../core/README.md#operations). The script checks
the constructor and offset against the bundled `Math.multiplyExact`
contract. It also checks two temporary mutations. Removing the constructor
guard violates the overflow invariant. Returning zero for every offset
violates the exact product postcondition. The ordinary JDK 25 build tests
the paging boundaries. The [Linux workflow](../../operations.md#run-the-openjml-source-checks)
runs the source proofs separately.

## Verification by rule
<!-- doc: id=data-grid.check kind=reference audience=developer -->
<!-- relates: GRID-01 GRID-02 GRID-03 GRID-04 GRID-05 GRID-06 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| GRID-01 | [TextFilter](../../../data-grid/src/main/java/de/neitzel/grid/TextFilter.java#L58) | [GridContractsTest](../../../data-grid/src/test/java/de/neitzel/grid/GridContractsTest.java#L20-L29) | No database wildcard semantics. |
| GRID-02 | [MemoryGridSource](../../../data-grid/src/main/java/de/neitzel/grid/MemoryGridSource.java#L96) | [MemoryGridSourceTest](../../../data-grid/src/test/java/de/neitzel/grid/MemoryGridSourceTest.java#L132-L164) | Approval belongs to that attempt. |
| GRID-03 | [GridCoordinator](../../../data-grid/src/main/java/de/neitzel/grid/GridCoordinator.java#L276) | [GridCoordinatorTest](../../../data-grid/src/test/java/de/neitzel/grid/GridCoordinatorTest.java#L138-L162) | Include late failures and confirmations. |
| GRID-04 | [GridCoordinator](../../../data-grid/src/main/java/de/neitzel/grid/GridCoordinator.java#L585) | [GridCoordinatorTest](../../../data-grid/src/test/java/de/neitzel/grid/GridCoordinatorTest.java#L167-L183) | Requested and displayed states can diverge. |
| GRID-05 | [Architecture rule](../../../data-grid/src/test/java/de/neitzel/grid/GridArchitectureTest.java#L16) | [Production bytecode](../../../data-grid/src/test/java/de/neitzel/grid/GridArchitectureTest.java#L25) · [JDBC counterexample](../../../data-grid/src/test/java/de/neitzel/grid/GridArchitectureTest.java#L35) | The counterexample does not enter the production import. |
| GRID-06 | [PageRequest.Paged](../../../data-grid/src/main/java/de/neitzel/grid/PageRequest.java#L9) | [Paging contract](../../../data-grid/src/test/java/de/neitzel/grid/GridContractsTest.java#L129) · [OpenJML](../../../scripts/check-grid-openjml.py#L34) | Constructor validation and exact long offset. |

## Further reading

[Module guide](usage.md)
