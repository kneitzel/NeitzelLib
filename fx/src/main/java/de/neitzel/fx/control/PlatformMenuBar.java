package de.neitzel.fx.control;

import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;

import java.util.Locale;

/** Builds one window's menu bar, using the native application Quit item on macOS. */
public final class PlatformMenuBar {
    /** Initializes the platform menu bar. */
    private PlatformMenuBar() {}

    /** Supply fresh menus and a localized quit action for each window.
     * @param file filesystem location read or written by this operation
     * @param quit callback requesting application shutdown
     * @param otherMenus additional menus inserted beside the platform application menu
     * @return menu bar configured for the active desktop platform
     */
    public static MenuBar create(Menu file, MenuItem quit, Menu... otherMenus) {
        var bar = new MenuBar(file);
        bar.getMenus().addAll(otherMenus);
        if (System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("mac")) {
            bar.setUseSystemMenuBar(true);
        } else {
            if (!file.getItems().isEmpty()) file.getItems().add(new SeparatorMenuItem());
            file.getItems().add(quit);
        }
        return bar;
    }
}
