# Isolated JavaFX fixture for JUnit

[Handbook](../README.md) · [Integration paths](../integration.md) · [Packages](../packages.md#fx-test) · [Build and diagnosis](../operations.md)

**`de.neitzel.lib:fx-test`** · [Module POM](../../fx-test/pom.xml)

Add this dependency with test scope. The extension isolates a JUnit Jupiter class and keeps the toolkit alive while testing multiple independent Views.

## Integration
<!-- doc: id=fx-test.use kind=task audience=developer -->
<!-- relates: FIXTURE-01 FIXTURE-02 -->

1. Annotate the class with `@FxTest` and accept `FxFixture fx` in the test. Choose the backend before toolkit startup. Drive a control with `fx.run` and return an observed value from `fx.call`.
2. From the test thread, use `fx.await("dialog closed", () -> !dialog.isShowing())` for an observable condition. Give the wait a name that will identify the missing event.
3. Load production FXML with `fx.loadWithDependencies`. Finish application work before returning from the test. The extension hides remaining windows and closes its per-test context.

## Functional specification

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| FIXTURE-01 | A named condition never becomes true. | The assertion names the timed-out condition and the fixture remains usable. |
| FIXTURE-02 | A test leaves a managed View and an unhandled callback. | Teardown detaches the View and surfaces the callback failure. |

## Implementation
<!-- doc: id=fx-test.structure kind=implementation audience=developer -->
<!-- relates: FIXTURE-01 FIXTURE-02 -->

`FxFixture` moves work across the toolkit boundary, forwards callback failures and checks for timeouts. Its [managed Views](fx.md) use the ordinary loader. A test failure during teardown can originate in an earlier queued FX operation.

Direct library dependencies · [fx](fx.md)

## Operations
<!-- doc: id=fx-test.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: FIXTURE-01 FIXTURE-02 -->

When an assertion times out, check which thread is waiting and which callback changes the observed property. Keep blocking waits off the FX thread. Reproduce native focus and input issues on a display after running the headless suite.

Run `./mvnw -pl fx-test -am test` from the repository root. Inspect [the run conditions](../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=fx-test.check kind=reference audience=developer -->
<!-- relates: FIXTURE-01 FIXTURE-02 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| FIXTURE-01 | [FxFixture](../../fx-test/src/main/java/de/neitzel/fx/test/FxFixture.java#L107) | [FxFixtureTest](../../fx-test/src/test/java/de/neitzel/fx/test/FxFixtureTest.java#L30-L36) | A timeout identifies the condition, not the underlying cause. |
| FIXTURE-02 | [FxFixture](../../fx-test/src/main/java/de/neitzel/fx/test/FxFixture.java#L135) | [FxFixtureTest](../../fx-test/src/test/java/de/neitzel/fx/test/FxFixtureTest.java#L56-L89) | Application background work must already be stopped. |
