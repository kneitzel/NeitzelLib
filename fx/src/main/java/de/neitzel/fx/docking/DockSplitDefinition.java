package de.neitzel.fx.docking;

import javafx.geometry.Orientation;
import lombok.Getter;
import lombok.Setter;

/** Java/FXML definition of two adjacent groups or nested branches. */
@Getter @Setter
public final class DockSplitDefinition implements DockLayoutNode {
    /** Stable group or area identifier used when resolving placements. */
    private String destinationId;
    /** Axis along which the children are split. */
    private Orientation orientation = Orientation.HORIZONTAL;
    /** Position at which the target is placed. */
    private double position = .5;
    /** Child layout branch on this side of the split. */
    private DockLayoutNode first;
    /** Child layout branch on this side of the split. */
    private DockLayoutNode second;
}
