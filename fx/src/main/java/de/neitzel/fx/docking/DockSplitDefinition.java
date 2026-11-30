package de.neitzel.fx.docking;

import javafx.geometry.Orientation;
import lombok.Getter;
import lombok.Setter;

/** Java/FXML definition of two adjacent groups or nested branches. */
@Getter @Setter
public final class DockSplitDefinition implements DockLayoutNode {

    /** Creates an instance of {@code DockSplitDefinition}. */
    public DockSplitDefinition() {}

    /** Stable group or area identifier used when resolving placements. */
    private String destinationId;
    /**
     * Axis along which the children are split.
     * @return axis along which the children are split
     * @param orientation axis along which the children are split
     */
    private Orientation orientation = Orientation.HORIZONTAL;
    /**
     * Position at which the target is placed.
     * @return position at which the target is placed
     * @param position position at which the target is placed
     */
    private double position = .5;
    /**
     * Child layout branch on this side of the split.
     * @return child layout branch on this side of the split
     * @param first child layout branch on this side of the split
     */
    private DockLayoutNode first;
    /**
     * Child layout branch on this side of the split.
     * @return child layout branch on this side of the split
     * @param second child layout branch on this side of the split
     */
    private DockLayoutNode second;
}
