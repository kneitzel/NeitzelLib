package de.neitzel.fx.docking;

import javafx.scene.control.MenuBar;
import javafx.scene.image.Image;
import javafx.stage.Window;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Appearance supplied before a managed window appears; its Stage and Scene remain manager-owned. */
public final class FloatingWindowConfiguration {

    /** Creates an instance of {@code FloatingWindowConfiguration}. */
    public FloatingWindowConfiguration() {}

    /**
     * Optional factory for a fresh menu bar. The window provides context for actions and dialogs.
     * @return optional factory for a fresh menu bar
     * @param menuBarFactory optional factory for a fresh menu bar
     */
    @Getter @Setter private Function<Window, MenuBar> menuBarFactory;
    /**
     * Human-readable label displayed for the content.
     * @return human-readable label displayed for the content
     * @param title human-readable label displayed for the content
     */
    @Getter @Setter private String title = "Docking";
    /**
     * Window icons copied to a prepared floating stage.
     * @return window icons copied to a prepared floating stage
     */
    @Getter private final List<Image> icons = new ArrayList<>();
    /**
     * Stylesheet URLs applied to a themed surface.
     * @return stylesheet URLs applied to a themed surface
     */
    @Getter private final List<String> stylesheets = new ArrayList<>();
}
