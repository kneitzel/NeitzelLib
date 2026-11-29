package de.neitzel.fx.docking;

import javafx.beans.InvalidationListener;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.StringBinding;
import javafx.scene.control.Tab;

/** Keeps icon-only accessibility text separate from the application's visible title. */
final class DockTabPresentation {
    /** Tab selected for the current interaction. */
    private final Tab tab;
    /** Content registered with the docking workspace. */
    private final Dockable dockable;
    /** Localized accessible label for the close action. */
    private final String closeName;
    /** Characters read or displayed by the operation. */
    private final StringBinding text;
    /** Listener refreshing the tab's icon, caption and accessibility state. */
    private final InvalidationListener appearanceChanged = observable -> refreshClass();

    /**
     * Creates the dock tab presentation with tab selected for the current interaction, content registered with the docking workspace.
     *
     * @param tab tab selected for the current interaction
     * @param dockable content registered with the docking workspace
     * @param closeName localized accessible label for the close action
     */
    private DockTabPresentation(Tab tab, Dockable dockable, String closeName) {
        this.tab = tab;
        this.dockable = dockable;
        this.closeName = closeName;
        text = Bindings.createStringBinding(this::headerText,
                dockable.titleProperty(), dockable.iconProperty(), dockable.accessibleNameProperty());
        tab.textProperty().bind(text);
        tab.getStyleClass().add("dock-tab-header");
        refreshClass();
        dockable.titleProperty().addListener(appearanceChanged);
        dockable.iconProperty().addListener(appearanceChanged);
    }

    /**
     * Binds the tab header to its dockable's title, icon and accessible name.
     *
     * @param tab tab selected for the current interaction
     * @param dockable content registered with the docking workspace
     * @param closeName localized accessible label for the close action
     */
    static void bind(Tab tab, Dockable dockable, String closeName) {
        tab.getProperties().put(DockTabPresentation.class, new DockTabPresentation(tab, dockable, closeName));
    }

    /**
     * Updates the tab header after its skin becomes available.
     *
     * @param tab tab selected for the current interaction
     * @param header column or tab header targeted by the interaction
     */
    static void updateHeader(Tab tab, javafx.scene.Node header) {
        if (header == null) return;
        if (tab.getProperties().get(DockTabPresentation.class) instanceof DockTabPresentation presentation) {
            javafx.scene.Node close = header.lookup(".tab-close-button");
            if (close != null) close.setAccessibleText(presentation.closeName);
        }
    }

    /**
     * Releases bindings and listeners installed for the tab presentation.
     *
     * @param tab tab selected for the current interaction
     */
    static void unbind(Tab tab) {
        if (tab.getProperties().remove(DockTabPresentation.class) instanceof DockTabPresentation presentation) {
            presentation.dockable.titleProperty().removeListener(presentation.appearanceChanged);
            presentation.dockable.iconProperty().removeListener(presentation.appearanceChanged);
            tab.textProperty().unbind();
            presentation.text.dispose();
        }
    }

    /**
     * Tests whether the tab displays an icon without a visible title.
     *
     * @return whether the tab displays an icon without a visible title
     */
    private boolean iconOnly() {
        return dockable.getIcon() != null && (dockable.getTitle() == null || dockable.getTitle().isBlank());
    }

    /**
     * Resolves the label used to identify the tab header.
     *
     * @return the label used to identify the tab header
     */
    private String headerText() {
        if (!iconOnly()) return dockable.getTitle();
        String name = dockable.getAccessibleName();
        return name == null || name.isBlank() ? dockable.getTitle() : name;
    }

    /** Refreshes the CSS class for an icon-only tab. */
    private void refreshClass() {
        if (iconOnly()) {
            if (!tab.getStyleClass().contains("dock-icon-only")) tab.getStyleClass().add("dock-icon-only");
        } else tab.getStyleClass().remove("dock-icon-only");
    }
}
