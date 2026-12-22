# Packages and source navigation

[Handbook](README.md) · [Integration recipes](integration.md) · [Build, verification and diagnosis](operations.md)

Start with the task and open the package name for its own API notes.
Expand a module to find individual source files, including implementation
details. File names here do not imply public API status. Test entry points
are linked from the corresponding module’s verification table.

[core](#core) · [encryption](#encryption) · [injection](#injection) · [data-grid](#data-grid) · [data-grid-jdbc](#data-grid-jdbc) · [fx](#fx) · [fx-test](#fx-test) · [fx-injection](#fx-injection) · [fx-example](#fx-example) · [gson](#gson) · [net](#net) · [rdp](#rdp) · [rdp-h264](#rdp-h264) · [fx-rdp](#fx-rdp) · [chess](#chess) · [chessfx](#chessfx) · [log4j](#log4j) · [quarkus](#quarkus)

## core

[Module guide](modules/core/README.md) · [Behavior checks](modules/core/README.md#verification-by-rule)

| Package | Where to look | Files |
| --- | --- | --- |
| [`de.neitzel.core.commandline`](../core/src/main/java/de/neitzel/core/commandline/package-info.java) | Parse application-defined options and advance the argument cursor. | 3 |
| [`de.neitzel.core.config`](../core/src/main/java/de/neitzel/core/config/package-info.java) | Resolve user directories and load typed preferences. | 2 |
| [`de.neitzel.core.desktop`](../core/src/main/java/de/neitzel/core/desktop/package-info.java) | Observe foreground focus and inventory with platform-specific limits. | 5 |
| [`de.neitzel.core.image`](../core/src/main/java/de/neitzel/core/image/package-info.java) | Scale and composite raster previews. | 1 |
| [`de.neitzel.core.io`](../core/src/main/java/de/neitzel/core/io/package-info.java) | Read and convert text, locate files and own temporary directories. | 5 |
| [`de.neitzel.core.sound`](../core/src/main/java/de/neitzel/core/sound/package-info.java) | Map notes to frequencies and synthesize tones. | 2 |
| [`de.neitzel.core.sql`](../core/src/main/java/de/neitzel/core/sql/package-info.java) | Bind JDBC parameters, consume results and trim text values. | 2 |
| [`de.neitzel.core.util`](../core/src/main/java/de/neitzel/core/util/package-info.java) | Find string, enum, array, translation, timing and XML utilities. | 6 |

<details>
<summary>Source files in core</summary>

**de.neitzel.core.commandline** · [ArgumentProvider](../core/src/main/java/de/neitzel/core/commandline/ArgumentProvider.java) · [Parameter](../core/src/main/java/de/neitzel/core/commandline/Parameter.java) · [Parser](../core/src/main/java/de/neitzel/core/commandline/Parser.java)

**de.neitzel.core.config** · [ApplicationDirectories](../core/src/main/java/de/neitzel/core/config/ApplicationDirectories.java) · [Configuration](../core/src/main/java/de/neitzel/core/config/Configuration.java)

**de.neitzel.core.desktop** · [BoundedForegroundDetector](../core/src/main/java/de/neitzel/core/desktop/BoundedForegroundDetector.java) · [ForegroundDetector](../core/src/main/java/de/neitzel/core/desktop/ForegroundDetector.java) · [MacForegroundDetector](../core/src/main/java/de/neitzel/core/desktop/MacForegroundDetector.java) · [WindowsForegroundDetector](../core/src/main/java/de/neitzel/core/desktop/WindowsForegroundDetector.java) · [X11ForegroundDetector](../core/src/main/java/de/neitzel/core/desktop/X11ForegroundDetector.java)

**de.neitzel.core.image** · [ImageScaler](../core/src/main/java/de/neitzel/core/image/ImageScaler.java)

**de.neitzel.core.io** · [ConvertedEncodingFileReader](../core/src/main/java/de/neitzel/core/io/ConvertedEncodingFileReader.java) · [FileUtils](../core/src/main/java/de/neitzel/core/io/FileUtils.java) · [ISO8859EncodingFileReader](../core/src/main/java/de/neitzel/core/io/ISO8859EncodingFileReader.java) · [StringEncoder](../core/src/main/java/de/neitzel/core/io/StringEncoder.java) · [TempDirectory](../core/src/main/java/de/neitzel/core/io/TempDirectory.java)

**de.neitzel.core.sound** · [ToneGenerator](../core/src/main/java/de/neitzel/core/sound/ToneGenerator.java) · [ToneTable](../core/src/main/java/de/neitzel/core/sound/ToneTable.java)

**de.neitzel.core.sql** · [Query](../core/src/main/java/de/neitzel/core/sql/Query.java) · [TrimmingResultSet](../core/src/main/java/de/neitzel/core/sql/TrimmingResultSet.java)

**de.neitzel.core.util** · [ArrayUtils](../core/src/main/java/de/neitzel/core/util/ArrayUtils.java) · [EnumUtil](../core/src/main/java/de/neitzel/core/util/EnumUtil.java) · [RegionalizationMessage](../core/src/main/java/de/neitzel/core/util/RegionalizationMessage.java) · [StopWatch](../core/src/main/java/de/neitzel/core/util/StopWatch.java) · [Strings](../core/src/main/java/de/neitzel/core/util/Strings.java) · [XmlUtils](../core/src/main/java/de/neitzel/core/util/XmlUtils.java)

</details>

## encryption

[Module guide](modules/encryption/README.md) · [Behavior checks](modules/encryption/README.md#verification-by-rule)

| Package | Where to look | Files |
| --- | --- | --- |
| [`de.neitzel.encryption`](../encryption/src/main/java/de/neitzel/encryption/package-info.java) | Experiment with the wrapper’s domain and alphabet settings. | 4 |

<details>
<summary>Source files in encryption</summary>

**de.neitzel.encryption** · [BaseAlphabet](../encryption/src/main/java/de/neitzel/encryption/BaseAlphabet.java) · [FF1Encryption](../encryption/src/main/java/de/neitzel/encryption/FF1Encryption.java) · [MainAlphabet](../encryption/src/main/java/de/neitzel/encryption/MainAlphabet.java) · [MainDomain](../encryption/src/main/java/de/neitzel/encryption/MainDomain.java)

</details>

## injection

[Module guide](modules/injection/README.md) · [Behavior checks](modules/injection/README.md#verification-by-rule)

| Package | Where to look | Files |
| --- | --- | --- |
| [`de.neitzel.injection.annotation`](../injection/src/main/java/de/neitzel/injection/annotation/package-info.java) | Mark configuration for the scanner. | 1 |
| [`de.neitzel.injection`](../injection/src/main/java/de/neitzel/injection/package-info.java) | Scan packages or load an index and create an object graph. | 7 |

<details>
<summary>Source files in injection</summary>

**de.neitzel.injection.annotation** · [Config](../injection/src/main/java/de/neitzel/injection/annotation/Config.java)

**de.neitzel.injection** · [ApplicationContext](../injection/src/main/java/de/neitzel/injection/ApplicationContext.java) · [ComponentData](../injection/src/main/java/de/neitzel/injection/ComponentData.java) · [ComponentIndex](../injection/src/main/java/de/neitzel/injection/ComponentIndex.java) · [ComponentIndexGenerator](../injection/src/main/java/de/neitzel/injection/ComponentIndexGenerator.java) · [ComponentScanner](../injection/src/main/java/de/neitzel/injection/ComponentScanner.java) · [MissingComponentException](../injection/src/main/java/de/neitzel/injection/MissingComponentException.java) · [Scope](../injection/src/main/java/de/neitzel/injection/Scope.java)

</details>

## data-grid

[Module guide](modules/data-grid/README.md) · [Behavior checks](modules/data-grid/README.md#verification-by-rule)

| Package | Where to look | Files |
| --- | --- | --- |
| [`de.neitzel.grid`](../data-grid/src/main/java/de/neitzel/grid/package-info.java) | Map scalar values, execute local queries, coordinate publication and model saved setups. | 31 |

<details>
<summary>Source files in data-grid</summary>

**de.neitzel.grid** · [AllRowsConfirmationRequired](../data-grid/src/main/java/de/neitzel/grid/AllRowsConfirmationRequired.java) · [Checks](../data-grid/src/main/java/de/neitzel/grid/Checks.java) · [ColumnWidth](../data-grid/src/main/java/de/neitzel/grid/ColumnWidth.java) · [FilterCandidates](../data-grid/src/main/java/de/neitzel/grid/FilterCandidates.java) · [FilterCapabilities](../data-grid/src/main/java/de/neitzel/grid/FilterCapabilities.java) · [FilterCondition](../data-grid/src/main/java/de/neitzel/grid/FilterCondition.java) · [FilterValue](../data-grid/src/main/java/de/neitzel/grid/FilterValue.java) · [GridApplicationConfiguration](../data-grid/src/main/java/de/neitzel/grid/GridApplicationConfiguration.java) · [GridCoordinator](../data-grid/src/main/java/de/neitzel/grid/GridCoordinator.java) · [GridDefinition](../data-grid/src/main/java/de/neitzel/grid/GridDefinition.java) · [GridQuery](../data-grid/src/main/java/de/neitzel/grid/GridQuery.java) · [GridRow](../data-grid/src/main/java/de/neitzel/grid/GridRow.java) · [GridSetup](../data-grid/src/main/java/de/neitzel/grid/GridSetup.java) · [GridSetupStore](../data-grid/src/main/java/de/neitzel/grid/GridSetupStore.java) · [GridSource](../data-grid/src/main/java/de/neitzel/grid/GridSource.java) · [GroupColumn](../data-grid/src/main/java/de/neitzel/grid/GroupColumn.java) · [GroupExpansion](../data-grid/src/main/java/de/neitzel/grid/GroupExpansion.java) · [GroupPath](../data-grid/src/main/java/de/neitzel/grid/GroupPath.java) · [GroupProjection](../data-grid/src/main/java/de/neitzel/grid/GroupProjection.java) · [GroupingSetup](../data-grid/src/main/java/de/neitzel/grid/GroupingSetup.java) · [MemoryColumn](../data-grid/src/main/java/de/neitzel/grid/MemoryColumn.java) · [MemoryGridSource](../data-grid/src/main/java/de/neitzel/grid/MemoryGridSource.java) · [MissingFilter](../data-grid/src/main/java/de/neitzel/grid/MissingFilter.java) · [NumericFilter](../data-grid/src/main/java/de/neitzel/grid/NumericFilter.java) · [PageRequest](../data-grid/src/main/java/de/neitzel/grid/PageRequest.java) · [PageResult](../data-grid/src/main/java/de/neitzel/grid/PageResult.java) · [QueryOptions](../data-grid/src/main/java/de/neitzel/grid/QueryOptions.java) · [SortKey](../data-grid/src/main/java/de/neitzel/grid/SortKey.java) · [SourceCapabilities](../data-grid/src/main/java/de/neitzel/grid/SourceCapabilities.java) · [TextFilter](../data-grid/src/main/java/de/neitzel/grid/TextFilter.java) · [ValueFilter](../data-grid/src/main/java/de/neitzel/grid/ValueFilter.java)

</details>

## data-grid-jdbc

[Module guide](modules/data-grid-jdbc/README.md) · [Behavior checks](modules/data-grid-jdbc/README.md#verification-by-rule)

| Package | Where to look | Files |
| --- | --- | --- |
| [`de.neitzel.grid.jdbc`](../data-grid-jdbc/src/main/java/de/neitzel/grid/jdbc/package-info.java) | Map approved columns to bound H2 queries. | 3 |

<details>
<summary>Source files in data-grid-jdbc</summary>

**de.neitzel.grid.jdbc** · [JdbcColumn](../data-grid-jdbc/src/main/java/de/neitzel/grid/jdbc/JdbcColumn.java) · [JdbcDialect](../data-grid-jdbc/src/main/java/de/neitzel/grid/jdbc/JdbcDialect.java) · [JdbcGridSource](../data-grid-jdbc/src/main/java/de/neitzel/grid/jdbc/JdbcGridSource.java)

</details>

## fx

[Module guide](modules/fx/README.md) · [Behavior checks](modules/fx/README.md#verification-by-rule)

| Package | Where to look | Files |
| --- | --- | --- |
| [`de.neitzel.fx.control`](../fx/src/main/java/de/neitzel/fx/control/package-info.java) | Use individual controls, including offline HTML presentation. | 12 |
| [`de.neitzel.fx.docking`](../fx/src/main/java/de/neitzel/fx/docking/package-info.java) | Manage placement, gestures, floating windows, layout recovery and shutdown. | 56 |
| [`de.neitzel.fx.grid.filter`](../fx/src/main/java/de/neitzel/fx/grid/filter/package-info.java) | Create filter editors, obtain candidate lists and validate a pending filter. | 7 |
| [`de.neitzel.fx.i18n`](../fx/src/main/java/de/neitzel/fx/i18n/package-info.java) | Choose message catalogs and follow locale changes. | 3 |
| [`de.neitzel.fx.theme`](../fx/src/main/java/de/neitzel/fx/theme/package-info.java) | Register scenes and coordinate stylesheet changes. | 2 |
| [`de.neitzel.fx.tray`](../fx/src/main/java/de/neitzel/fx/tray/package-info.java) | Keep windows and platform quit handling aligned with the tray. | 2 |
| [`de.neitzel.fx.view`](../fx/src/main/java/de/neitzel/fx/view/package-info.java) | Load managed FXML, bind Attributes and implement Tables and DataGrids. | 55 |

<details>
<summary>Source files in fx</summary>

**de.neitzel.fx.control** · [ActionIcon](../fx/src/main/java/de/neitzel/fx/control/ActionIcon.java) · [AutoCompleteTextField](../fx/src/main/java/de/neitzel/fx/control/AutoCompleteTextField.java) · [EmbeddedImages](../fx/src/main/java/de/neitzel/fx/control/EmbeddedImages.java) · [HtmlDocument](../fx/src/main/java/de/neitzel/fx/control/HtmlDocument.java) · [HtmlPresentation](../fx/src/main/java/de/neitzel/fx/control/HtmlPresentation.java) · [HtmlViewer](../fx/src/main/java/de/neitzel/fx/control/HtmlViewer.java) · [IntegerSpinners](../fx/src/main/java/de/neitzel/fx/control/IntegerSpinners.java) · [NonNegativeIntegerSpinner](../fx/src/main/java/de/neitzel/fx/control/NonNegativeIntegerSpinner.java) · [PlatformMenuBar](../fx/src/main/java/de/neitzel/fx/control/PlatformMenuBar.java) · [StatusBar](../fx/src/main/java/de/neitzel/fx/control/StatusBar.java) · [TagChip](../fx/src/main/java/de/neitzel/fx/control/TagChip.java) · [ToolBarPane](../fx/src/main/java/de/neitzel/fx/control/ToolBarPane.java)

**de.neitzel.fx.docking** · [ActionResult](../fx/src/main/java/de/neitzel/fx/docking/ActionResult.java) · [CloseCheck](../fx/src/main/java/de/neitzel/fx/docking/CloseCheck.java) · [CloseConsent](../fx/src/main/java/de/neitzel/fx/docking/CloseConsent.java) · [CloseRequest](../fx/src/main/java/de/neitzel/fx/docking/CloseRequest.java) · [CloseResult](../fx/src/main/java/de/neitzel/fx/docking/CloseResult.java) · [CloseScope](../fx/src/main/java/de/neitzel/fx/docking/CloseScope.java) · [DockAreaId](../fx/src/main/java/de/neitzel/fx/docking/DockAreaId.java) · [DockCandidatePlacement](../fx/src/main/java/de/neitzel/fx/docking/DockCandidatePlacement.java) · [DockCloseCoordinator](../fx/src/main/java/de/neitzel/fx/docking/DockCloseCoordinator.java) · [DockDragController](../fx/src/main/java/de/neitzel/fx/docking/DockDragController.java) · [DockEdgeRegion](../fx/src/main/java/de/neitzel/fx/docking/DockEdgeRegion.java) · [DockFailure](../fx/src/main/java/de/neitzel/fx/docking/DockFailure.java) · [DockGroupChanges](../fx/src/main/java/de/neitzel/fx/docking/DockGroupChanges.java) · [DockGroupDefinition](../fx/src/main/java/de/neitzel/fx/docking/DockGroupDefinition.java) · [DockGroupId](../fx/src/main/java/de/neitzel/fx/docking/DockGroupId.java) · [DockGroupMode](../fx/src/main/java/de/neitzel/fx/docking/DockGroupMode.java) · [DockGroupPane](../fx/src/main/java/de/neitzel/fx/docking/DockGroupPane.java) · [DockGroupSurface](../fx/src/main/java/de/neitzel/fx/docking/DockGroupSurface.java) · [DockLayout](../fx/src/main/java/de/neitzel/fx/docking/DockLayout.java) · [DockLayoutCandidate](../fx/src/main/java/de/neitzel/fx/docking/DockLayoutCandidate.java) · [DockLayoutNode](../fx/src/main/java/de/neitzel/fx/docking/DockLayoutNode.java) · [DockLayoutTree](../fx/src/main/java/de/neitzel/fx/docking/DockLayoutTree.java) · [DockLayoutView](../fx/src/main/java/de/neitzel/fx/docking/DockLayoutView.java) · [DockMessages](../fx/src/main/java/de/neitzel/fx/docking/DockMessages.java) · [DockOverlayLayer](../fx/src/main/java/de/neitzel/fx/docking/DockOverlayLayer.java) · [DockPane](../fx/src/main/java/de/neitzel/fx/docking/DockPane.java) · [DockResetPlan](../fx/src/main/java/de/neitzel/fx/docking/DockResetPlan.java) · [DockRestorePreparation](../fx/src/main/java/de/neitzel/fx/docking/DockRestorePreparation.java) · [DockSnapshotValidation](../fx/src/main/java/de/neitzel/fx/docking/DockSnapshotValidation.java) · [DockSplitDefinition](../fx/src/main/java/de/neitzel/fx/docking/DockSplitDefinition.java) · [DockSplitPane](../fx/src/main/java/de/neitzel/fx/docking/DockSplitPane.java) · [DockStyles](../fx/src/main/java/de/neitzel/fx/docking/DockStyles.java) · [DockTabPresentation](../fx/src/main/java/de/neitzel/fx/docking/DockTabPresentation.java) · [DockTarget](../fx/src/main/java/de/neitzel/fx/docking/DockTarget.java) · [DockWindowBounds](../fx/src/main/java/de/neitzel/fx/docking/DockWindowBounds.java) · [DockWindowGeometry](../fx/src/main/java/de/neitzel/fx/docking/DockWindowGeometry.java) · [DockWindowId](../fx/src/main/java/de/neitzel/fx/docking/DockWindowId.java) · [Dockable](../fx/src/main/java/de/neitzel/fx/docking/Dockable.java) · [DockableId](../fx/src/main/java/de/neitzel/fx/docking/DockableId.java) · [DockableResolution](../fx/src/main/java/de/neitzel/fx/docking/DockableResolution.java) · [DockableResolver](../fx/src/main/java/de/neitzel/fx/docking/DockableResolver.java) · [DockingManager](../fx/src/main/java/de/neitzel/fx/docking/DockingManager.java) · [DockingOptions](../fx/src/main/java/de/neitzel/fx/docking/DockingOptions.java) · [FloatingWindowConfiguration](../fx/src/main/java/de/neitzel/fx/docking/FloatingWindowConfiguration.java) · [LayoutSnapshot](../fx/src/main/java/de/neitzel/fx/docking/LayoutSnapshot.java) · [MainWindowCloseMode](../fx/src/main/java/de/neitzel/fx/docking/MainWindowCloseMode.java) · [MoveCheck](../fx/src/main/java/de/neitzel/fx/docking/MoveCheck.java) · [NativeMouseButtons](../fx/src/main/java/de/neitzel/fx/docking/NativeMouseButtons.java) · [PlacementRule](../fx/src/main/java/de/neitzel/fx/docking/PlacementRule.java) · [ResolvedDockTarget](../fx/src/main/java/de/neitzel/fx/docking/ResolvedDockTarget.java) · [RestoreResult](../fx/src/main/java/de/neitzel/fx/docking/RestoreResult.java) · [ShutdownDecision](../fx/src/main/java/de/neitzel/fx/docking/ShutdownDecision.java) · [ShutdownReason](../fx/src/main/java/de/neitzel/fx/docking/ShutdownReason.java) · [ShutdownRequest](../fx/src/main/java/de/neitzel/fx/docking/ShutdownRequest.java) · [SplitDirections](../fx/src/main/java/de/neitzel/fx/docking/SplitDirections.java) · [TabPosition](../fx/src/main/java/de/neitzel/fx/docking/TabPosition.java)

**de.neitzel.fx.grid.filter** · [BuiltInFilterEditor](../fx/src/main/java/de/neitzel/fx/grid/filter/BuiltInFilterEditor.java) · [DataGridMessages](../fx/src/main/java/de/neitzel/fx/grid/filter/DataGridMessages.java) · [FilterColumn](../fx/src/main/java/de/neitzel/fx/grid/filter/FilterColumn.java) · [FilterEditor](../fx/src/main/java/de/neitzel/fx/grid/filter/FilterEditor.java) · [FilterEditorContext](../fx/src/main/java/de/neitzel/fx/grid/filter/FilterEditorContext.java) · [FilterEditors](../fx/src/main/java/de/neitzel/fx/grid/filter/FilterEditors.java) · [FilterPopup](../fx/src/main/java/de/neitzel/fx/grid/filter/FilterPopup.java)

**de.neitzel.fx.i18n** · [LanguageMenu](../fx/src/main/java/de/neitzel/fx/i18n/LanguageMenu.java) · [Localizer](../fx/src/main/java/de/neitzel/fx/i18n/Localizer.java) · [Messages](../fx/src/main/java/de/neitzel/fx/i18n/Messages.java)

**de.neitzel.fx.theme** · [Theme](../fx/src/main/java/de/neitzel/fx/theme/Theme.java) · [ThemeManager](../fx/src/main/java/de/neitzel/fx/theme/ThemeManager.java)

**de.neitzel.fx.tray** · [MacApplicationQuit](../fx/src/main/java/de/neitzel/fx/tray/MacApplicationQuit.java) · [TraySupport](../fx/src/main/java/de/neitzel/fx/tray/TraySupport.java)

**de.neitzel.fx.view** · [AsyncCommand](../fx/src/main/java/de/neitzel/fx/view/AsyncCommand.java) · [Attributes](../fx/src/main/java/de/neitzel/fx/view/Attributes.java) · [BindingList](../fx/src/main/java/de/neitzel/fx/view/BindingList.java) · [ChildMessageMirror](../fx/src/main/java/de/neitzel/fx/view/ChildMessageMirror.java) · [Column](../fx/src/main/java/de/neitzel/fx/view/Column.java) · [Command](../fx/src/main/java/de/neitzel/fx/view/Command.java) · [CommandBinding](../fx/src/main/java/de/neitzel/fx/view/CommandBinding.java) · [CommandBindingApplier](../fx/src/main/java/de/neitzel/fx/view/CommandBindingApplier.java) · [CommandBindings](../fx/src/main/java/de/neitzel/fx/view/CommandBindings.java) · [Components](../fx/src/main/java/de/neitzel/fx/view/Components.java) · [ComputedBinding](../fx/src/main/java/de/neitzel/fx/view/ComputedBinding.java) · [ComputedBindingApplier](../fx/src/main/java/de/neitzel/fx/view/ComputedBindingApplier.java) · [Converter](../fx/src/main/java/de/neitzel/fx/view/Converter.java) · [DataGrid](../fx/src/main/java/de/neitzel/fx/view/DataGrid.java) · [DataGridColumn](../fx/src/main/java/de/neitzel/fx/view/DataGridColumn.java) · [DataGridDeclaration](../fx/src/main/java/de/neitzel/fx/view/DataGridDeclaration.java) · [DataGridSelection](../fx/src/main/java/de/neitzel/fx/view/DataGridSelection.java) · [DirectBinding](../fx/src/main/java/de/neitzel/fx/view/DirectBinding.java) · [DirectBindingApplier](../fx/src/main/java/de/neitzel/fx/view/DirectBindingApplier.java) · [FxmlControllers](../fx/src/main/java/de/neitzel/fx/view/FxmlControllers.java) · [FxmlHandlers](../fx/src/main/java/de/neitzel/fx/view/FxmlHandlers.java) · [GridColumnSettings](../fx/src/main/java/de/neitzel/fx/view/GridColumnSettings.java) · [GridPersistenceAttachment](../fx/src/main/java/de/neitzel/fx/view/GridPersistenceAttachment.java) · [GridSelection](../fx/src/main/java/de/neitzel/fx/view/GridSelection.java) · [HasViewModel](../fx/src/main/java/de/neitzel/fx/view/HasViewModel.java) · [LoadSession](../fx/src/main/java/de/neitzel/fx/view/LoadSession.java) · [LoadedView](../fx/src/main/java/de/neitzel/fx/view/LoadedView.java) · [Message](../fx/src/main/java/de/neitzel/fx/view/Message.java) · [MessageListener](../fx/src/main/java/de/neitzel/fx/view/MessageListener.java) · [MessagePopup](../fx/src/main/java/de/neitzel/fx/view/MessagePopup.java) · [NamedProperties](../fx/src/main/java/de/neitzel/fx/view/NamedProperties.java) · [Repeat](../fx/src/main/java/de/neitzel/fx/view/Repeat.java) · [RepeatApplier](../fx/src/main/java/de/neitzel/fx/view/RepeatApplier.java) · [ResultColumn](../fx/src/main/java/de/neitzel/fx/view/ResultColumn.java) · [ResultColumnSeparators](../fx/src/main/java/de/neitzel/fx/view/ResultColumnSeparators.java) · [ResultHeaderGestures](../fx/src/main/java/de/neitzel/fx/view/ResultHeaderGestures.java) · [ResultRow](../fx/src/main/java/de/neitzel/fx/view/ResultRow.java) · [ResultScrollAlignment](../fx/src/main/java/de/neitzel/fx/view/ResultScrollAlignment.java) · [RowSelectionMode](../fx/src/main/java/de/neitzel/fx/view/RowSelectionMode.java) · [SuppliedController](../fx/src/main/java/de/neitzel/fx/view/SuppliedController.java) · [Table](../fx/src/main/java/de/neitzel/fx/view/Table.java) · [TableResults](../fx/src/main/java/de/neitzel/fx/view/TableResults.java) · [ViewDependencies](../fx/src/main/java/de/neitzel/fx/view/ViewDependencies.java) · [ViewInstances](../fx/src/main/java/de/neitzel/fx/view/ViewInstances.java) · [ViewLifetime](../fx/src/main/java/de/neitzel/fx/view/ViewLifetime.java) · [ViewLoader](../fx/src/main/java/de/neitzel/fx/view/ViewLoader.java) · [ViewModel](../fx/src/main/java/de/neitzel/fx/view/ViewModel.java) · [ViewModelClass](../fx/src/main/java/de/neitzel/fx/view/ViewModelClass.java) · [ViewModelContext](../fx/src/main/java/de/neitzel/fx/view/ViewModelContext.java) · [ViewModelDefaults](../fx/src/main/java/de/neitzel/fx/view/ViewModelDefaults.java) · [ViewModelRegistration](../fx/src/main/java/de/neitzel/fx/view/ViewModelRegistration.java) · [ViewModelRegistrations](../fx/src/main/java/de/neitzel/fx/view/ViewModelRegistrations.java) · [ViewModelRegistry](../fx/src/main/java/de/neitzel/fx/view/ViewModelRegistry.java) · [ViewModels](../fx/src/main/java/de/neitzel/fx/view/ViewModels.java) · [ViewObject](../fx/src/main/java/de/neitzel/fx/view/ViewObject.java)

</details>

## fx-test

[Module guide](modules/fx-test/README.md) · [Behavior checks](modules/fx-test/README.md#verification-by-rule)

| Package | Where to look | Files |
| --- | --- | --- |
| [`de.neitzel.fx.test`](../fx-test/src/main/java/de/neitzel/fx/test/package-info.java) | Start the toolkit and own one test’s managed Views. | 3 |

<details>
<summary>Source files in fx-test</summary>

**de.neitzel.fx.test** · [FxExtension](../fx-test/src/main/java/de/neitzel/fx/test/FxExtension.java) · [FxFixture](../fx-test/src/main/java/de/neitzel/fx/test/FxFixture.java) · [FxTest](../fx-test/src/main/java/de/neitzel/fx/test/FxTest.java)

</details>

## fx-injection

[Module guide](modules/fx-injection/README.md) · [Behavior checks](modules/fx-injection/README.md#verification-by-rule)

| Package | Where to look | Files |
| --- | --- | --- |
| [`de.neitzel.fx.injection`](../fx-injection/src/main/java/de/neitzel/fx/injection/package-info.java) | Adapt the application service context for View loading. | 1 |

<details>
<summary>Source files in fx-injection</summary>

**de.neitzel.fx.injection** · [NeitzelViewDependencies](../fx-injection/src/main/java/de/neitzel/fx/injection/NeitzelViewDependencies.java)

</details>

## fx-example

[Module guide](modules/fx-example/README.md) · [Behavior checks](modules/fx-example/README.md#verification-by-rule)

| Package | Where to look | Files |
| --- | --- | --- |
| [`de.neitzel.fx.example.bars`](../fx-example/src/main/java/de/neitzel/fx/example/bars/package-info.java) | Open the standalone command bar example. | 2 |
| [`de.neitzel.fx.example.docking.mvvm`](../fx-example/src/main/java/de/neitzel/fx/example/docking/mvvm/package-info.java) | Follow a managed editor between groups and floating windows. | 4 |
| [`de.neitzel.fx.example.docking`](../fx-example/src/main/java/de/neitzel/fx/example/docking/package-info.java) | Run individual layout, focus, reset, close and shutdown demonstrations. | 20 |
| [`de.neitzel.fx.example.docking.workspace`](../fx-example/src/main/java/de/neitzel/fx/example/docking/workspace/package-info.java) | Edit documents and persist and reopen a complete workspace. | 8 |
| [`de.neitzel.fx.example.grid`](../fx-example/src/main/java/de/neitzel/fx/example/grid/package-info.java) | Switch between memory and database sources and rehearse saved setups. | 10 |
| [`de.neitzel.fx.example.model`](../fx-example/src/main/java/de/neitzel/fx/example/model/package-info.java) | Inspect the editable Person and its related objects. | 4 |
| [`de.neitzel.fx.example`](../fx-example/src/main/java/de/neitzel/fx/example/package-info.java) | Locate the desktop entry point and sample Model. | 2 |
| [`de.neitzel.fx.example.rdp`](../fx-example/src/main/java/de/neitzel/fx/example/rdp/package-info.java) | Explore connection setup, certificate decisions and port forwarding. | 4 |
| [`de.neitzel.fx.example.theme`](../fx-example/src/main/java/de/neitzel/fx/example/theme/package-info.java) | Compare control states under the available themes. | 3 |
| [`de.neitzel.fx.example.view`](../fx-example/src/main/java/de/neitzel/fx/example/view/package-info.java) | Connect controllers, converters, forms and rows. | 13 |

<details>
<summary>Source files in fx-example</summary>

**de.neitzel.fx.example.bars** · [BarsApp](../fx-example/src/main/java/de/neitzel/fx/example/bars/BarsApp.java) · [BarsMain](../fx-example/src/main/java/de/neitzel/fx/example/bars/BarsMain.java)

**de.neitzel.fx.example.docking.mvvm** · [MvvmDockingApp](../fx-example/src/main/java/de/neitzel/fx/example/docking/mvvm/MvvmDockingApp.java) · [MvvmDockingMain](../fx-example/src/main/java/de/neitzel/fx/example/docking/mvvm/MvvmDockingMain.java) · [MvvmDockingWorkspace](../fx-example/src/main/java/de/neitzel/fx/example/docking/mvvm/MvvmDockingWorkspace.java) · [MvvmEditor](../fx-example/src/main/java/de/neitzel/fx/example/docking/mvvm/MvvmEditor.java)

**de.neitzel.fx.example.docking** · [CloseDockingApp](../fx-example/src/main/java/de/neitzel/fx/example/docking/CloseDockingApp.java) · [CloseDockingMain](../fx-example/src/main/java/de/neitzel/fx/example/docking/CloseDockingMain.java) · [DockingApp](../fx-example/src/main/java/de/neitzel/fx/example/docking/DockingApp.java) · [DockingMain](../fx-example/src/main/java/de/neitzel/fx/example/docking/DockingMain.java) · [FloatingCloseDockingApp](../fx-example/src/main/java/de/neitzel/fx/example/docking/FloatingCloseDockingApp.java) · [FloatingCloseDockingMain](../fx-example/src/main/java/de/neitzel/fx/example/docking/FloatingCloseDockingMain.java) · [FloatingDockingApp](../fx-example/src/main/java/de/neitzel/fx/example/docking/FloatingDockingApp.java) · [FloatingDockingMain](../fx-example/src/main/java/de/neitzel/fx/example/docking/FloatingDockingMain.java) · [KeyboardThemeDockingApp](../fx-example/src/main/java/de/neitzel/fx/example/docking/KeyboardThemeDockingApp.java) · [KeyboardThemeDockingMain](../fx-example/src/main/java/de/neitzel/fx/example/docking/KeyboardThemeDockingMain.java) · [NativeDragDockingApp](../fx-example/src/main/java/de/neitzel/fx/example/docking/NativeDragDockingApp.java) · [NativeDragDockingMain](../fx-example/src/main/java/de/neitzel/fx/example/docking/NativeDragDockingMain.java) · [OverlayDockingApp](../fx-example/src/main/java/de/neitzel/fx/example/docking/OverlayDockingApp.java) · [OverlayDockingMain](../fx-example/src/main/java/de/neitzel/fx/example/docking/OverlayDockingMain.java) · [ResetDockingApp](../fx-example/src/main/java/de/neitzel/fx/example/docking/ResetDockingApp.java) · [ResetDockingMain](../fx-example/src/main/java/de/neitzel/fx/example/docking/ResetDockingMain.java) · [ShutdownDockingApp](../fx-example/src/main/java/de/neitzel/fx/example/docking/ShutdownDockingApp.java) · [ShutdownDockingMain](../fx-example/src/main/java/de/neitzel/fx/example/docking/ShutdownDockingMain.java) · [SnapshotDockingApp](../fx-example/src/main/java/de/neitzel/fx/example/docking/SnapshotDockingApp.java) · [SnapshotDockingMain](../fx-example/src/main/java/de/neitzel/fx/example/docking/SnapshotDockingMain.java)

**de.neitzel.fx.example.docking.workspace** · [ReferenceWorkspace](../fx-example/src/main/java/de/neitzel/fx/example/docking/workspace/ReferenceWorkspace.java) · [ReferenceWorkspaceApp](../fx-example/src/main/java/de/neitzel/fx/example/docking/workspace/ReferenceWorkspaceApp.java) · [ReferenceWorkspaceMain](../fx-example/src/main/java/de/neitzel/fx/example/docking/workspace/ReferenceWorkspaceMain.java) · [StoredWorkspace](../fx-example/src/main/java/de/neitzel/fx/example/docking/workspace/StoredWorkspace.java) · [WorkspaceEditor](../fx-example/src/main/java/de/neitzel/fx/example/docking/workspace/WorkspaceEditor.java) · [WorkspaceJson](../fx-example/src/main/java/de/neitzel/fx/example/docking/workspace/WorkspaceJson.java) · [WorkspaceStore](../fx-example/src/main/java/de/neitzel/fx/example/docking/workspace/WorkspaceStore.java) · [WorkspaceView](../fx-example/src/main/java/de/neitzel/fx/example/docking/workspace/WorkspaceView.java)

**de.neitzel.fx.example.grid** · [DemoResources](../fx-example/src/main/java/de/neitzel/fx/example/grid/DemoResources.java) · [DiagnosticSource](../fx-example/src/main/java/de/neitzel/fx/example/grid/DiagnosticSource.java) · [LocalNameLength](../fx-example/src/main/java/de/neitzel/fx/example/grid/LocalNameLength.java) · [PricePresetEditor](../fx-example/src/main/java/de/neitzel/fx/example/grid/PricePresetEditor.java) · [Product](../fx-example/src/main/java/de/neitzel/fx/example/grid/Product.java) · [ProductCatalog](../fx-example/src/main/java/de/neitzel/fx/example/grid/ProductCatalog.java) · [ProductGridApp](../fx-example/src/main/java/de/neitzel/fx/example/grid/ProductGridApp.java) · [ProductGridDemo](../fx-example/src/main/java/de/neitzel/fx/example/grid/ProductGridDemo.java) · [ProductGridMain](../fx-example/src/main/java/de/neitzel/fx/example/grid/ProductGridMain.java) · [ProductRow](../fx-example/src/main/java/de/neitzel/fx/example/grid/ProductRow.java)

**de.neitzel.fx.example.model** · [Address](../fx-example/src/main/java/de/neitzel/fx/example/model/Address.java) · [Note](../fx-example/src/main/java/de/neitzel/fx/example/model/Note.java) · [Person](../fx-example/src/main/java/de/neitzel/fx/example/model/Person.java) · [Role](../fx-example/src/main/java/de/neitzel/fx/example/model/Role.java)

**de.neitzel.fx.example** · [DeskApp](../fx-example/src/main/java/de/neitzel/fx/example/DeskApp.java) · [Main](../fx-example/src/main/java/de/neitzel/fx/example/Main.java)

**de.neitzel.fx.example.rdp** · [CertificatePins](../fx-example/src/main/java/de/neitzel/fx/example/rdp/CertificatePins.java) · [RdpExample](../fx-example/src/main/java/de/neitzel/fx/example/rdp/RdpExample.java) · [RdpLauncher](../fx-example/src/main/java/de/neitzel/fx/example/rdp/RdpLauncher.java) · [SshForward](../fx-example/src/main/java/de/neitzel/fx/example/rdp/SshForward.java)

**de.neitzel.fx.example.theme** · [ThemeGallery](../fx-example/src/main/java/de/neitzel/fx/example/theme/ThemeGallery.java) · [ThemeGalleryApp](../fx-example/src/main/java/de/neitzel/fx/example/theme/ThemeGalleryApp.java) · [ThemeGalleryMain](../fx-example/src/main/java/de/neitzel/fx/example/theme/ThemeGalleryMain.java)

**de.neitzel.fx.example.view** · [AddressForm](../fx-example/src/main/java/de/neitzel/fx/example/view/AddressForm.java) · [AgeConverter](../fx-example/src/main/java/de/neitzel/fx/example/view/AgeConverter.java) · [AgeSuffix](../fx-example/src/main/java/de/neitzel/fx/example/view/AgeSuffix.java) · [DeskController](../fx-example/src/main/java/de/neitzel/fx/example/view/DeskController.java) · [FormHeading](../fx-example/src/main/java/de/neitzel/fx/example/view/FormHeading.java) · [NoteForm](../fx-example/src/main/java/de/neitzel/fx/example/view/NoteForm.java) · [PersonViewModel](../fx-example/src/main/java/de/neitzel/fx/example/view/PersonViewModel.java) · [StreetConverter](../fx-example/src/main/java/de/neitzel/fx/example/view/StreetConverter.java) · [StreetPolicy](../fx-example/src/main/java/de/neitzel/fx/example/view/StreetPolicy.java) · [VisitActions](../fx-example/src/main/java/de/neitzel/fx/example/view/VisitActions.java) · [VisitForm](../fx-example/src/main/java/de/neitzel/fx/example/view/VisitForm.java) · [VisitRow](../fx-example/src/main/java/de/neitzel/fx/example/view/VisitRow.java) · [VisitedOnConverter](../fx-example/src/main/java/de/neitzel/fx/example/view/VisitedOnConverter.java)

</details>

## gson

[Module guide](modules/gson/README.md) · [Behavior checks](modules/gson/README.md#verification-by-rule)

| Package | Where to look | Files |
| --- | --- | --- |
| [`de.neitzel.gson.adapter`](../gson/src/main/java/de/neitzel/gson/adapter/package-info.java) | Configure field exclusion and instant conversion. | 2 |
| [`de.neitzel.gson.config`](../gson/src/main/java/de/neitzel/gson/config/package-info.java) | Read application-owned settings through Gson. | 1 |
| [`de.neitzel.gson.grid`](../gson/src/main/java/de/neitzel/gson/grid/package-info.java) | Register codecs and check file revisions on save. | 3 |

<details>
<summary>Source files in gson</summary>

**de.neitzel.gson.adapter** · [ExcludeFieldsAdapter](../gson/src/main/java/de/neitzel/gson/adapter/ExcludeFieldsAdapter.java) · [InstantTypeAdapter](../gson/src/main/java/de/neitzel/gson/adapter/InstantTypeAdapter.java)

**de.neitzel.gson.config** · [JsonConfiguration](../gson/src/main/java/de/neitzel/gson/config/JsonConfiguration.java)

**de.neitzel.gson.grid** · [GridSetupFiles](../gson/src/main/java/de/neitzel/gson/grid/GridSetupFiles.java) · [GridSetupJson](../gson/src/main/java/de/neitzel/gson/grid/GridSetupJson.java) · [JsonGridSetupStore](../gson/src/main/java/de/neitzel/gson/grid/JsonGridSetupStore.java)

</details>

## net

[Module guide](modules/net/README.md) · [Behavior checks](modules/net/README.md#verification-by-rule)

| Package | Where to look | Files |
| --- | --- | --- |
| [`de.neitzel.net.http`](../net/src/main/java/de/neitzel/net/http/package-info.java) | Parse server-sent events. | 1 |
| [`de.neitzel.net.imap`](../net/src/main/java/de/neitzel/net/imap/package-info.java) | Poll folders and deliver mail events. | 4 |
| [`de.neitzel.net.jmap.contacts`](../net/src/main/java/de/neitzel/net/jmap/contacts/package-info.java) | Read address books and edit JSContact cards. | 3 |
| [`de.neitzel.net.jmap.core`](../net/src/main/java/de/neitzel/net/jmap/core/package-info.java) | Read projected records, apply changes and track checkpoints. | 12 |
| [`de.neitzel.net.jmap.mail`](../net/src/main/java/de/neitzel/net/jmap/mail/package-info.java) | Import MIME, create a probe and correlate delivery. | 7 |
| [`de.neitzel.net.jmap`](../net/src/main/java/de/neitzel/net/jmap/package-info.java) | Discover sessions, plan calls and transfer blobs. | 14 |
| [`de.neitzel.net.jmap.quota`](../net/src/main/java/de/neitzel/net/jmap/quota/package-info.java) | Read quota types and associated accounting units. | 3 |
| [`de.neitzel.net.jmap.sharing`](../net/src/main/java/de/neitzel/net/jmap/sharing/package-info.java) | Look up principals and track sharing notifications. | 3 |
| [`de.neitzel.net.jmap.sieve`](../net/src/main/java/de/neitzel/net/jmap/sieve/package-info.java) | Validate, store and activate filtering scripts. | 5 |
| [`de.neitzel.net.jmap.stalwart.directory`](../net/src/main/java/de/neitzel/net/jmap/stalwart/directory/package-info.java) | Read server-specific account and domain relationships. | 13 |
| [`de.neitzel.net.jmap.stalwart.management`](../net/src/main/java/de/neitzel/net/jmap/stalwart/management/package-info.java) | Inspect queues, telemetry and qualified registry changes. | 14 |
| [`de.neitzel.net.jmap.submission`](../net/src/main/java/de/neitzel/net/jmap/submission/package-info.java) | Choose a sender identity and submit through JMAP. | 1 |
| [`de.neitzel.net.mail`](../net/src/main/java/de/neitzel/net/mail/package-info.java) | Inspect JavaMail messages and metadata. | 1 |
| [`de.neitzel.net.stalwart.http`](../net/src/main/java/de/neitzel/net/stalwart/http/package-info.java) | Inspect sign-in, permissions, schema and diagnostic endpoints. | 7 |

<details>
<summary>Source files in net</summary>

**de.neitzel.net.http** · [ServerSentEvents](../net/src/main/java/de/neitzel/net/http/ServerSentEvents.java)

**de.neitzel.net.imap** · [ImapAccount](../net/src/main/java/de/neitzel/net/imap/ImapAccount.java) · [ImapAccountMonitor](../net/src/main/java/de/neitzel/net/imap/ImapAccountMonitor.java) · [ImapListener](../net/src/main/java/de/neitzel/net/imap/ImapListener.java) · [NewEmailEvent](../net/src/main/java/de/neitzel/net/imap/NewEmailEvent.java)

**de.neitzel.net.jmap.contacts** · [AddressBook](../net/src/main/java/de/neitzel/net/jmap/contacts/AddressBook.java) · [ContactBooks](../net/src/main/java/de/neitzel/net/jmap/contacts/ContactBooks.java) · [ContactCard](../net/src/main/java/de/neitzel/net/jmap/contacts/ContactCard.java)

**de.neitzel.net.jmap.core** · [JmapDeltaCheckpoint](../net/src/main/java/de/neitzel/net/jmap/core/JmapDeltaCheckpoint.java) · [JmapDeltaSync](../net/src/main/java/de/neitzel/net/jmap/core/JmapDeltaSync.java) · [JmapFilter](../net/src/main/java/de/neitzel/net/jmap/core/JmapFilter.java) · [JmapQuery](../net/src/main/java/de/neitzel/net/jmap/core/JmapQuery.java) · [JmapRead](../net/src/main/java/de/neitzel/net/jmap/core/JmapRead.java) · [JmapReadResult](../net/src/main/java/de/neitzel/net/jmap/core/JmapReadResult.java) · [JmapReader](../net/src/main/java/de/neitzel/net/jmap/core/JmapReader.java) · [JmapRecords](../net/src/main/java/de/neitzel/net/jmap/core/JmapRecords.java) · [JmapSet](../net/src/main/java/de/neitzel/net/jmap/core/JmapSet.java) · [JmapSetMethodException](../net/src/main/java/de/neitzel/net/jmap/core/JmapSetMethodException.java) · [JmapSetOutcomeUnknownException](../net/src/main/java/de/neitzel/net/jmap/core/JmapSetOutcomeUnknownException.java) · [JmapSetResult](../net/src/main/java/de/neitzel/net/jmap/core/JmapSetResult.java)

**de.neitzel.net.jmap.mail** · [EmailImportResult](../net/src/main/java/de/neitzel/net/jmap/mail/EmailImportResult.java) · [MailAccount](../net/src/main/java/de/neitzel/net/jmap/mail/MailAccount.java) · [MailArchive](../net/src/main/java/de/neitzel/net/jmap/mail/MailArchive.java) · [ProbeCreationException](../net/src/main/java/de/neitzel/net/jmap/mail/ProbeCreationException.java) · [ProbeDraftOutcomeUnknownException](../net/src/main/java/de/neitzel/net/jmap/mail/ProbeDraftOutcomeUnknownException.java) · [ProbeEmail](../net/src/main/java/de/neitzel/net/jmap/mail/ProbeEmail.java) · [ProbeMarker](../net/src/main/java/de/neitzel/net/jmap/mail/ProbeMarker.java)

**de.neitzel.net.jmap** · [BatchPlanner](../net/src/main/java/de/neitzel/net/jmap/BatchPlanner.java) · [BlobPublication](../net/src/main/java/de/neitzel/net/jmap/BlobPublication.java) · [BlobTransfer](../net/src/main/java/de/neitzel/net/jmap/BlobTransfer.java) · [JmapBlob](../net/src/main/java/de/neitzel/net/jmap/JmapBlob.java) · [JmapBlobReader](../net/src/main/java/de/neitzel/net/jmap/JmapBlobReader.java) · [JmapClient](../net/src/main/java/de/neitzel/net/jmap/JmapClient.java) · [JmapHttpException](../net/src/main/java/de/neitzel/net/jmap/JmapHttpException.java) · [JmapInvocation](../net/src/main/java/de/neitzel/net/jmap/JmapInvocation.java) · [JmapJson](../net/src/main/java/de/neitzel/net/jmap/JmapJson.java) · [JmapRequest](../net/src/main/java/de/neitzel/net/jmap/JmapRequest.java) · [JmapRequestException](../net/src/main/java/de/neitzel/net/jmap/JmapRequestException.java) · [JmapResponse](../net/src/main/java/de/neitzel/net/jmap/JmapResponse.java) · [JmapSession](../net/src/main/java/de/neitzel/net/jmap/JmapSession.java) · [RequestLimits](../net/src/main/java/de/neitzel/net/jmap/RequestLimits.java)

**de.neitzel.net.jmap.quota** · [Quota](../net/src/main/java/de/neitzel/net/jmap/quota/Quota.java) · [QuotaAccount](../net/src/main/java/de/neitzel/net/jmap/quota/QuotaAccount.java) · [QuotaResult](../net/src/main/java/de/neitzel/net/jmap/quota/QuotaResult.java)

**de.neitzel.net.jmap.sharing** · [Principal](../net/src/main/java/de/neitzel/net/jmap/sharing/Principal.java) · [ShareNotification](../net/src/main/java/de/neitzel/net/jmap/sharing/ShareNotification.java) · [SharingAccount](../net/src/main/java/de/neitzel/net/jmap/sharing/SharingAccount.java)

**de.neitzel.net.jmap.sieve** · [SieveAccount](../net/src/main/java/de/neitzel/net/jmap/sieve/SieveAccount.java) · [SieveActivation](../net/src/main/java/de/neitzel/net/jmap/sieve/SieveActivation.java) · [SieveScript](../net/src/main/java/de/neitzel/net/jmap/sieve/SieveScript.java) · [SieveScripts](../net/src/main/java/de/neitzel/net/jmap/sieve/SieveScripts.java) · [SieveValidation](../net/src/main/java/de/neitzel/net/jmap/sieve/SieveValidation.java)

**de.neitzel.net.jmap.stalwart.directory** · [DirectoryAccount](../net/src/main/java/de/neitzel/net/jmap/stalwart/directory/DirectoryAccount.java) · [DirectoryCollection](../net/src/main/java/de/neitzel/net/jmap/stalwart/directory/DirectoryCollection.java) · [DirectoryDomain](../net/src/main/java/de/neitzel/net/jmap/stalwart/directory/DirectoryDomain.java) · [DirectoryFields](../net/src/main/java/de/neitzel/net/jmap/stalwart/directory/DirectoryFields.java) · [DirectoryRead](../net/src/main/java/de/neitzel/net/jmap/stalwart/directory/DirectoryRead.java) · [DirectoryReference](../net/src/main/java/de/neitzel/net/jmap/stalwart/directory/DirectoryReference.java) · [DirectoryResult](../net/src/main/java/de/neitzel/net/jmap/stalwart/directory/DirectoryResult.java) · [DkimSignature](../net/src/main/java/de/neitzel/net/jmap/stalwart/directory/DkimSignature.java) · [DomainZone](../net/src/main/java/de/neitzel/net/jmap/stalwart/directory/DomainZone.java) · [EmailAlias](../net/src/main/java/de/neitzel/net/jmap/stalwart/directory/EmailAlias.java) · [MailingList](../net/src/main/java/de/neitzel/net/jmap/stalwart/directory/MailingList.java) · [RegistryProjection](../net/src/main/java/de/neitzel/net/jmap/stalwart/directory/RegistryProjection.java) · [StalwartDirectory](../net/src/main/java/de/neitzel/net/jmap/stalwart/directory/StalwartDirectory.java)

**de.neitzel.net.jmap.stalwart.management** · [DeliveryStatus](../net/src/main/java/de/neitzel/net/jmap/stalwart/management/DeliveryStatus.java) · [ManagementRead](../net/src/main/java/de/neitzel/net/jmap/stalwart/management/ManagementRead.java) · [PrometheusText](../net/src/main/java/de/neitzel/net/jmap/stalwart/management/PrometheusText.java) · [QueuedMessage](../net/src/main/java/de/neitzel/net/jmap/stalwart/management/QueuedMessage.java) · [QueuedRecipient](../net/src/main/java/de/neitzel/net/jmap/stalwart/management/QueuedRecipient.java) · [RegistryWriteResult](../net/src/main/java/de/neitzel/net/jmap/stalwart/management/RegistryWriteResult.java) · [RegistryWriter](../net/src/main/java/de/neitzel/net/jmap/stalwart/management/RegistryWriter.java) · [StalwartManagement](../net/src/main/java/de/neitzel/net/jmap/stalwart/management/StalwartManagement.java) · [StalwartTelemetry](../net/src/main/java/de/neitzel/net/jmap/stalwart/management/StalwartTelemetry.java) · [SystemSettings](../net/src/main/java/de/neitzel/net/jmap/stalwart/management/SystemSettings.java) · [Task](../net/src/main/java/de/neitzel/net/jmap/stalwart/management/Task.java) · [TaskStatus](../net/src/main/java/de/neitzel/net/jmap/stalwart/management/TaskStatus.java) · [TelemetrySnapshot](../net/src/main/java/de/neitzel/net/jmap/stalwart/management/TelemetrySnapshot.java) · [Wire](../net/src/main/java/de/neitzel/net/jmap/stalwart/management/Wire.java)

**de.neitzel.net.jmap.submission** · [SubmissionAccount](../net/src/main/java/de/neitzel/net/jmap/submission/SubmissionAccount.java)

**de.neitzel.net.mail** · [MessageUtils](../net/src/main/java/de/neitzel/net/mail/MessageUtils.java)

**de.neitzel.net.stalwart.http** · [StalwartAccess](../net/src/main/java/de/neitzel/net/stalwart/http/StalwartAccess.java) · [StalwartAccessDecision](../net/src/main/java/de/neitzel/net/stalwart/http/StalwartAccessDecision.java) · [StalwartAccountInfo](../net/src/main/java/de/neitzel/net/stalwart/http/StalwartAccountInfo.java) · [StalwartDeliveryStage](../net/src/main/java/de/neitzel/net/stalwart/http/StalwartDeliveryStage.java) · [StalwartHttpException](../net/src/main/java/de/neitzel/net/stalwart/http/StalwartHttpException.java) · [StalwartSchema](../net/src/main/java/de/neitzel/net/stalwart/http/StalwartSchema.java) · [StalwartTokens](../net/src/main/java/de/neitzel/net/stalwart/http/StalwartTokens.java)

</details>

## rdp

[Module guide](modules/rdp/README.md) · [Behavior checks](modules/rdp/README.md#verification-by-rule)

| Package | Where to look | Files |
| --- | --- | --- |
| [`de.neitzel.rdp`](../rdp/src/main/java/de/neitzel/rdp/package-info.java) | Open a session and follow negotiated graphics and input. | 30 |

<details>
<summary>Source files in rdp</summary>

**de.neitzel.rdp** · [Avc420Bitmap](../rdp/src/main/java/de/neitzel/rdp/Avc420Bitmap.java) · [Avc420Decoder](../rdp/src/main/java/de/neitzel/rdp/Avc420Decoder.java) · [Avc444Bitmap](../rdp/src/main/java/de/neitzel/rdp/Avc444Bitmap.java) · [BitmapDecoder](../rdp/src/main/java/de/neitzel/rdp/BitmapDecoder.java) · [ClearCodec](../rdp/src/main/java/de/neitzel/rdp/ClearCodec.java) · [CredSsp](../rdp/src/main/java/de/neitzel/rdp/CredSsp.java) · [Der](../rdp/src/main/java/de/neitzel/rdp/Der.java) · [DesktopProtocol](../rdp/src/main/java/de/neitzel/rdp/DesktopProtocol.java) · [DesktopUpdates](../rdp/src/main/java/de/neitzel/rdp/DesktopUpdates.java) · [DynamicChannels](../rdp/src/main/java/de/neitzel/rdp/DynamicChannels.java) · [FastOutput](../rdp/src/main/java/de/neitzel/rdp/FastOutput.java) · [GraphicsChannel](../rdp/src/main/java/de/neitzel/rdp/GraphicsChannel.java) · [GraphicsDesktop](../rdp/src/main/java/de/neitzel/rdp/GraphicsDesktop.java) · [InputEvents](../rdp/src/main/java/de/neitzel/rdp/InputEvents.java) · [KerberosContext](../rdp/src/main/java/de/neitzel/rdp/KerberosContext.java) · [Mcs](../rdp/src/main/java/de/neitzel/rdp/Mcs.java) · [Md4](../rdp/src/main/java/de/neitzel/rdp/Md4.java) · [NsBitmap](../rdp/src/main/java/de/neitzel/rdp/NsBitmap.java) · [NtlmContext](../rdp/src/main/java/de/neitzel/rdp/NtlmContext.java) · [PlanarBitmap](../rdp/src/main/java/de/neitzel/rdp/PlanarBitmap.java) · [ProgressiveBitmap](../rdp/src/main/java/de/neitzel/rdp/ProgressiveBitmap.java) · [RdpClient](../rdp/src/main/java/de/neitzel/rdp/RdpClient.java) · [RdpEvent](../rdp/src/main/java/de/neitzel/rdp/RdpEvent.java) · [RdpFailure](../rdp/src/main/java/de/neitzel/rdp/RdpFailure.java) · [RdpInput](../rdp/src/main/java/de/neitzel/rdp/RdpInput.java) · [RdpOptions](../rdp/src/main/java/de/neitzel/rdp/RdpOptions.java) · [RdpSession](../rdp/src/main/java/de/neitzel/rdp/RdpSession.java) · [SecureTransport](../rdp/src/main/java/de/neitzel/rdp/SecureTransport.java) · [SessionConnection](../rdp/src/main/java/de/neitzel/rdp/SessionConnection.java) · [Zgfx](../rdp/src/main/java/de/neitzel/rdp/Zgfx.java)

</details>

## rdp-h264

[Module guide](modules/rdp-h264/README.md) · [Behavior checks](modules/rdp-h264/README.md#verification-by-rule)

| Package | Where to look | Files |
| --- | --- | --- |
| [`de.neitzel.rdp.h264`](../rdp-h264/src/main/java/de/neitzel/rdp/h264/package-info.java) | Instantiate the optional AVC decoder. | 2 |
| [`org.jcodec.codecs.h264.decode`](../rdp-h264/src/main/java/org/jcodec/codecs/h264/decode/package-info.java) | Locate the package-level slice decoder integration. | 4 |

<details>
<summary>Source files in rdp-h264</summary>

**de.neitzel.rdp.h264** · [H264Parameters](../rdp-h264/src/main/java/de/neitzel/rdp/h264/H264Parameters.java) · [JcodecAvc420](../rdp-h264/src/main/java/de/neitzel/rdp/h264/JcodecAvc420.java)

**org.jcodec.codecs.h264.decode** · [RdpPictureDecoder](../rdp-h264/src/main/java/org/jcodec/codecs/h264/decode/RdpPictureDecoder.java) · [RdpReferenceLists](../rdp-h264/src/main/java/org/jcodec/codecs/h264/decode/RdpReferenceLists.java) · [RdpSliceDecoder](../rdp-h264/src/main/java/org/jcodec/codecs/h264/decode/RdpSliceDecoder.java) · [RdpSliceReader](../rdp-h264/src/main/java/org/jcodec/codecs/h264/decode/RdpSliceReader.java)

</details>

## fx-rdp

[Module guide](modules/fx-rdp/README.md) · [Behavior checks](modules/fx-rdp/README.md#verification-by-rule)

| Package | Where to look | Files |
| --- | --- | --- |
| [`de.neitzel.fx.rdp`](../fx-rdp/src/main/java/de/neitzel/fx/rdp/package-info.java) | Map the remote desktop, pointer and target keyboard. | 3 |

<details>
<summary>Source files in fx-rdp</summary>

**de.neitzel.fx.rdp** · [KeyMapping](../fx-rdp/src/main/java/de/neitzel/fx/rdp/KeyMapping.java) · [RdpDesktopView](../fx-rdp/src/main/java/de/neitzel/fx/rdp/RdpDesktopView.java) · [TargetTextMapping](../fx-rdp/src/main/java/de/neitzel/fx/rdp/TargetTextMapping.java)

</details>

## chess

[Module guide](modules/chess/README.md) · [Behavior checks](modules/chess/README.md#verification-by-rule)

| Package | Where to look | Files |
| --- | --- | --- |
| [`de.neitzel.chess.analysis`](../chess/src/main/java/de/neitzel/chess/analysis/package-info.java) | Explain candidates, tactical motifs and training goals. | 4 |
| [`de.neitzel.chess.endgame`](../chess/src/main/java/de/neitzel/chess/endgame/package-info.java) | Explore endgame plans, mate distance and optional local probes. | 5 |
| [`de.neitzel.chess.evaluation`](../chess/src/main/java/de/neitzel/chess/evaluation/package-info.java) | Compute static evaluation and individual positional features. | 4 |
| [`de.neitzel.chess.game`](../chess/src/main/java/de/neitzel/chess/game/package-info.java) | Record moves, clock transitions and result claims. | 6 |
| [`de.neitzel.chess.notation`](../chess/src/main/java/de/neitzel/chess/notation/package-info.java) | Parse and format positions and moves. | 3 |
| [`de.neitzel.chess.opening`](../chess/src/main/java/de/neitzel/chess/opening/package-info.java) | Build opening indexes and select book moves. | 5 |
| [`de.neitzel.chess`](../chess/src/main/java/de/neitzel/chess/package-info.java) | Model positions, generate moves and traverse legal branches. | 14 |
| [`de.neitzel.chess.search`](../chess/src/main/java/de/neitzel/chess/search/package-info.java) | Compare search strategies and limits. | 8 |
| [`de.neitzel.chess.study`](../chess/src/main/java/de/neitzel/chess/study/package-info.java) | Edit variations, import games and maintain position indexes. | 9 |
| [`de.neitzel.chess.tools`](../chess/src/main/java/de/neitzel/chess/tools/package-info.java) | Measure paired matches and tune evaluation offline. | 2 |
| [`de.neitzel.chess.uci`](../chess/src/main/java/de/neitzel/chess/uci/package-info.java) | Connect an installed engine or expose the built-in engine. | 5 |

<details>
<summary>Source files in chess</summary>

**de.neitzel.chess.analysis** · [DecisionReview](../chess/src/main/java/de/neitzel/chess/analysis/DecisionReview.java) · [MoveAnalysis](../chess/src/main/java/de/neitzel/chess/analysis/MoveAnalysis.java) · [TacticalMotifs](../chess/src/main/java/de/neitzel/chess/analysis/TacticalMotifs.java) · [TrainingGoals](../chess/src/main/java/de/neitzel/chess/analysis/TrainingGoals.java)

**de.neitzel.chess.endgame** · [ElementaryMate](../chess/src/main/java/de/neitzel/chess/endgame/ElementaryMate.java) · [MateDistances](../chess/src/main/java/de/neitzel/chess/endgame/MateDistances.java) · [PawnEndgame](../chess/src/main/java/de/neitzel/chess/endgame/PawnEndgame.java) · [RookEndgame](../chess/src/main/java/de/neitzel/chess/endgame/RookEndgame.java) · [Syzygy](../chess/src/main/java/de/neitzel/chess/endgame/Syzygy.java)

**de.neitzel.chess.evaluation** · [Evaluation](../chess/src/main/java/de/neitzel/chess/evaluation/Evaluation.java) · [EvaluationFeature](../chess/src/main/java/de/neitzel/chess/evaluation/EvaluationFeature.java) · [MiddlegameFeatures](../chess/src/main/java/de/neitzel/chess/evaluation/MiddlegameFeatures.java) · [PositionEvaluator](../chess/src/main/java/de/neitzel/chess/evaluation/PositionEvaluator.java)

**de.neitzel.chess.game** · [DeadPosition](../chess/src/main/java/de/neitzel/chess/game/DeadPosition.java) · [DrawClaim](../chess/src/main/java/de/neitzel/chess/game/DrawClaim.java) · [Game](../chess/src/main/java/de/neitzel/chess/game/Game.java) · [GameClock](../chess/src/main/java/de/neitzel/chess/game/GameClock.java) · [GameResult](../chess/src/main/java/de/neitzel/chess/game/GameResult.java) · [GameRules](../chess/src/main/java/de/neitzel/chess/game/GameRules.java)

**de.neitzel.chess.notation** · [Fen](../chess/src/main/java/de/neitzel/chess/notation/Fen.java) · [San](../chess/src/main/java/de/neitzel/chess/notation/San.java) · [UciMove](../chess/src/main/java/de/neitzel/chess/notation/UciMove.java)

**de.neitzel.chess.opening** · [BookPlayer](../chess/src/main/java/de/neitzel/chess/opening/BookPlayer.java) · [OpeningBook](../chess/src/main/java/de/neitzel/chess/opening/OpeningBook.java) · [OpeningBookFiles](../chess/src/main/java/de/neitzel/chess/opening/OpeningBookFiles.java) · [Repertoire](../chess/src/main/java/de/neitzel/chess/opening/Repertoire.java) · [TeachingOpenings](../chess/src/main/java/de/neitzel/chess/opening/TeachingOpenings.java)

**de.neitzel.chess** · [BoardTraversal](../chess/src/main/java/de/neitzel/chess/BoardTraversal.java) · [Castle](../chess/src/main/java/de/neitzel/chess/Castle.java) · [CastlingRight](../chess/src/main/java/de/neitzel/chess/CastlingRight.java) · [ChessRules](../chess/src/main/java/de/neitzel/chess/ChessRules.java) · [Move](../chess/src/main/java/de/neitzel/chess/Move.java) · [MoveGenerator](../chess/src/main/java/de/neitzel/chess/MoveGenerator.java) · [Perft](../chess/src/main/java/de/neitzel/chess/Perft.java) · [Piece](../chess/src/main/java/de/neitzel/chess/Piece.java) · [PieceType](../chess/src/main/java/de/neitzel/chess/PieceType.java) · [Position](../chess/src/main/java/de/neitzel/chess/Position.java) · [PositionCursor](../chess/src/main/java/de/neitzel/chess/PositionCursor.java) · [Side](../chess/src/main/java/de/neitzel/chess/Side.java) · [Square](../chess/src/main/java/de/neitzel/chess/Square.java) · [Zobrist](../chess/src/main/java/de/neitzel/chess/Zobrist.java)

**de.neitzel.chess.search** · [IterativeSearch](../chess/src/main/java/de/neitzel/chess/search/IterativeSearch.java) · [Negamax](../chess/src/main/java/de/neitzel/chess/search/Negamax.java) · [SearchBudget](../chess/src/main/java/de/neitzel/chess/search/SearchBudget.java) · [SearchLimits](../chess/src/main/java/de/neitzel/chess/search/SearchLimits.java) · [SearchReport](../chess/src/main/java/de/neitzel/chess/search/SearchReport.java) · [SearchResult](../chess/src/main/java/de/neitzel/chess/search/SearchResult.java) · [StaticExchange](../chess/src/main/java/de/neitzel/chess/search/StaticExchange.java) · [TranspositionTable](../chess/src/main/java/de/neitzel/chess/search/TranspositionTable.java)

**de.neitzel.chess.study** · [GameArchive](../chess/src/main/java/de/neitzel/chess/study/GameArchive.java) · [GameDocument](../chess/src/main/java/de/neitzel/chess/study/GameDocument.java) · [GameDocuments](../chess/src/main/java/de/neitzel/chess/study/GameDocuments.java) · [NodeAnnotations](../chess/src/main/java/de/neitzel/chess/study/NodeAnnotations.java) · [Pgn](../chess/src/main/java/de/neitzel/chess/study/Pgn.java) · [PgnCorpus](../chess/src/main/java/de/neitzel/chess/study/PgnCorpus.java) · [PositionIndex](../chess/src/main/java/de/neitzel/chess/study/PositionIndex.java) · [VariationEditor](../chess/src/main/java/de/neitzel/chess/study/VariationEditor.java) · [VariationTree](../chess/src/main/java/de/neitzel/chess/study/VariationTree.java)

**de.neitzel.chess.tools** · [EngineMatches](../chess/src/main/java/de/neitzel/chess/tools/EngineMatches.java) · [TexelTuning](../chess/src/main/java/de/neitzel/chess/tools/TexelTuning.java)

**de.neitzel.chess.uci** · [ExternalUciEngine](../chess/src/main/java/de/neitzel/chess/uci/ExternalUciEngine.java) · [UciEngine](../chess/src/main/java/de/neitzel/chess/uci/UciEngine.java) · [UciProcess](../chess/src/main/java/de/neitzel/chess/uci/UciProcess.java) · [UciProtocol](../chess/src/main/java/de/neitzel/chess/uci/UciProtocol.java) · [UciSearchRequest](../chess/src/main/java/de/neitzel/chess/uci/UciSearchRequest.java)

</details>

## chessfx

[Module guide](modules/chessfx/README.md) · [Behavior checks](modules/chessfx/README.md#verification-by-rule)

| Package | Where to look | Files |
| --- | --- | --- |
| [`de.neitzel.chessfx`](../chessfx/src/main/java/de/neitzel/chessfx/package-info.java) | Map legal gestures, promotions, drawings and accessible board controls. | 10 |

<details>
<summary>Source files in chessfx</summary>

**de.neitzel.chessfx** · [BoardArrowLayer](../chessfx/src/main/java/de/neitzel/chessfx/BoardArrowLayer.java) · [BoardGeometry](../chessfx/src/main/java/de/neitzel/chessfx/BoardGeometry.java) · [BoardMarkings](../chessfx/src/main/java/de/neitzel/chessfx/BoardMarkings.java) · [BoardOrientation](../chessfx/src/main/java/de/neitzel/chessfx/BoardOrientation.java) · [BoardSketch](../chessfx/src/main/java/de/neitzel/chessfx/BoardSketch.java) · [ChessBoard](../chessfx/src/main/java/de/neitzel/chessfx/ChessBoard.java) · [ChessBoardInput](../chessfx/src/main/java/de/neitzel/chessfx/ChessBoardInput.java) · [ChessBoardSkin](../chessfx/src/main/java/de/neitzel/chessfx/ChessBoardSkin.java) · [ChessPieceGraphic](../chessfx/src/main/java/de/neitzel/chessfx/ChessPieceGraphic.java) · [PromotionDialog](../chessfx/src/main/java/de/neitzel/chessfx/PromotionDialog.java)

</details>

## log4j

[Module guide](modules/log4j/README.md) · [Behavior checks](modules/log4j/README.md#verification-by-rule)

| Package | Where to look | Files |
| --- | --- | --- |
| [`de.neitzel.log4j`](../log4j/src/main/java/de/neitzel/log4j/package-info.java) | Resolve the existing application’s logging configuration. | 1 |

<details>
<summary>Source files in log4j</summary>

**de.neitzel.log4j** · [Log4jUtils](../log4j/src/main/java/de/neitzel/log4j/Log4jUtils.java)

</details>

## quarkus

[Module guide](modules/quarkus/README.md) · [Behavior checks](modules/quarkus/README.md#verification-by-rule)

| Package | Where to look | Files |
| --- | --- | --- |
| [`de.neitzel.quarkus.util`](../quarkus/src/main/java/de/neitzel/quarkus/util/package-info.java) | Observe server, client and route requests. | 3 |

<details>
<summary>Source files in quarkus</summary>

**de.neitzel.quarkus.util** · [GlobalRouteLogging](../quarkus/src/main/java/de/neitzel/quarkus/util/GlobalRouteLogging.java) · [IncomingRequestFilter](../quarkus/src/main/java/de/neitzel/quarkus/util/IncomingRequestFilter.java) · [LoggingRequestFilter](../quarkus/src/main/java/de/neitzel/quarkus/util/LoggingRequestFilter.java)

</details>
