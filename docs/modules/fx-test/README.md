# Isolated JavaFX fixture for JUnit

[Handbook](../../README.md) · [Integration paths](../../integration.md) · [Packages](../../packages.md#fx-test) · [Build and diagnosis](../../operations.md)

**`de.neitzel.lib:fx-test`** · [Module POM](../../../fx-test/pom.xml)

Add this dependency with test scope. The extension isolates a JUnit Jupiter class and keeps the toolkit alive while testing multiple independent Views.

## Integration
<!-- doc: id=fx-test.use kind=task audience=developer -->
<!-- relates: FIXTURE-01 FIXTURE-02 -->

1. Annotate the class with `@FxTest` and accept `FxFixture fx` in the test. Choose the backend before toolkit startup. Drive a control with `fx.run` and return an observed value from `fx.call`.
2. From the test thread, use `fx.await("dialog closed", () -> !dialog.isShowing())` for an observable condition. Give the wait a name that will identify the missing event.
3. Load production FXML with `fx.loadWithDependencies`. Finish application work before returning from the test. The extension hides remaining windows and closes its per-test context.

## Functional specification

[FIXTURE-01 – FIXTURE-02](../../SPECIFICATION.md#fx-test) · [Assessed outcomes](../../VERIFICATION.md#fx-test)

## Implementation
<!-- doc: id=fx-test.structure kind=implementation audience=developer -->
<!-- relates: FIXTURE-01 FIXTURE-02 -->

`FxFixture` moves work across the toolkit boundary, forwards callback failures and checks for timeouts. Its [managed Views](../fx/README.md) use the ordinary loader. A test failure during teardown can originate in an earlier queued FX operation.

After a false evaluation, `await` compares elapsed nanoseconds with its
ten-second threshold. Subtracting two readings from the same JVM uses
signed Java `long` arithmetic and works across a sign wrap for elapsed
times from 0 to `Long.MAX_VALUE` nanoseconds. Predicate evaluation,
thread scheduling and polling can extend the observed wall-clock wait.
[JDK 25 elapsed-time contract](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/System.html#nanoTime())

Direct library dependencies · [fx](../fx/README.md)

## Operations
<!-- doc: id=fx-test.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: FIXTURE-01 FIXTURE-02 -->

When an assertion times out, check which thread is waiting and which callback changes the observed property. Keep blocking waits off the FX thread. Reproduce native focus and input issues on a display after running the headless suite.

Run `./mvnw -pl fx-test -am test` from the repository root. Inspect [the run conditions](../../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=fx-test.check kind=reference audience=developer -->
<!-- relates: FIXTURE-01 FIXTURE-02 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| FIXTURE-01 | [FxFixture](../../../fx-test/src/main/java/de/neitzel/fx/test/FxFixture.java#L107) | [FxFixtureTest](../../../fx-test/src/test/java/de/neitzel/fx/test/FxFixtureTest.java#L32-L38) | Verifies the named timeout and a subsequent successful wait. |
| FIXTURE-02 | [FxFixture](../../../fx-test/src/main/java/de/neitzel/fx/test/FxFixture.java#L135) | [FxFixtureTest](../../../fx-test/src/test/java/de/neitzel/fx/test/FxFixtureTest.java#L59-L92) | Application background work must already be stopped. |

The fixture uses the JDK 25 runtime tests for waiting and teardown. An
isolated OpenJML experiment confirmed the elapsed-time comparison under
Java arithmetic, including wraparound. It supplies no additional evidence
about the JavaFX callback or polling lifecycle.
