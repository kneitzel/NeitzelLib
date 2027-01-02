# Neitzel services in FXML

[Handbook](../../README.md) · [Integration paths](../../integration.md) · [Packages](../../packages.md#fx-injection) · [Build and diagnosis](../../operations.md)

**`de.neitzel.lib:fx-injection`** · [Module POM](../../../fx-injection/pom.xml)

Use this adapter when an application already has an [ApplicationContext](../injection/README.md). It distinguishes reusable services from the fresh UI objects required by each [managed View](../fx/README.md).

## Integration
<!-- doc: id=fx-injection.use kind=task audience=developer -->
<!-- relates: BRIDGE-01 BRIDGE-02 BRIDGE-03 -->

1. Create one application service context from a scan root or component index. Register the exact classes used as FXML Components in `NeitzelViewDependencies`, including row types.
2. Pass this adapter and the appropriate `ViewModelContext` to the loader. Load the same component twice to confirm that its nodes and controller instances differ.
3. Release each managed View and eventually close its Model context on the FX thread. Close application-owned shared services separately.

## Functional specification

[BRIDGE-01 – BRIDGE-03](../../SPECIFICATION.md#fx-injection) · [Assessed outcomes](../../VERIFICATION.md#fx-injection)

## Implementation
<!-- doc: id=fx-injection.structure kind=implementation audience=developer -->
<!-- relates: BRIDGE-01 BRIDGE-02 BRIDGE-03 -->

The adapter uses the component set for type recognition, ordinary lookup for services and `createComponent` for owned View objects. It supplies a release action for each instance. `findService` returns an empty result when the requested type has no registration. A failure during creation of a registered service propagates with its cause. [Person Desk](../fx-example/README.md) shows the index and registration set together.

The scanner omits components with unresolved declared dependencies. A
registered service can still fail while looking up another component at
construction time. The bridge preserves that failure and its cause chain.

Direct library dependencies · [fx](../fx/README.md) · [injection](../injection/README.md)

## Operations
<!-- doc: id=fx-injection.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: BRIDGE-01 BRIDGE-02 BRIDGE-03 -->

If a nested Component fails, check its exact registration and then the types required by its constructor. Inspect both creation and cleanup errors. Reopening the window with the same service context should yield fresh UI nodes.

Run `./mvnw -pl fx-injection -am test` from the repository root. Inspect [the run conditions](../../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=fx-injection.check kind=reference audience=developer -->
<!-- relates: BRIDGE-01 BRIDGE-02 BRIDGE-03 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| BRIDGE-01 | [NeitzelViewDependencies](../../../fx-injection/src/main/java/de/neitzel/fx/injection/NeitzelViewDependencies.java#L46) | [NeitzelViewDependenciesTest](../../../fx-injection/src/test/java/de/neitzel/fx/injection/NeitzelViewDependenciesTest.java#L60-L109) | Verify application-specific component registrations. |
| BRIDGE-02 | [NeitzelViewDependencies](../../../fx-injection/src/main/java/de/neitzel/fx/injection/NeitzelViewDependencies.java#L56) | [NeitzelViewDependencyFailuresTest](../../../fx-injection/src/test/java/de/neitzel/fx/injection/NeitzelViewDependencyFailuresTest.java#L41-L53) | Inspect the actual close cause. |
| BRIDGE-03 | [NeitzelViewDependencies](../../../fx-injection/src/main/java/de/neitzel/fx/injection/NeitzelViewDependencies.java#L35) | [Container lookup test](../../../fx-injection/src/test/java/de/neitzel/fx/injection/NeitzelViewDependencyFailuresTest.java#L82) | Uses the real scanner and constructor resolution on JDK 25. |

The bridge uses JDK 25 tests for component resolution and exception causes.
The OpenJML 21.0.30 frontend cannot load its compiled FX and injection
dependencies. A separate class identity check provides no evidence about
what the container finds, constructs or reports.

## Further reading

[Module guide](usage.md)
