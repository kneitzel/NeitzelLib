# Managed Views and desktop controls

[Handbook](../README.md) · [Integration paths](../integration.md) · [Packages](../packages.md#fx) · [Build and diagnosis](../operations.md)

**`de.neitzel.lib:fx`** · [Module POM](../../fx/pom.xml)

Use the JavaFX controls independently or load a managed FXML View of an existing JavaBean. A Model owns domain state. The ViewModel exposes observable Attributes. A View owns its bindings, controls and controller.

## Integration
<!-- doc: id=fx.use kind=task audience=developer -->
<!-- relates: FX-01 FX-02 FX-03 FX-04 FX-05 FX-06 FX-07 FX-08 FX-09 FX-10 FX-11 -->

1. Start with the [runnable form](../../fx/docs/quick-start.md). Create a `ViewModelContext` on the FX thread and load each View through `ViewLoader.loadWithDependencies`. Pass the same Model and context when two windows should edit the same values.
2. Update the observable ViewModel property when code must refresh controls. A plain JavaBean setter alone produces no change notification. Use one-way binding for computed display text and two-way binding for editable values.
3. Choose `Table` for Component rows over an owned collection. Choose `DataGrid` for explicit filters, paging and stable keys. Configure persistence before the first load. Avoid writing defaults over an unreadable saved setup.
4. For docking, attach a manager to a stage and pane. Give each editor a stable identifier and a close policy. Restore a snapshot into a fresh manager before showing it. Dispose each View as its editor closes and close the shared context after the final owner.

## Functional specification

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| FX-01 | Open the same Model twice in one context and close one View. | Both Views share the ViewModel and the remaining View keeps working. |
| FX-02 | A later binding fails during loading. | The loader detaches earlier bindings and releases the controller. |
| FX-03 | Cancel while a worker is still running. | The command retains its running slot until the worker exits. |
| FX-04 | Restore a nested layout before displaying its new manager. | The restored workspace includes the expected group selection and overlay mode. |
| FX-05 | Attach a grid to an unreadable startup setup. | No query or automatic replacement occurs before an explicit successful reset. |
| FX-06 | Open a saved document with external images, grant access and reopen. | Permission is local to the individual view and the reopened document starts offline. |
| FX-07 | A pending guard resolves after the grid closes. | The late result cannot republish into the closed grid. |
| FX-08 | Float and return an editor with the keyboard on a live desktop. | Typing continues at the original caret. |
| FX-09 | Select a missing theme while multiple scenes use an existing theme. | The selected theme and the managed scene styles survive the failed selection. |
| FX-10 | Preparing new result rows fails before publication. | The old selection survives and the staged rows are released. |
| FX-11 | Click the blank area or remove the selected row. | The Table clears its selected element. |

## Implementation
<!-- doc: id=fx.structure kind=implementation audience=developer -->
<!-- relates: FX-01 FX-02 FX-03 FX-04 FX-05 FX-06 FX-07 FX-08 FX-09 FX-10 FX-11 -->

`LoadedView.close` releases the individual binding scope. The context owns the shared ViewModels and any remaining managed Views. The [injection bridge](fx-injection.md) is optional. `AsyncCommand` tracks in-flight work while the application supplies the executor. `DockingManager` manages placement and close requests separately from application documents.

`DataGrid` delegates requests to the [neutral coordinator](data-grid.md). A [persistence service](gson.md) can outlive a detached control. `HtmlViewer` prepares local pages and exposes an explicit image-loading action. Treat a change of document as a fresh decision about external images.

The [Table result model](../../fx/docs/table-results.md) stages rows before publishing a replacement. A [theme manager](../../fx/docs/themes.md) registers scenes and changes its own styles without taking over application styles. Review [standalone bars](../../fx/docs/bars.md), [generated ViewModels](../../fx/docs/generated-viewmodels.md) and [custom filter editors](../../fx/docs/filter-editors.md) when adding optional controls.

Direct library dependencies · [data-grid](data-grid.md) · [core](core.md)

## Operations
<!-- doc: id=fx.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: FX-01 FX-02 FX-03 FX-04 FX-05 FX-06 FX-07 FX-08 FX-09 FX-10 FX-11 -->

When edits do not propagate, compare Model identity, context identity, converter errors and binding direction in that order. When a layout fails to restore, retain the input, inspect the restore result and test an empty manager with the same resolver. For unreadable preferences, make a backup before explicitly resetting. Native pointer, focus and tray behavior require an interactive platform run.

Run `./mvnw -pl fx -am test` from the repository root. Inspect [the run conditions](../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=fx.check kind=reference audience=developer -->
<!-- relates: FX-01 FX-02 FX-03 FX-04 FX-05 FX-06 FX-07 FX-08 FX-09 FX-10 FX-11 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| FX-01 | [LoadedView](../../fx/src/main/java/de/neitzel/fx/view/LoadedView.java#L35) | [ManagedViewTest](../../fx/src/test/java/de/neitzel/fx/view/ManagedViewTest.java#L45-L84) | A different context isolates its own ViewModel. |
| FX-02 | [ViewLoader](../../fx/src/main/java/de/neitzel/fx/view/ViewLoader.java#L32) | [ManagedViewTest](../../fx/src/test/java/de/neitzel/fx/view/ManagedViewTest.java#L92-L112) | Check the original binding diagnostic. |
| FX-03 | [AsyncCommand](../../fx/src/main/java/de/neitzel/fx/view/AsyncCommand.java#L141) | [AsyncCommandTest](../../fx/src/test/java/de/neitzel/fx/view/AsyncCommandTest.java#L153-L199) | Caller owns executor shutdown. |
| FX-04 | [DockingManager](../../fx/src/main/java/de/neitzel/fx/docking/DockingManager.java#L1219) | [RestoreDockingLayoutTest](../../fx/src/test/java/de/neitzel/fx/view/RestoreDockingLayoutTest.java#L35-L90) | Test monitor changes separately. |
| FX-05 | [GridPersistenceAttachment](../../fx/src/main/java/de/neitzel/fx/view/GridPersistenceAttachment.java#L127) | [GridPersistenceAttachmentTest](../../fx/src/test/java/de/neitzel/fx/view/GridPersistenceAttachmentTest.java#L171-L201) | Preserve corrupt input for inspection. |
| FX-06 | [HtmlViewer](../../fx/src/main/java/de/neitzel/fx/control/HtmlViewer.java#L241) | [HtmlViewerTest](../../fx/src/test/java/de/neitzel/fx/control/HtmlViewerTest.java#L278-L359) | The test observes a loopback server. |
| FX-07 | [DataGrid](../../fx/src/main/java/de/neitzel/fx/view/DataGrid.java#L1947) | [DataGridTest](../../fx/src/test/java/de/neitzel/fx/view/DataGridTest.java#L270-L287) | The external executor may still have work. |
| FX-08 | [DockingManager](../../fx/src/main/java/de/neitzel/fx/docking/DockingManager.java#L645) | [NativeKeyboardDockingTest](../../fx/src/test/java/de/neitzel/fx/view/NativeKeyboardDockingTest.java#L50-L88) (8c1a893, Ubuntu 26.04 ARM64, Temurin 25.0.5.1+2, Xvfb with Openbox, JavaFX 27.0.1.1) · All three keyboard repetitions moved Notes between windows and accepted immediate typing at the retained selection. The editor showed ab1ef and then ab12ef and remained active. | The check covers an isolated X11 desktop. Other desktop environments need separate qualification. |
| FX-09 | [ThemeManager](../../fx/src/main/java/de/neitzel/fx/theme/ThemeManager.java#L154) | [ThemeManagerTest](../../fx/src/test/java/de/neitzel/fx/view/ThemeManagerTest.java#L121-L153) | Also covers detected partial installation. |
| FX-10 | [TableResults](../../fx/src/main/java/de/neitzel/fx/view/TableResults.java#L578) | [TableResultsTest](../../fx/src/test/java/de/neitzel/fx/view/TableResultsTest.java#L131-L157) | The application must still handle row disposal diagnostics. |
| FX-11 | [Table](../../fx/src/main/java/de/neitzel/fx/view/Table.java#L356) | [SelectARowTest](../../fx/src/test/java/de/neitzel/fx/view/SelectARowTest.java#L71-L90) | This describes Table. DataGrid has an explicit key-based selection policy. |

## Further reading

[Module guide](../../fx/README.md) · [Architecture and lifetime](../../fx/docs/architecture.md) · [Local DataGrid and request coordination](../../fx/docs/data-grid.md) · [Docking](../../fx/docs/docking.md) · [Controls in FXML](../../fx/docs/fxml-controls.md) · [Saved HTML viewer](../../fx/docs/html-viewer.md) · [Message catalogs for Java and FXML](../../fx/docs/i18n.md) · [Tray lifecycle](../../fx/docs/tray-support.md)
