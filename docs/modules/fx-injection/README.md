# Neitzel services in FXML

[Handbook](../../README.md) · [Integration paths](../../integration.md) · [Packages](../../packages.md#fx-injection) · [Build and diagnosis](../../operations.md)

**`de.neitzel.lib:fx-injection`** · [Module POM](../../../fx-injection/pom.xml)

Use this adapter when an application already has an [ApplicationContext](../injection/README.md). It distinguishes reusable services from the fresh UI objects required by each [managed View](../fx/README.md).

## Integration
<!-- doc: id=fx-injection.use kind=task audience=developer -->
<!-- relates: BRIDGE-01 BRIDGE-02 -->

1. Create one application service context from a scan root or component index. Register the exact classes used as FXML Components in `NeitzelViewDependencies`, including row types.
2. Pass this adapter and the appropriate `ViewModelContext` to the loader. Load the same component twice to confirm that its nodes and controller instances differ.
3. Release each managed View and eventually close its Model context on the FX thread. Close application-owned shared services separately.

## Functional specification

[BRIDGE-01 – BRIDGE-02](../../SPECIFICATION.md#fx-injection) · [Assessed outcomes](../../VERIFICATION.md#fx-injection)

## Implementation
<!-- doc: id=fx-injection.structure kind=implementation audience=developer -->
<!-- relates: BRIDGE-01 BRIDGE-02 -->

The adapter uses the component set for type recognition, ordinary lookup for services and `createComponent` for owned View objects. It supplies a release action for each instance. An absent service and an exception while constructing a service have different meanings. [Person Desk](../fx-example/README.md) shows the index and registration set together.

Direct library dependencies · [fx](../fx/README.md) · [injection](../injection/README.md)

## Operations
<!-- doc: id=fx-injection.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: BRIDGE-01 BRIDGE-02 -->

If a nested Component fails, check its exact registration and then the types required by its constructor. Inspect both creation and cleanup errors. Reopening the window with the same service context should yield fresh UI nodes.

Run `./mvnw -pl fx-injection -am test` from the repository root. Inspect [the run conditions](../../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=fx-injection.check kind=reference audience=developer -->
<!-- relates: BRIDGE-01 BRIDGE-02 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| BRIDGE-01 | [NeitzelViewDependencies](../../../fx-injection/src/main/java/de/neitzel/fx/injection/NeitzelViewDependencies.java#L46) | [NeitzelViewDependenciesTest](../../../fx-injection/src/test/java/de/neitzel/fx/injection/NeitzelViewDependenciesTest.java#L60-L109) | Verify application-specific component registrations. |
| BRIDGE-02 | [NeitzelViewDependencies](../../../fx-injection/src/main/java/de/neitzel/fx/injection/NeitzelViewDependencies.java#L56) | [NeitzelViewDependencyFailuresTest](../../../fx-injection/src/test/java/de/neitzel/fx/injection/NeitzelViewDependencyFailuresTest.java#L40-L52) | Inspect the actual close cause. |

## Further reading

[Module guide](usage.md)
