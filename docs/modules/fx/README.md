# Managed Views and desktop controls

[Handbook](../../README.md) · [Integration paths](../../integration.md) · [Packages](../../packages.md#fx) · [Build and diagnosis](../../operations.md)

**`de.neitzel.lib:fx`** · [Module POM](../../../fx/pom.xml)

Use the JavaFX controls independently or load a managed FXML View of an existing JavaBean. A Model owns domain state. The ViewModel exposes observable Attributes. A View owns its bindings, controls and controller.

## Integration
<!-- doc: id=fx.use kind=task audience=developer -->
<!-- relates: FX-01 FX-02 FX-03 FX-04 FX-05 FX-06 FX-07 FX-08 FX-09 FX-10 FX-11 FX-12 -->

1. Start with the [runnable form](quick-start.md). Create a `ViewModelContext` on the FX thread and load each View through `ViewLoader.loadWithDependencies`. Pass the same Model and context when two windows should edit the same values.
2. Update the observable ViewModel property when code must refresh controls. A plain JavaBean setter alone produces no change notification. Use one-way binding for computed display text and two-way binding for editable values.
3. Choose `Table` for Component rows over an owned collection. Choose `DataGrid` for explicit filters, paging and stable keys. Configure persistence before the first load. Avoid writing defaults over an unreadable saved setup.
4. For docking, attach a manager to a stage and pane. Give each editor a stable identifier and a close policy. Restore a snapshot into a fresh manager before showing it. Dispose each View as its editor closes and close the shared context after the final owner.

## Functional specification

[FX-01 – FX-12](../../SPECIFICATION.md#fx) · [Assessed outcomes](../../VERIFICATION.md#fx)

## Implementation
<!-- doc: id=fx.structure kind=implementation audience=developer -->
<!-- relates: FX-01 FX-02 FX-03 FX-04 FX-05 FX-06 FX-07 FX-08 FX-09 FX-10 FX-11 FX-12 -->

`LoadedView.close` releases the individual binding scope. The context owns the shared ViewModels and any remaining managed Views. The [injection bridge](../fx-injection/README.md) is optional. `AsyncCommand` tracks in-flight work while the application supplies the executor. `DockingManager` manages placement and close requests separately from application documents.

`DataGrid` delegates requests to the [neutral coordinator](../data-grid/README.md). A [persistence service](../gson/README.md) can outlive a detached control. `HtmlViewer` prepares local pages and exposes an explicit image-loading action. Treat a change of document as a fresh decision about external images.

The [Table result model](table-results.md) stages rows before publishing a replacement. A [theme manager](themes.md) registers scenes and changes its own styles without taking over application styles. Review [standalone bars](bars.md), [generated ViewModels](generated-viewmodels.md) and [custom filter editors](filter-editors.md) when adding optional controls.

Direct library dependencies · [data-grid](../data-grid/README.md) · [core](../core/README.md)

## Operations
<!-- doc: id=fx.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: FX-01 FX-02 FX-03 FX-04 FX-05 FX-06 FX-07 FX-08 FX-09 FX-10 FX-11 FX-12 -->

When edits do not propagate, compare Model identity, context identity, converter errors and binding direction in that order. When a layout fails to restore, retain the input, inspect the restore result and test an empty manager with the same resolver. For unreadable preferences, make a backup before explicitly resetting. Native pointer, focus and tray behavior require an interactive platform run.

Run `./mvnw -pl fx -am test` from the repository root. Inspect [the run conditions](../../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=fx.check kind=reference audience=developer -->
<!-- relates: FX-01 FX-02 FX-03 FX-04 FX-05 FX-06 FX-07 FX-08 FX-09 FX-10 FX-11 FX-12 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| FX-01 | [LoadedView](../../../fx/src/main/java/de/neitzel/fx/view/LoadedView.java#L35) | [ManagedViewTest](../../../fx/src/test/java/de/neitzel/fx/view/ManagedViewTest.java#L47-L86) | A different context isolates its own ViewModel. |
| FX-02 | [ViewLoader](../../../fx/src/main/java/de/neitzel/fx/view/ViewLoader.java#L32) | [ManagedViewTest](../../../fx/src/test/java/de/neitzel/fx/view/ManagedViewTest.java#L95-L115) | Check the original binding diagnostic. |
| FX-03 | [AsyncCommand](../../../fx/src/main/java/de/neitzel/fx/view/AsyncCommand.java#L141) | [AsyncCommandTest](../../../fx/src/test/java/de/neitzel/fx/view/AsyncCommandTest.java#L155-L201) | Caller owns executor shutdown. |
| FX-04 | [DockingManager](../../../fx/src/main/java/de/neitzel/fx/docking/DockingManager.java#L1219) | [RestoreDockingLayoutTest](../../../fx/src/test/java/de/neitzel/fx/view/RestoreDockingLayoutTest.java#L37-L92) | Test monitor changes separately. |
| FX-05 | [GridPersistenceAttachment](../../../fx/src/main/java/de/neitzel/fx/view/GridPersistenceAttachment.java#L127) | [GridPersistenceAttachmentTest](../../../fx/src/test/java/de/neitzel/fx/view/GridPersistenceAttachmentTest.java#L172-L202) | Preserve corrupt input for inspection. |
| FX-06 | [HtmlViewer](../../../fx/src/main/java/de/neitzel/fx/control/HtmlViewer.java#L241) | [HtmlViewerTest](../../../fx/src/test/java/de/neitzel/fx/control/HtmlViewerTest.java#L279-L360) | The test observes a loopback server. |
| FX-07 | [DataGrid](../../../fx/src/main/java/de/neitzel/fx/view/DataGrid.java#L1947) | [DataGridTest](../../../fx/src/test/java/de/neitzel/fx/view/DataGridTest.java#L271-L288) | The external executor may still have work. |
| FX-08 | [DockingManager](../../../fx/src/main/java/de/neitzel/fx/docking/DockingManager.java#L645) | [NativeKeyboardDockingTest](../../../fx/src/test/java/de/neitzel/fx/view/NativeKeyboardDockingTest.java#L52-L90) (8c1a893, Ubuntu 26.04 ARM64, Temurin 25.0.5.1+2, Xvfb with Openbox, JavaFX 27.0.1.1) · All three keyboard repetitions moved Notes between windows and accepted immediate typing at the retained selection. The editor showed ab1ef and then ab12ef and remained active. | The check covers an isolated X11 desktop. Other desktop environments need separate qualification. |
| FX-09 | [ThemeManager](../../../fx/src/main/java/de/neitzel/fx/theme/ThemeManager.java#L154) | [ThemeManagerTest](../../../fx/src/test/java/de/neitzel/fx/view/ThemeManagerTest.java#L122-L154) | Also covers detected partial installation. |
| FX-10 | [TableResults](../../../fx/src/main/java/de/neitzel/fx/view/TableResults.java#L578) | [TableResultsTest](../../../fx/src/test/java/de/neitzel/fx/view/TableResultsTest.java#L132-L158) | The application must still handle row disposal diagnostics. |
| FX-11 | [Table](../../../fx/src/main/java/de/neitzel/fx/view/Table.java#L356) | [SelectARowTest](../../../fx/src/test/java/de/neitzel/fx/view/SelectARowTest.java#L73-L92) | This describes Table. DataGrid has an explicit key-based selection policy. |
| FX-12 | [DockSnapshotGeometry](../../../fx/src/main/java/de/neitzel/fx/docking/DockSnapshotGeometry.java#L15) | [Snapshot validation](../../../fx/src/test/java/de/neitzel/fx/docking/DockSnapshotGeometryTest.java) and [OpenJML](../../../scripts/check-fx-openjml.py) | The proof covers stored dimensions. JavaFX restore behavior uses the existing runtime checks. |

### Verify stored docking dimensions

From the repository root on Linux x86_64, run the two source proofs and
the zero and infinity counterexamples with OpenJML 21.0.30.

```bash
python3 scripts/check-fx-openjml.py /path/to/openjml
```

The checker selects the SMT FloatingPoint theory for Java `double`. It
proves that both signed zeros, NaN and infinities are outside the accepted
range. The root predicate also accepts the default sentinel `-1`. The
JDK 25 snapshot tests check the calls from the validator. Stage placement,
monitor behavior and restore lifecycle use separate JavaFX tests.

## Further reading

[Module guide](usage.md) · [Architecture and lifetime](architecture.md) · [Local DataGrid and request coordination](data-grid.md) · [Docking](docking.md) · [Controls in FXML](fxml-controls.md) · [Saved HTML viewer](html-viewer.md) · [Message catalogs for Java and FXML](i18n.md) · [Tray lifecycle](tray-support.md)

## Detailed guides

- [DataGrid layout, grouping and saved application setups](data-grid-layout.md)
- [Accessible names and translated docking actions](docking/accessibility.md)
- [Asynchronous tab and floating-window close](docking/close.md)
- [Moving tabs within and between windows](docking/drag.md)
- [Floating editors](docking/floating.md)
- [Collapsible tab groups](docking/groups.md)
- [Overlay and pinned tool groups](docking/overlays.md)
- [Quit, save and replace a docking workspace](docking/shutdown.md)
- [Application-owned layout snapshots](docking/snapshots.md)
- [Split groups and predefined destinations](docking/splits.md)
- [Reference docking workspace](docking/workspace.md)
- [Bounded integer inputs](integer-spinners.md)
- [Saved DataGrid setups](saved-setups.md)
