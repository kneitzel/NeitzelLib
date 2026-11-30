package de.neitzel.fx.docking;

import lombok.Getter;
import lombok.Setter;

/** Initial named destinations surrounding a central group. */
@Getter @Setter
public final class DockLayout {

    /** Creates an instance of {@code DockLayout}. */
    public DockLayout() {}

    /**
     * Layout branch assigned to this position of the main docking pane.
     * @return layout branch assigned to this position of the main docking pane
     * @param center layout branch assigned to this position of the main docking pane
     */
    private DockLayoutNode center;
    /**
     * Layout branch assigned to this position of the main docking pane.
     * @return layout branch assigned to this position of the main docking pane
     * @param left layout branch assigned to this position of the main docking pane
     */
    private DockLayoutNode left;
    /**
     * Layout branch assigned to this position of the main docking pane.
     * @return layout branch assigned to this position of the main docking pane
     * @param right layout branch assigned to this position of the main docking pane
     */
    private DockLayoutNode right;
    /**
     * Layout branch assigned to this position of the main docking pane.
     * @return layout branch assigned to this position of the main docking pane
     * @param top layout branch assigned to this position of the main docking pane
     */
    private DockLayoutNode top;
    /**
     * Layout branch assigned to this position of the main docking pane.
     * @return layout branch assigned to this position of the main docking pane
     * @param bottom layout branch assigned to this position of the main docking pane
     */
    private DockLayoutNode bottom;
}
