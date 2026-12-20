# Person Desk and workspace demonstrations

[Handbook](../README.md) · [Integration paths](../integration.md) · [Packages](../packages.md#fx-example) · [Build and diagnosis](../operations.md)

**`de.neitzel.lib:fx-example`** · [Module POM](../../fx-example/pom.xml)

Use the examples to compare an integration against a working consumer. Person Desk edits a sample person. Separate launchers cover data sources, themes, docking, persistence and remote desktop sessions.

## Integration
<!-- doc: id=fx-example.use kind=task audience=developer -->
<!-- relates: DESK-01 DESK-02 DESK-03 DESK-04 -->

1. On JDK 25 with JMODs, run `./mvnw -pl fx-example -am package`. Start PersonDesk from `fx-example/target/app/` on the build platform. The initial person is Ada Lovelace.
2. Edit the name in the form. Observe the greeting. Enter an invalid age and then a valid one to clear the conversion failure. Compare a typed edit with a direct Model setter.
3. Use the separate workspace example for restart and persistence experiments. Keep its file in a disposable location. Save a layout with two documents, close and reopen, then compare text and placement.

## Functional specification

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| DESK-01 | Launch the desk with its sample person. | The form displays the supplied person. |
| DESK-02 | Enter an invalid age, then correct the field. | The conversion failure is recorded and then cleared. |
| DESK-03 | Replacement of an existing workspace fails. | The prior file survives and a retry is possible. |
| DESK-04 | Move an editor between windows and veto the close request. | The workspace retains the editor and its content. |

## Implementation
<!-- doc: id=fx-example.structure kind=implementation audience=developer -->
<!-- relates: DESK-01 DESK-02 DESK-03 DESK-04 -->

`DeskApp.dependencies` reads the generated component index, gives the current person to the visit service and registers four Component types with the [adapter](fx-injection.md). Maven creates the index from compiled classes. The workspace demonstration owns storage of document text alongside the [docking](fx.md) snapshot. The [RDP view](fx-rdp.md) has its own demonstration.

Direct library dependencies · [rdp](rdp.md) · [fx-rdp](fx-rdp.md) · [rdp-h264](rdp-h264.md) · [data-grid-jdbc](data-grid-jdbc.md) · [fx-injection](fx-injection.md) · [gson](gson.md)

## Operations
<!-- doc: id=fx-example.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: DESK-01 DESK-02 DESK-03 DESK-04 -->

An IDE launch before `process-classes` may omit the index. Rebuild resources and inspect the packaged classpath. Keep `target/libs` with the runnable JAR. A failed workspace replacement should leave the last readable file available. Restore write access before retrying.

Run `./mvnw -pl fx-example -am test` from the repository root. Inspect [the run conditions](../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=fx-example.check kind=reference audience=developer -->
<!-- relates: DESK-01 DESK-02 DESK-03 DESK-04 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| DESK-01 | [DeskApp](../../fx-example/src/main/java/de/neitzel/fx/example/DeskApp.java#L47) | [DeskLoadsTest](../../fx-example/src/test/java/de/neitzel/fx/example/DeskLoadsTest.java#L73-L112) | JVM loading does not validate the native launcher. |
| DESK-02 | [DeskApp](../../fx-example/src/main/java/de/neitzel/fx/example/DeskApp.java#L94) | [DeskLoadsTest](../../fx-example/src/test/java/de/neitzel/fx/example/DeskLoadsTest.java#L182-L203) | Observe the validation state. |
| DESK-03 | [WorkspaceStore](../../fx-example/src/main/java/de/neitzel/fx/example/docking/workspace/WorkspaceStore.java#L57) | [WorkspaceStoreTest](../../fx-example/src/test/java/de/neitzel/fx/example/docking/workspace/WorkspaceStoreTest.java#L50-L67) | Validate permissions on the actual workspace directory. |
| DESK-04 | [ReferenceWorkspace](../../fx-example/src/main/java/de/neitzel/fx/example/docking/workspace/ReferenceWorkspace.java#L80) | [NativeReferenceWorkspaceTest](../../fx-example/src/test/java/de/neitzel/fx/example/docking/workspace/NativeReferenceWorkspaceTest.java#L59-L155) (8c1a893, Ubuntu 26.04 ARM64, Temurin 25.0.5.1+2, Xvfb with Openbox, JavaFX 27.0.1.1) · Veto consulted all four dockables and retained the original Notes editor with ab12ef. Failed save closed none. Retry saved ab12ef before four closures. | The check covers an isolated X11 desktop. Other desktop environments need separate qualification. |

## Further reading

[Module guide](../../fx-example/README.md) · [Product DataGrid: memory and H2](../../fx-example/docs/product-grid.md) · [Shared theme gallery](../../fx-example/docs/theme-gallery.md) · [Reference docking workspace](../../fx/docs/docking-workspace.md) · [Quit, save and replace a docking workspace](../../fx/docs/docking-shutdown.md)
