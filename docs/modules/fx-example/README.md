# Person Desk and workspace demonstrations

[Handbook](../../README.md) · [Integration paths](../../integration.md) · [Packages](../../packages.md#fx-example) · [Build and diagnosis](../../operations.md)

**`de.neitzel.lib:fx-example`** · [Module POM](../../../fx-example/pom.xml)

Use the examples to compare an integration against a working consumer. Person Desk edits a sample person. Separate launchers cover data sources, themes, docking, persistence and remote desktop sessions.

## Integration
<!-- doc: id=fx-example.use kind=task audience=developer -->
<!-- relates: DESK-01 DESK-02 DESK-03 DESK-04 DESK-05 -->

1. On JDK 25 with JMODs, run `./mvnw -pl fx-example -am package`. Start PersonDesk from `fx-example/target/app/` on the build platform. The initial person is Ada Lovelace.
2. Edit the name in the form. Observe the greeting. Enter an invalid age and then a valid one to clear the conversion failure. Compare a typed edit with a direct Model setter.
3. Use the separate workspace example for restart and persistence experiments. Keep its file in a disposable location. Save a layout with two documents, close and reopen, then compare text and placement.

## Functional specification

[DESK-01 – DESK-05](../../SPECIFICATION.md#fx-example) · [Assessed outcomes](../../VERIFICATION.md#fx-example)

## Implementation
<!-- doc: id=fx-example.structure kind=implementation audience=developer -->
<!-- relates: DESK-01 DESK-02 DESK-03 DESK-04 DESK-05 -->

`DeskApp.dependencies` reads the generated component index, gives the current person to the visit service and registers four Component types with the [adapter](../fx-injection/README.md). Maven creates the index from compiled classes. The workspace demonstration owns storage of document text alongside the [docking](../fx/README.md) snapshot. The [RDP view](../fx-rdp/README.md) has its own demonstration.

Direct library dependencies · [rdp](../rdp/README.md) · [fx-rdp](../fx-rdp/README.md) · [rdp-h264](../rdp-h264/README.md) · [data-grid-jdbc](../data-grid-jdbc/README.md) · [fx-injection](../fx-injection/README.md) · [gson](../gson/README.md)

## Operations
<!-- doc: id=fx-example.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: DESK-01 DESK-02 DESK-03 DESK-04 DESK-05 -->

An IDE launch before `process-classes` may omit the index. Rebuild resources and inspect the packaged classpath. Keep `target/libs` with the runnable JAR. A failed workspace replacement should leave the last readable file available. Restore write access before retrying.

Run `./mvnw -pl fx-example -am test` from the repository root. Inspect [the run conditions](../../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=fx-example.check kind=reference audience=developer -->
<!-- relates: DESK-01 DESK-02 DESK-03 DESK-04 DESK-05 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| DESK-01 | [DeskApp](../../../fx-example/src/main/java/de/neitzel/fx/example/DeskApp.java#L47) | [DeskLoadsTest](../../../fx-example/src/test/java/de/neitzel/fx/example/DeskLoadsTest.java#L75-L114) | JVM loading does not validate the native launcher. |
| DESK-02 | [DeskApp](../../../fx-example/src/main/java/de/neitzel/fx/example/DeskApp.java#L94) | [DeskLoadsTest](../../../fx-example/src/test/java/de/neitzel/fx/example/DeskLoadsTest.java#L185-L206) | Observe the validation state. |
| DESK-03 | [WorkspaceStore](../../../fx-example/src/main/java/de/neitzel/fx/example/docking/workspace/WorkspaceStore.java#L57) | [WorkspaceStoreTest](../../../fx-example/src/test/java/de/neitzel/fx/example/docking/workspace/WorkspaceStoreTest.java#L52-L69) | Validate permissions on the actual workspace directory. |
| DESK-04 | [ReferenceWorkspace](../../../fx-example/src/main/java/de/neitzel/fx/example/docking/workspace/ReferenceWorkspace.java#L80) | [NativeReferenceWorkspaceTest](../../../fx-example/src/test/java/de/neitzel/fx/example/docking/workspace/NativeReferenceWorkspaceTest.java#L61-L157) (8c1a893, Ubuntu 26.04 ARM64, Temurin 25.0.5.1+2, Xvfb with Openbox, JavaFX 27.0.1.1) · Veto consulted all four dockables and retained the original Notes editor with ab12ef. Failed save closed none. Retry saved ab12ef before four closures. | The check covers an isolated X11 desktop. Other desktop environments need separate qualification. |
| DESK-05 | [PricePresetEditor](../../../fx-example/src/main/java/de/neitzel/fx/example/grid/PricePresetEditor.java#L69) | [ProductGridDemoTest](../../../fx-example/src/test/java/de/neitzel/fx/example/grid/ProductGridDemoTest.java#L323) | JDK 25 validates the real FXML controller and exact BigDecimal values at the boundary. |

The price editor uses JVM tests for decimal normalization and domain checks.
OpenJML 21.0.30's JDK 21 frontend cannot load the JavaFX class files built
for JDK 25. An isolated attempt to prove exact rescaling and numerical
equality with the bundled BigDecimal contracts reached the proof time limit.

## Further reading

[Module guide](usage.md) · [Product DataGrid: memory and H2](product-grid.md) · [Shared theme gallery](theme-gallery.md) · [Reference docking workspace](../fx/docking/workspace.md) · [Quit, save and replace a docking workspace](../fx/docking/shutdown.md)

## Detailed guides

- [MVVM content and local/global bars](docking-mvvm.md)
- [Reset a live workspace](docking-reset.md)
