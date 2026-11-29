package de.neitzel.fx.example.docking.workspace;

import de.neitzel.fx.docking.*;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Side;
import java.io.IOException;

/** Equivalent ordinary FXML and Java definitions; neither requires MVVM. */
final class WorkspaceView {
    /** Initializes the workspace view. */
    private WorkspaceView() { }
    /**
     * Builds the reference workspace UI and attaches its actions.
     *
     * @param fxml resource describing the view to load
     * @return the reference workspace UI and attaches its actions
     * @throws IOException if the input or output operation cannot be completed
     */
    static DockPane create(boolean fxml) throws IOException {
        if (fxml) return FXMLLoader.load(WorkspaceView.class.getResource("ReferenceWorkspace.fxml"));
        DockLayout layout = new DockLayout();
        layout.setCenter(new DockGroupDefinition("editors"));
        layout.setLeft(side("project", Side.LEFT, 240));
        DockGroupDefinition changes = side("changes", Side.RIGHT, 220); changes.setMode(DockGroupMode.OVERLAY);
        layout.setRight(changes);
        DockGroupDefinition bottom = side("bottom", Side.TOP, 200); bottom.setPreferredHeight(160);
        layout.setBottom(bottom);
        DockPane pane = new DockPane(); pane.setId("workspaceDock"); pane.setInitialLayout(layout); return pane;
    }
    /**
     * Constructs the reference workspace's side controls.
     *
     * @param id identifier used to look up this entry
     * @param side edge determining placement or geometry
     * @param width extent in logical pixels
     * @return the reference workspace's side controls
     */
    private static DockGroupDefinition side(String id, Side side, double width) {
        DockGroupDefinition group = new DockGroupDefinition(id); group.setTabSide(side); group.setPreferredWidth(width);
        group.setCollapsible(true); group.setVisibleWhenEmpty(false); group.setReleaseSpaceWhenEmpty(true); return group;
    }
}
