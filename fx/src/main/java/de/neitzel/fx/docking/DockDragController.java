package de.neitzel.fx.docking;

import javafx.event.EventHandler;
import javafx.geometry.Bounds;
import javafx.geometry.BoundingBox;
import javafx.geometry.Side;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.stage.Stage;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Translates pointer gestures on tab headers into ordinary checked manager moves. */
final class DockDragController {
    /**
     * Identifies a visible tab surface for drag hit testing.
     *
     * @param id identifier used to look up this entry
     * @param tabs tabs participating in this layout operation
     * @param edge side of the docking pane used for layout
     */
    record GroupSurface(DockGroupId id, TabPane tabs, Side edge) {
        /**
         * Initializes {@code GroupSurface} for {@code DockDragController}.
         *
         * @param id identifier used to look up this entry
         * @param tabs tabs participating in this layout operation
         */
        GroupSurface(DockGroupId id, TabPane tabs) { this(id, tabs, null); }
    }
    /**
     * Pairs an eligible destination with its visual drop marker.
     *
     * @param target requested destination for the operation
     * @param marker screen-space rectangle used to show the proposed drop
     */
    private record Proposal(DockTarget target, Bounds marker) { }
    /**
     * Captures tab-header identity and screen bounds for insertion tests.
     *
     * @param id identifier used to look up this entry
     * @param bounds rectangle in logical screen coordinates
     */
    private record Header(DockableId id, Bounds bounds) { }
    /**
     * Couples the receiving drag controller with its proposed drop.
     *
     * @param controller controller receiving the interaction or owning the target surface
     * @param proposal validated target and its current drop indicator
     */
    private record Destination(DockDragController controller, Proposal proposal) { }

    /** Manager that owns the target workspace. */
    private final DockingManager manager;
    /** JavaFX container responsible for the controls. */
    private final DockPane pane;
    /** JavaFX scene being installed or updated. */
    private final Scene scene;
    /** Window associated with the operation. */
    private final Stage window;
    /** Listener recording which prospective destination window most recently gained focus. */
    private final javafx.beans.value.ChangeListener<Boolean> windowFocus;
    /** Tab group hit regions available to the drag controller. */
    private final Supplier<List<GroupSurface>> surfaces;
    /** Tab header registrations used during drag hit testing. */
    private final Map<String, DockableId> headers = new HashMap<>();
    /** Installed event handler removed when the drag controller detaches. */
    private final EventHandler<MouseEvent> mouseHandler = this::mouse;
    /** Installed event handler removed when the drag controller detaches. */
    private final EventHandler<KeyEvent> keyHandler = this::key;
    /** Initial tab or pointer state retained until the gesture completes. */
    private DockableId pressed;
    /** Pointer position at the beginning of the drag gesture. */
    private double startX;
    /** Pointer position at the beginning of the drag gesture. */
    private double startY;
    /** Whether the current pointer gesture has progressed to a drag. */
    private boolean dragging;
    /** Serial used when registering another drag header. */
    private long nextHeaderId;
    /** Window focus serial used to arbitrate overlapping drop targets. */
    private long frontOrder;
    /** Preview shown while dragging content outside an existing group. */
    private javafx.stage.Popup floatingPreview;
    /** Geometry of the proposed detached window. */
    private javafx.scene.shape.Rectangle floatingFrame;

    /**
     * Creates the dock drag controller with manager that owns the target workspace, JavaFX container responsible for the controls.
     *
     * @param manager manager that owns the target workspace
     * @param pane JavaFX container responsible for the controls
     * @param surfaces supplies tab surfaces currently eligible for hit testing
     */
    DockDragController(DockingManager manager, DockPane pane, Supplier<List<GroupSurface>> surfaces) {
        this.manager = manager;
        this.pane = pane;
        this.scene = pane.getScene();
        this.window = (Stage) scene.getWindow();
        frontOrder = manager.nextWindowFocusOrder();
        windowFocus = (observable, old, focused) -> {
            if (focused) frontOrder = manager.nextWindowFocusOrder();
        };
        window.focusedProperty().addListener(windowFocus);
        this.surfaces = surfaces;
        pane.addEventFilter(MouseEvent.ANY, mouseHandler);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, keyHandler);
    }

    /**
     * Installs drag handling on the supplied tab.
     *
     * @param tab tab selected for the current interaction
     * @param id identifier used to look up this entry
     */
    void installTab(Tab tab, DockableId id) {
        String headerId = "dock-tab-" + ++nextHeaderId;
        tab.setId(headerId);
        headers.put(headerId, id);
        Menu destinations = new Menu(manager.message("dock.action.move"));
        Menu splits = new Menu(manager.message("dock.action.split"));
        MenuItem close = new MenuItem(manager.message("dock.action.close"));
        close.setOnAction(event -> {
            hideMenu(close);
            manager.requestTabClose(id).thenAccept(result -> {
                if (!(result instanceof CloseResult.Closed) && manager.activeDockable() != null
                        && manager.activeDockable().getId().equals(id)) manager.restoreDragFocus(id);
            });
        });
        javafx.scene.control.CheckMenuItem pin = new javafx.scene.control.CheckMenuItem(manager.message("dock.action.pin"));
        pin.setOnAction(event -> {
            hideMenu(pin);
            currentGroup(id).ifPresent(group -> {
                manager.updateGroup(group.id(), DockGroupChanges.builder().mode(group.mode() == DockGroupMode.DOCKED
                        ? DockGroupMode.OVERLAY : DockGroupMode.DOCKED).build());
                manager.restoreDragFocus(id);
            });
        });
        ContextMenu menu = new ContextMenu(destinations, splits, close,
                new MenuItem(manager.message("dock.action.float")), new MenuItem(manager.message("dock.action.return")), pin);
        menu.setOnShowing(event -> {
            destinations.setText(manager.message("dock.action.move"));
            splits.setText(manager.message("dock.action.split"));
            close.setText(manager.message("dock.action.close"));
            pin.setText(manager.message("dock.action.pin"));
            currentGroup(id).ifPresent(group -> {
                pin.setSelected(group.mode() == DockGroupMode.DOCKED);
                pin.setDisable(!manager.canToggleGroupMode(group.id()));
            });
            populateDestinations(destinations, id);
            populateSplits(splits, id);
            menu.getItems().set(3, moveItem(manager.message("dock.action.float"), id, DockTarget.floating()));
            menu.getItems().set(4, moveItem(manager.message("dock.action.return"), id, DockTarget.returnToMain()));
        });
        tab.setContextMenu(menu);
    }

    /**
     * Locates the group currently containing the dragged tab.
     *
     * @param id identifier used to look up this entry
     * @return the group currently containing the dragged tab
     */
    private java.util.Optional<DockLayoutView.Group> currentGroup(DockableId id) {
        return manager.layout().windows().stream().flatMap(window -> window.areas().stream())
                .flatMap(area -> area.groups().stream()).filter(group -> group.dockableIds().contains(id)).findFirst();
    }

    /**
     * Removes the drag handlers installed for a tab.
     *
     * @param tab tab selected for the current interaction
     */
    void uninstallTab(Tab tab) {
        DockableId removed = headers.remove(tab.getId());
        if (removed != null && removed.equals(pressed)) cancel();
        if (tab.getContextMenu() != null) {
            tab.getContextMenu().hide();
            tab.getContextMenu().setOnShowing(null);
            tab.setContextMenu(null);
        }
    }

    /**
     * Populates the menu with destinations available to the dragged content.
     *
     * @param menu menu presenting the target actions
     * @param id identifier used to look up this entry
     */
    private void populateDestinations(Menu menu, DockableId id) {
        menu.getItems().clear();
        var visited = new HashSet<DockGroupId>();
        for (DockLayoutView.Window window : manager.layout().windows()) {
            for (DockLayoutView.Area area : window.areas()) {
                for (DockLayoutView.Group group : area.groups()) {
                    if (!visited.add(group.id())) continue;
                    DockTarget target = DockTarget.group(group.id());
                    String selectedTitle = group.selectedDockableId() == null ? "" : manager
                            .findDockable(group.selectedDockableId()).map(Dockable::getTitle).orElse("");
                    String label = group.id().value() + (selectedTitle.isBlank() ? "" : " — " + selectedTitle);
                    menu.getItems().add(moveItem(label, id, target));
                }
            }
        }
    }

    /**
     * Adds eligible split placements to the move menu.
     *
     * @param menu menu presenting the target actions
     * @param id identifier used to look up this entry
     */
    private void populateSplits(Menu menu, DockableId id) {
        menu.getItems().clear();
        manager.layout().windows().stream().flatMap(window -> window.areas().stream())
                .flatMap(area -> area.groups().stream()).filter(group -> group.dockableIds().contains(id))
                .findFirst().ifPresent(group -> {
                    for (Side side : Side.values()) {
                        String label = manager.message("dock.side." + side.name());
                        menu.getItems().add(moveItem(label, id, DockTarget.split(group.id(), side)));
                    }
                });
        menu.setDisable(menu.getItems().isEmpty());
    }

    /**
     * Creates a menu action for a proposed destination.
     *
     * @param label display text corresponding to the stored value
     * @param id identifier used to look up this entry
     * @param target requested destination for the operation
     * @return a menu action for a proposed destination
     */
    private MenuItem moveItem(String label, DockableId id, DockTarget target) {
        MoveCheck check = manager.checkMove(id, target);
        if (check instanceof MoveCheck.Rejected rejected) label = manager.message("dock.action.unavailable", label,
                manager.describeFailure(rejected.failure()));
        else if (check instanceof MoveCheck.NoChange) label = manager.message("dock.action.noChange", label);
        MenuItem item = new MenuItem(label);
        item.setDisable(!(check instanceof MoveCheck.Allowed));
        item.setOnAction(event -> {
            hideMenu(item);
            manager.move(id, target);
        });
        return item;
    }

    /**
     * Dismisses the active move menu.
     *
     * @param item menu entry whose popup should be dismissed
     */
    private static void hideMenu(MenuItem item) {
        MenuItem root = item;
        while (root.getParentMenu() != null) root = root.getParentMenu();
        // Close the popup before a workflow transfers focus or retires its owner window.
        if (root.getParentPopup() != null) root.getParentPopup().hide();
    }

    /** Removes drag handlers and dismisses any remaining previews. */
    void dispose() {
        pane.removeEventFilter(MouseEvent.ANY, mouseHandler);
        scene.removeEventFilter(KeyEvent.KEY_PRESSED, keyHandler);
        window.focusedProperty().removeListener(windowFocus);
        headers.clear();
        cancel();
        if (floatingPreview != null) {
            floatingPreview.getScene().removeEventFilter(KeyEvent.KEY_PRESSED, keyHandler);
            floatingPreview.getContent().clear();
            floatingPreview = null;
            floatingFrame = null;
        }
    }

    /**
     * Handles the pointer event for an active or pending tab drag.
     *
     * @param event input or lifecycle event delivered to the handler
     */
    private void mouse(MouseEvent event) {
        if (event.getEventType() == MouseEvent.MOUSE_PRESSED && event.getButton() == MouseButton.PRIMARY) {
            cancel();
            for (Node node = event.getPickResult().getIntersectedNode(); node != null; node = node.getParent()) {
                DockableId id = headers.get(node.getId());
                if (id != null) {
                    pressed = id;
                    startX = event.getScreenX();
                    startY = event.getScreenY();
                    break;
                }
            }
        } else if (event.getEventType() == MouseEvent.MOUSE_DRAGGED && pressed != null) {
            dragging |= Math.hypot(event.getScreenX() - startX, event.getScreenY() - startY) >= 5;
            if (dragging) {
                preview(event.getScreenX(), event.getScreenY());
                event.consume();
            }
        } else if (event.getEventType() == MouseEvent.MOUSE_RELEASED && pressed != null) {
            DockableId id = pressed;
            boolean apply = dragging;
            cancel();
            if (apply) {
                Destination destination = destination(id, event.getScreenX(), event.getScreenY());
                if (destination != null && destination.proposal() != null) {
                    if (!(manager.move(id, destination.proposal().target()) instanceof ActionResult.Applied)) manager.restoreDragFocus(id);
                } else manager.restoreDragFocus(id);
                event.consume();
            }
        }
    }

    /**
     * Updates drop feedback for the current pointer position.
     *
     * @param screenX pointer coordinate in the screen coordinate system
     * @param screenY pointer coordinate in the screen coordinate system
     */
    private void preview(double screenX, double screenY) {
        Destination destination = destination(pressed, screenX, screenY);
        Proposal proposal = destination == null ? null : destination.proposal();
        MoveCheck check = proposal == null ? null : manager.checkMove(pressed, proposal.target());
        boolean accepted = check != null && !(check instanceof MoveCheck.Rejected);
        boolean floating = accepted && destination.controller() == null;
        hidePreviews(floating);
        if (floating) showFloatingPreview(proposal.marker());
        else if (accepted) destination.controller().pane.showDropIndicator(proposal.marker(), check instanceof MoveCheck.NoChange);
    }

    /**
     * Shows a preview of the potential detached window.
     *
     * @param bounds rectangle in logical screen coordinates
     */
    private void showFloatingPreview(Bounds bounds) {
        if (floatingPreview == null) {
            floatingPreview = new javafx.stage.Popup();
            floatingPreview.setAutoFix(false);
            floatingPreview.setAutoHide(false);
            floatingPreview.setHideOnEscape(false);
            floatingFrame = new javafx.scene.shape.Rectangle();
            floatingFrame.getStyleClass().add("dock-floating-preview-frame");
            floatingFrame.setFill(javafx.scene.paint.Color.rgb(80, 140, 220, .16));
            floatingFrame.setStroke(javafx.scene.paint.Color.rgb(50, 110, 190));
            floatingFrame.setStrokeType(javafx.scene.shape.StrokeType.INSIDE);
            javafx.scene.control.Label label = new javafx.scene.control.Label(manager.message("dock.action.float"));
            label.getStyleClass().add("dock-floating-preview-label");
            javafx.scene.layout.StackPane preview = new javafx.scene.layout.StackPane(floatingFrame, label);
            preview.getStyleClass().add("dock-floating-preview");
            preview.setMouseTransparent(true);
            floatingPreview.getContent().add(preview);
            floatingPreview.getScene().addEventFilter(KeyEvent.KEY_PRESSED, keyHandler);
        }
        floatingFrame.setWidth(bounds.getWidth());
        floatingFrame.setHeight(bounds.getHeight());
        if (!floatingPreview.isShowing()) floatingPreview.show(window, bounds.getMinX(), bounds.getMinY());
        else {
            floatingPreview.setAnchorX(bounds.getMinX());
            floatingPreview.setAnchorY(bounds.getMinY());
        }
    }

    /**
     * Reads the ordering used to choose among overlapping drag destinations.
     *
     * @return window focus serial used to arbitrate overlapping drop targets
     */
    long frontOrder() { return frontOrder; }

    /**
     * Resolves which visible managed window receives the drag.
     *
     * @param id identifier used to look up this entry
     * @param x horizontal coordinate for the requested point
     * @param y vertical coordinate for the requested point
     * @return which visible managed window receives the drag
     */
    private Destination destination(DockableId id, double x, double y) {
        for (DockDragController controller : manager.dragControllers()) {
            Stage candidate = controller.window;
            if (candidate.isShowing() && x >= candidate.getX() && x <= candidate.getX() + candidate.getWidth()
                    && y >= candidate.getY() && y <= candidate.getY() + candidate.getHeight()) {
                return new Destination(controller, controller.proposal(id, x, y));
            }
        }
        DockTarget target = DockTarget.floating(new javafx.geometry.Rectangle2D(x - 100, y - 20, 600, 400));
        MoveCheck check = manager.checkMove(id, target);
        if (check instanceof MoveCheck.Allowed allowed && allowed.destination() instanceof ResolvedDockTarget.Detachment floating) {
            var bounds = floating.bounds();
            return new Destination(null, new Proposal(DockTarget.floating(bounds), new BoundingBox(
                    bounds.getMinX(), bounds.getMinY(), bounds.getWidth(), bounds.getHeight())));
        }
        return null;
    }

    /** Removes visible drag indicators from candidate windows. */
    private void hidePreviews() { hidePreviews(false); }

    /**
     * Removes visible drag indicators from candidate windows.
     *
     * @param keepFloatingPreview whether an existing floating preview should survive clearing the markers
     */
    private void hidePreviews(boolean keepFloatingPreview) {
        pane.hideDropIndicator();
        if (!keepFloatingPreview && floatingPreview != null) floatingPreview.hide();
        manager.dragControllers().forEach(controller -> {
            controller.pane.hideDropIndicator();
            if (controller != this && controller.floatingPreview != null) controller.floatingPreview.hide();
        });
    }

    /**
     * Evaluates the layout target under the pointer.
     *
     * @param id identifier used to look up this entry
     * @param screenX pointer coordinate in the screen coordinate system
     * @param screenY pointer coordinate in the screen coordinate system
     * @return eligible destination and marker for the proposed drop
     */
    private Proposal proposal(DockableId id, double screenX, double screenY) {
        List<GroupSurface> groups = surfaces.get();
        for (GroupSurface group : groups) {
            if (group.tabs() instanceof DockGroupPane tabs && tabs.isOverlay() && !tabs.isCollapsed()) {
                Proposal overlay = visibleProposal(id, group, screenX, screenY);
                if (overlay != null) return overlay;
            }
        }
        for (GroupSurface group : groups) {
            if (hidden(group) && (group.edge() != null || group.tabs().isManaged())) {
                Proposal empty = emptyProposal(group, screenX, screenY);
                if (empty != null) return empty;
            }
        }
        for (GroupSurface group : groups) {
            Proposal visible = visibleProposal(id, group, screenX, screenY);
            if (visible != null) return visible;
        }
        for (GroupSurface group : groups) {
            if (hidden(group) && group.edge() == null && !group.tabs().isManaged()) {
                Proposal empty = emptyProposal(group, screenX, screenY);
                if (empty != null) return empty;
            }
        }
        return null;
    }

    /**
     * Finds a proposed drop within the visible docking surface.
     *
     * @param id identifier used to look up this entry
     * @param group group referenced by the operation
     * @param screenX pointer coordinate in the screen coordinate system
     * @param screenY pointer coordinate in the screen coordinate system
     * @return a proposed drop within the visible docking surface
     */
    private Proposal visibleProposal(DockableId id, GroupSurface group, double screenX, double screenY) {
        if (hidden(group)) return null;
        Bounds bounds = group.tabs().localToScreen(group.tabs().getBoundsInLocal());
        if (bounds == null || !bounds.contains(screenX, screenY)) return null;
        Node strip = headerStrip(group.tabs());
        Bounds stripBounds = strip == null ? null : strip.localToScreen(strip.getBoundsInLocal());
        if (stripBounds != null && stripBounds.contains(screenX, screenY)) {
            Proposal insertion = insertion(group, screenX, screenY);
            if (insertion != null) return insertion;
        }
        Bounds content = contentBounds(bounds, stripBounds, group.tabs().getSide());
        Side edge = edgeAt(content, screenX, screenY);
        if (edge != null) {
            DockTarget target = DockTarget.split(group.id(), edge);
            MoveCheck split = manager.checkMove(id, target);
            if (split instanceof MoveCheck.Allowed) return new Proposal(target, half(content, edge));
            if (split instanceof MoveCheck.NoChange) return new Proposal(target, bounds);
        }
        return new Proposal(DockTarget.group(group.id()), bounds);
    }

    /**
     * Tests the visibility of a potential drop surface.
     *
     * @param group group referenced by the operation
     * @return the visibility of a potential drop surface
     */
    private static boolean hidden(GroupSurface group) {
        return !group.tabs().isVisible() || !group.tabs().isManaged();
    }

    /**
     * Determines whether an empty surface can accept the drop.
     *
     * @param group group referenced by the operation
     * @param x horizontal coordinate for the requested point
     * @param y vertical coordinate for the requested point
     * @return whether an empty surface can accept the drop
     */
    private Proposal emptyProposal(GroupSurface group, double x, double y) {
        Bounds bounds = group.tabs().isManaged()
                ? group.tabs().localToScreen(group.tabs().getBoundsInLocal())
                : pane.localToScreen(pane.getBoundsInLocal());
        if (bounds == null) return null;
        if (!group.tabs().isManaged() && group.edge() != null) {
            double width = Math.min(20, bounds.getWidth());
            double height = Math.min(20, bounds.getHeight());
            bounds = switch (group.edge()) {
                case LEFT -> new BoundingBox(bounds.getMinX(), bounds.getMinY(), width, bounds.getHeight());
                case RIGHT -> new BoundingBox(bounds.getMaxX() - width, bounds.getMinY(), width, bounds.getHeight());
                case TOP -> new BoundingBox(bounds.getMinX(), bounds.getMinY(), bounds.getWidth(), height);
                case BOTTOM -> new BoundingBox(bounds.getMinX(), bounds.getMaxY() - height, bounds.getWidth(), height);
            };
        }
        return bounds.contains(x, y) ? new Proposal(DockTarget.group(group.id()), bounds) : null;
    }

    /**
     * Computes bounds used for hit testing the docking content.
     *
     * @param group group referenced by the operation
     * @param strip bounds of the tab header strip on screen
     * @param side edge determining placement or geometry
     * @return bounds used for hit testing the docking content
     */
    private static Bounds contentBounds(Bounds group, Bounds strip, Side side) {
        if (strip == null) return group;
        double left = side == Side.LEFT ? Math.max(group.getMinX(), strip.getMaxX()) : group.getMinX();
        double top = side == Side.TOP ? Math.max(group.getMinY(), strip.getMaxY()) : group.getMinY();
        double right = side == Side.RIGHT ? Math.min(group.getMaxX(), strip.getMinX()) : group.getMaxX();
        double bottom = side == Side.BOTTOM ? Math.min(group.getMaxY(), strip.getMinY()) : group.getMaxY();
        return new BoundingBox(left, top, Math.max(0, right - left), Math.max(0, bottom - top));
    }

    /**
     * Determines the nearest eligible docking edge under the pointer.
     *
     * @param content user interface content associated with the dockable
     * @param x horizontal coordinate for the requested point
     * @param y vertical coordinate for the requested point
     * @return the nearest eligible docking edge under the pointer
     */
    private static Side edgeAt(Bounds content, double x, double y) {
        if (!content.contains(x, y) || content.getWidth() <= 0 || content.getHeight() <= 0) return null;
        double horizontal = Math.min(40, content.getWidth() / 5);
        double vertical = Math.min(40, content.getHeight() / 5);
        double best = 1;
        Side selected = null;
        for (Side side : Side.values()) {
            double distance = switch (side) {
                case LEFT -> (x - content.getMinX()) / horizontal;
                case RIGHT -> (content.getMaxX() - x) / horizontal;
                case TOP -> (y - content.getMinY()) / vertical;
                case BOTTOM -> (content.getMaxY() - y) / vertical;
            };
            if (distance < best) {
                best = distance;
                selected = side;
            }
        }
        return selected;
    }

    /**
     * Calculates the split preview for the selected half of a target.
     *
     * @param bounds rectangle in logical screen coordinates
     * @param side edge determining placement or geometry
     * @return half of the target rectangle used for split feedback
     */
    private static Bounds half(Bounds bounds, Side side) {
        return switch (side) {
            case LEFT -> new BoundingBox(bounds.getMinX(), bounds.getMinY(), bounds.getWidth() / 2, bounds.getHeight());
            case RIGHT -> new BoundingBox(bounds.getCenterX(), bounds.getMinY(), bounds.getWidth() / 2, bounds.getHeight());
            case TOP -> new BoundingBox(bounds.getMinX(), bounds.getMinY(), bounds.getWidth(), bounds.getHeight() / 2);
            case BOTTOM -> new BoundingBox(bounds.getMinX(), bounds.getCenterY(), bounds.getWidth(), bounds.getHeight() / 2);
        };
    }

    /**
     * Locates the tab headers for insertion hit testing.
     *
     * @param tabs tabs participating in this layout operation
     * @return the tab headers for insertion hit testing
     */
    private static Node headerStrip(TabPane tabs) {
        return tabs.getChildrenUnmodifiable().stream()
                .filter(node -> node.getStyleClass().contains("tab-header-area")).findFirst().orElse(null);
    }

    /**
     * Computes the proposed insertion among tab headers.
     *
     * @param group group referenced by the operation
     * @param x horizontal coordinate for the requested point
     * @param y vertical coordinate for the requested point
     * @return the proposed insertion among tab headers
     */
    private Proposal insertion(GroupSurface group, double x, double y) {
        Node strip = headerStrip(group.tabs());
        if (strip == null) return null;
        List<Header> visible = group.tabs().getTabs().stream().map(tab -> {
            Node node = strip.lookup("#" + tab.getId());
            Bounds bounds = node == null ? null : node.localToScreen(node.getBoundsInLocal());
            return bounds == null ? null : new Header((DockableId) tab.getUserData(), bounds);
        }).filter(java.util.Objects::nonNull).toList();
        if (visible.isEmpty()) return null;
        Side side = group.tabs().getSide();
        boolean horizontal = side.isHorizontal();
        double direction = 1;
        if (visible.size() > 1) {
            double difference = center(visible.get(1).bounds(), horizontal)
                    - center(visible.getFirst().bounds(), horizontal);
            if (difference != 0) direction = Math.signum(difference);
        }
        double coordinate = horizontal ? x : y;
        for (Header header : visible) {
            if (coordinate * direction < center(header.bounds(), horizontal) * direction) {
                return new Proposal(DockTarget.group(group.id(), TabPosition.before(header.id())),
                        insertionMarker(header.bounds(), horizontal, direction < 0));
            }
        }
        Header last = visible.getLast();
        return new Proposal(DockTarget.group(group.id(), TabPosition.after(last.id())),
                insertionMarker(last.bounds(), horizontal, direction > 0));
    }

    /**
     * Computes the center point used to position drop feedback.
     *
     * @param bounds rectangle in logical screen coordinates
     * @param horizontal whether to measure along the horizontal axis
     * @return the center point used to position drop feedback
     */
    private static double center(Bounds bounds, boolean horizontal) {
        return horizontal ? bounds.getCenterX() : bounds.getCenterY();
    }

    /**
     * Computes the insertion indicator for a target tab position.
     *
     * @param bounds rectangle in logical screen coordinates
     * @param horizontal whether to measure along the horizontal axis
     * @param trailing whether to mark the edge following the reference tab
     * @return the insertion indicator for a target tab position
     */
    private static Bounds insertionMarker(Bounds bounds, boolean horizontal, boolean trailing) {
        if (horizontal) {
            double x = trailing ? bounds.getMaxX() : bounds.getMinX();
            return new BoundingBox(x - 1, bounds.getMinY(), 2, bounds.getHeight());
        }
        double y = trailing ? bounds.getMaxY() : bounds.getMinY();
        return new BoundingBox(bounds.getMinX(), y - 1, bounds.getWidth(), 2);
    }

    /**
     * Handles a keyboard action during tab movement.
     *
     * @param event input or lifecycle event delivered to the handler
     */
    private void key(KeyEvent event) {
        if (pressed != null && event.getCode() == KeyCode.ESCAPE) {
            DockableId id = pressed;
            cancel();
            manager.restoreDragFocus(id);
            event.consume();
        } else if (pressed == null && !event.isControlDown() && !event.isAltDown() && !event.isMetaDown()
                && (event.getCode() == KeyCode.CONTEXT_MENU
                || event.getCode() == KeyCode.F10 && event.isShiftDown())) {
            if (showKeyboardMenu()) event.consume();
        }
    }

    /**
     * Opens the accessible keyboard alternative to pointer drag-and-drop.
     *
     * @return whether the keyboard move menu could be displayed
     */
    private boolean showKeyboardMenu() {
        Node focused = scene.getFocusOwner();
        for (GroupSurface surface : surfaces.get()) {
            TabPane tabs = surface.tabs();
            Node strip = headerStrip(tabs);
            boolean ownsFocus = focused == tabs;
            for (Node current = focused; !ownsFocus && current != null; current = current.getParent()) {
                ownsFocus = current == strip;
            }
            if (!ownsFocus) continue;
            Tab selected = tabs.getSelectionModel().getSelectedItem();
            Node header = selected == null || strip == null ? null : strip.lookup("#" + selected.getId());
            if (header == null || selected.getContextMenu() == null) return false;
            if (!selected.getContextMenu().isShowing()) selected.getContextMenu().show(header, Side.BOTTOM, 0, 0);
            return true;
        }
        return false;
    }

    /** Cancels the active gesture and clears drop feedback. */
    private void cancel() {
        pressed = null;
        dragging = false;
        hidePreviews();
    }
}
