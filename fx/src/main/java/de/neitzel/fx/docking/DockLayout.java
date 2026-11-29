package de.neitzel.fx.docking;

import lombok.Getter;
import lombok.Setter;

/** Initial named destinations surrounding a central group. */
@Getter @Setter
public final class DockLayout {
    /** Layout branch assigned to this position of the main docking pane. */
    private DockLayoutNode center;
    /** Layout branch assigned to this position of the main docking pane. */
    private DockLayoutNode left;
    /** Layout branch assigned to this position of the main docking pane. */
    private DockLayoutNode right;
    /** Layout branch assigned to this position of the main docking pane. */
    private DockLayoutNode top;
    /** Layout branch assigned to this position of the main docking pane. */
    private DockLayoutNode bottom;
}
