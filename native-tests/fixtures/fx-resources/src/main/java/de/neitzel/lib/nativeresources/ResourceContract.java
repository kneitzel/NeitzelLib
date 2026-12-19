package de.neitzel.lib.nativeresources;

import de.neitzel.fx.docking.ActionResult;
import de.neitzel.fx.docking.CloseResult;
import de.neitzel.fx.docking.DockGroupDefinition;
import de.neitzel.fx.docking.DockPane;
import de.neitzel.fx.docking.DockTarget;
import de.neitzel.fx.docking.Dockable;
import de.neitzel.fx.docking.DockableId;
import de.neitzel.fx.docking.DockableResolution;
import de.neitzel.fx.docking.DockingManager;
import de.neitzel.fx.docking.DockingOptions;
import de.neitzel.fx.docking.RestoreResult;
import de.neitzel.fx.grid.filter.DataGridMessages;
import de.neitzel.fx.grid.filter.FilterColumn;
import de.neitzel.fx.grid.filter.FilterEditorContext;
import de.neitzel.fx.grid.filter.FilterEditors;
import de.neitzel.fx.grid.filter.FilterPopup;
import de.neitzel.fx.i18n.LanguageMenu;
import de.neitzel.fx.i18n.Localizer;
import de.neitzel.fx.i18n.Messages;
import de.neitzel.fx.theme.Theme;
import de.neitzel.fx.theme.ThemeManager;
import de.neitzel.fx.view.DataGrid;
import de.neitzel.fx.view.DataGridColumn;
import de.neitzel.grid.FilterCondition;
import de.neitzel.grid.TextFilter;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.Labeled;
import javafx.scene.control.MenuButton;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Stage;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Exercises filter FXML and the application’s resource-dependent controls on the FX thread. */
public final class ResourceContract {

    /** Prevents construction of this command-line entry point. */
    private ResourceContract() {}

    /**
     * Opens the FX fixture and propagates an assertion or toolkit failure as a nonzero process exit.
     * @param args unused command-line arguments
     * @throws Exception if the JavaFX contract fails or exceeds its deadline
     */
    public static void main(String[] args) throws Exception {
        var test = new FutureTask<Void>(() -> {
            var stage = new Stage();
            var opener = new Button("Filter");
            stage.setScene(new Scene(new VBox(opener), 780, 500));
            stage.show();
            try {
                checkFilter(opener);
                try (var themes = new ThemeManager()) {
                    var messages = checkThemeAndLanguage(stage, themes);
                    checkDocking(messages, themes);
                }
            } finally {
                stage.close();
            }
            return null;
        });
        Platform.startup(() -> Platform.runLater(test));
        try {
            test.get(30, TimeUnit.SECONDS);
            System.out.println("FX resource contract passed");
        } finally {
            Platform.exit();
        }
    }

    /**
     * Edits a real FXML-backed filter twice and observes both cancel and apply.
     * @param opener anchor inside the shown application window
     */
    private static void checkFilter(Button opener) {
        FilterCondition old = new TextFilter("title", TextFilter.Operator.EQUALS, "old", false);
        var condition = new AtomicReference<>(old);
        var messages = DataGridMessages.forLocale(Locale.GERMAN);
        var factory = FilterEditors.builtIns(Set.of(), messages).require("neitzel.text").factory();
        var context = new FilterEditorContext("title", FilterColumn.text(), old, List.of(),
                FilterColumn.Checklist.DISABLED);
        for (boolean apply : List.of(false, true)) {
            try (var editor = factory.apply(context)) {
                var popup = new FilterPopup(opener, editor,
                        new FilterPopup.Options(FilterPopup.Outside.CANCEL, true, true),
                        messages, ignored -> {}, condition::set);
                popup.show();
                require(popup.isOpen(), "filter popup opened in a visible window");
                var operand = (TextField) editor.view().lookup("#operand");
                require("Filterwert".equals(operand.getAccessibleText()), "German FXML label");
                var popupRoot = editor.view().getScene().getRoot();
                popupRoot.applyCss();
                var surface = (Region) popupRoot.lookup(".filter-popup");
                require(new Insets(14).equals(surface.getPadding()), "filter stylesheet applied");
                operand.setText("edited");
                if (apply) popup.accept();
                else popup.cancel();
                require(!popup.isOpen(), "filter popup closed");
                var expected = apply
                        ? new TextFilter("title", TextFilter.Operator.EQUALS, "edited", false)
                        : old;
                require(expected.equals(condition.get()), "filter commit reflects the dialog action");
            }
        }
        messages.localizer().setLocale(Locale.FRENCH);
        require("Filter value".equals(messages.text("filterValue")), "filter catalog falls back to root English text");
    }

    /**
     * Checks both JARs' catalogs, app CSS and the library themes on an actual Scene.
     * @param stage visible test window
     * @param themes theme manager shared with the docking windows
     * @return live application messages after switching to the regional German locale
     */
    private static Messages checkThemeAndLanguage(Stage stage, ThemeManager themes) {
        var language = new Localizer(Locale.ENGLISH, Locale.ENGLISH,
                new Localizer.Catalog(ResourceContract.class, "ResourceContract"), LanguageMenu.CATALOG);
        var messages = language.forClass(ResourceContract.class);
        var label = new Label();
        label.getStyleClass().add("resource-contract-label");
        label.textProperty().bind(messages.observable("welcome"));
        try (var grid = new DataGrid<String, String>()) {
            grid.setKeyFactory(java.util.function.Function.identity());
            var column = new DataGridColumn();
            column.setId("name");
            column.setHeader("Name");
            column.setFilterable(false);
            grid.getColumns().add(column);
            grid.initialize();
            var root = new VBox(label, grid);
            stage.getScene().setRoot(root);
            String stylesheet = ResourceContract.class.getResource("application.css").toExternalForm();
            stage.getScene().getStylesheets().add(stylesheet);
            themes.register(stage.getScene());
            require("Welcome".equals(label.getText()), "application English text");
            require("Language".equals(messages.text("language.menu")), "library English text");
            language.setLocale(Locale.forLanguageTag("de-CH"));
            require("Grüezi".equals(label.getText()), "live regional UTF-8 application text");
            require("Sprache".equals(messages.text("language.menu")), "library language fallback");
            require("English fallback".equals(messages.text("fallbackOnly")), "application fallback language");
            require(themes.select("dark"), "dark theme");
            root.applyCss();
            require(label.getFont().getSize() == 19, "application CSS applied");
            require(Color.web("#f2f5fa").equals(label.getTextFill()), "dark palette applied to the live label");
            require(stage.getScene().getStylesheets().equals(List.of(
                    Theme.dark().stylesheets().getFirst(), Theme.dark().stylesheets().getLast(), stylesheet)),
                    "application CSS and dark theme retained in order");
            var header = (Region) grid.lookup(".column-header");
            require(new Insets(5, 6, 5, 6).equals(header.getPadding()), "grid header stylesheet applied");
            var setup = grid.lookupAll(".menu-button").stream().filter(MenuButton.class::isInstance)
                    .map(MenuButton.class::cast).filter(button -> "Grid setup".equals(button.getAccessibleText()))
                    .findFirst().orElseThrow();
            require(setup.getGraphic() != null && setup.getContentDisplay() == ContentDisplay.GRAPHIC_ONLY,
                    "grid setup icon attached to the live control");
            require(themes.select("high-contrast"), "high-contrast theme");
            require(Color.WHITE.equals(label.getTextFill()), "high-contrast palette applied to the live label");
            String missing = Path.of("missing-app-theme.css").toAbsolutePath().toUri().toString();
            themes.addTheme(new Theme("missing-test-css", List.of(missing)));
            require(!themes.select("missing-test-css"), "unreadable stylesheet rejected");
            require(themes.failureProperty().get().message().contains(missing), "diagnostic includes the missing stylesheet path");
            require("high-contrast".equals(themes.selectedThemeProperty().get().id()), "retained theme after failure");
            return messages;
        }
    }

    /**
     * Moves content to a separate window, retains the saved snapshot and restores it in an empty manager.
     * @param messages live catalog supplying docking fallback and overrides
     * @param themes theme manager controlling main and floating windows
     */
    private static void checkDocking(Messages messages, ThemeManager themes) {
        var originalWindow = new Stage();
        var restoredWindow = new Stage();
        try {
            var original = docking(originalWindow, messages, themes);
            var contents = new TextArea("Original contents");
            var id = new DockableId("notes");
            var originalDockable = new Dockable(id, contents);
            var icon = new Label("▦");
            originalDockable.setIcon(icon);
            originalDockable.setAccessibleName("Notes");
            var closed = new AtomicInteger();
            originalDockable.setOnClosed(closed::incrementAndGet);
            require(original.open(originalDockable, DockTarget.area("editors")) instanceof ActionResult.Applied,
                    "dockable opened in the main window");
            originalWindow.show();
            var pane = originalWindow.getScene().getRoot();
            pane.applyCss();
            pane.layout();
            var tabs = (TabPane) pane.lookup(".tab-pane");
            var tab = tabs.getTabs().getFirst();
            var tabLabel = (Labeled) tabs.lookup("#" + tab.getId()).lookup(".tab-label");
            require(tab.getGraphic() == icon && tabLabel.getContentDisplay() == ContentDisplay.GRAPHIC_ONLY,
                    "docking stylesheet renders the supplied icon on an icon-only tab");
            require("Verschieben nach".equals(tab.getContextMenu().getItems().getFirst().getText()),
                    "docking menu uses the live library catalog");
            require(original.move(id, DockTarget.floating()) instanceof ActionResult.Applied, "dockable moved");
            var floating = contents.getScene().getWindow();
            require(floating != originalWindow && floating.isShowing(), "real floating window is visible");
            require(floating.getScene().getStylesheets().stream().anyMatch(url -> url.endsWith("/docking.css")),
                    "floating window has docking CSS");

            var saved = original.snapshot();
            require(saved.windows().size() == 2, "saved snapshot includes floating window");
            require(original.requestFloatingWindowClose(saved.windows().getLast().id()).toCompletableFuture()
                    .getNow(null) instanceof CloseResult.Closed, "floating window closed");
            require(closed.get() == 1 && !floating.isShowing(), "floating content released once");

            var restored = docking(restoredWindow, messages, themes);
            restoredWindow.show();
            var reloaded = new TextArea("Restored contents");
            require(restored.restore(saved, requested -> {
                require(id.equals(requested), "restore requests the saved dockable");
                return new DockableResolution.Available(new Dockable(requested, reloaded));
            }) instanceof RestoreResult.Applied, "restored the saved layout");
            var restoredFloat = reloaded.getScene().getWindow();
            require(restored.snapshot().windows().size() == 2 && restoredFloat != restoredWindow
                    && restoredFloat.isShowing(), "restored floating content is visible");
            require(restored.requestFloatingWindowClose(restored.snapshot().windows().getLast().id())
                    .toCompletableFuture().getNow(null) instanceof CloseResult.Closed, "restored window closed");
        } finally {
            originalWindow.close();
            restoredWindow.close();
        }
    }

    /**
     * Creates a docking workspace attached to an application-owned Stage.
     * @param window stage receiving the DockPane
     * @param messages localization bundle for the docking controls
     * @param themes manager sharing the theme with floating windows
     * @return attached docking workspace
     */
    private static DockingManager docking(Stage window, Messages messages, ThemeManager themes) {
        var pane = new DockPane();
        pane.getInitialLayout().setCenter(new DockGroupDefinition("editors"));
        window.setScene(new Scene(pane, 760, 500));
        themes.register(window.getScene());
        var options = new DockingOptions();
        options.setResourceBundle(messages);
        return DockingManager.attach(window, pane, options);
    }

    /**
     * Reports a violated application contract.
     * @param condition result being checked
     * @param behavior expected observable behavior
     */
    private static void require(boolean condition, String behavior) {
        if (!condition) throw new AssertionError(behavior);
    }
}
