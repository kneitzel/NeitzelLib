package de.neitzel.fx.docking;

import javafx.geometry.Side;
import lombok.Getter;
import lombok.Setter;

/** JavaBean definition of a named initial tab group, usable in ordinary FXML. */
@Getter @Setter
public final class DockGroupDefinition implements DockLayoutNode {
    /** Stable group or area identifier used when resolving placements. */
    private String destinationId;
    /** Edge on which tab headers appear. */
    private Side tabSide = Side.TOP;
    /** Policy controlling behavior for this request. */
    private DockGroupMode mode = DockGroupMode.DOCKED;
    /** Preferred extent in logical pixels. */
    private double preferredWidth = 200;
    /** Preferred extent in logical pixels. */
    private double preferredHeight = 150;
    /** Bound on the allowed column width in logical pixels. */
    private double minimumWidth = 80;
    /** Smallest allowed height in logical pixels. */
    private double minimumHeight = 80;
    /** Whether the group survives removal of its contents. */
    private boolean persistent = true;
    /** Whether the user can collapse the group. */
    private boolean collapsible;
    /** Whether a group with no tabs remains visible. */
    private boolean visibleWhenEmpty = true;
    /** Whether empty content relinquishes its layout allocation. */
    private boolean releaseSpaceWhenEmpty;
    /** Splits allowed by the group definition. */
    private SplitDirections splitDirections = SplitDirections.ALL;

    /** Creates a definition for FXML configuration. */
    public DockGroupDefinition() { }

    /** Creates a named destination.
     * @param destinationId stable group or area identifier used when resolving placements
     */
    public DockGroupDefinition(String destinationId) {
        this.destinationId = destinationId;
    }
}
