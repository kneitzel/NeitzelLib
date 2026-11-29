package de.neitzel.fx.control;

import javafx.beans.DefaultProperty;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.ObservableList;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ToolBar;
import javafx.scene.layout.BorderPane;

/** A horizontal JavaFX toolbar with an optional dismissal button at its leading edge. */
@DefaultProperty("items")
public final class ToolBarPane extends BorderPane {
    /** Control containing the toolbar's application actions. */
    private final ToolBar toolbar = new ToolBar();
    /** Control invoking the toolbar's dismissal callback. */
    private final Button dismiss = new Button("×");
    /** Whether the dismissal action is available. */
    private final BooleanProperty dismissible = new SimpleBooleanProperty(this, "dismissible");
    /** Application callback receiving a dismissal request. */
    private final ObjectProperty<EventHandler<ActionEvent>> onDismiss =
            new SimpleObjectProperty<>(this, "onDismiss");

    /** Creates the tool bar pane with its initial state. */
    public ToolBarPane() {
        getStyleClass().add("tool-bar-pane");
        setCenter(toolbar);
        dismiss.getStyleClass().add("tool-bar-dismiss");
        dismiss.setAccessibleText("Close toolbar");
        BorderPane.setAlignment(dismiss, Pos.CENTER_LEFT);
        BorderPane.setMargin(dismiss, new Insets(0, 3, 0, 3));
        dismiss.visibleProperty().bind(dismissible);
        dismiss.managedProperty().bind(dismissible);
        dismissible.addListener((property, old, enabled) -> setLeft(enabled ? dismiss : null));
        dismiss.setOnAction(event -> {
            setVisible(false);
            var handler = getOnDismiss();
            if (handler != null) handler.handle(event);
        });
    }

    /**
     * Reads models backing the displayed rows.
     *
     * @return models backing the displayed rows
     */
    public ObservableList<Node> getItems() {
        return toolbar.getItems();
    }

    /**
     * Exposes whether the dismissal action is available for JavaFX observation and binding.
     *
     * @return observable whether the dismissal action is available
     */
    public BooleanProperty dismissibleProperty() { return dismissible; }
    /**
     * Reports whether the dismissal action is available.
     *
     * @return whether the dismissal action is available
     */
    public boolean isDismissible() { return dismissible.get(); }
    /**
     * Updates whether the dismissal action is available.
     *
     * @param value whether the toolbar exposes its dismiss action
     */
    public void setDismissible(boolean value) { dismissible.set(value); }

    /**
     * Exposes application callback receiving a dismissal request for JavaFX observation and binding.
     *
     * @return observable application callback receiving a dismissal request
     */
    public ObjectProperty<EventHandler<ActionEvent>> onDismissProperty() { return onDismiss; }
    /**
     * Reads application callback receiving a dismissal request.
     *
     * @return application callback receiving a dismissal request
     */
    public EventHandler<ActionEvent> getOnDismiss() { return onDismiss.get(); }
    /**
     * Updates application callback receiving a dismissal request.
     *
     * @param value handler called when the user dismisses the toolbar
     */
    public void setOnDismiss(EventHandler<ActionEvent> value) { onDismiss.set(value); }

    /**
     * Reads dismiss text.
     *
     * @return dismiss text
     */
    public String getDismissText() { return dismiss.getAccessibleText(); }
    /**
     * Updates dismiss text.
     *
     * @param value accessible label for the dismiss button
     */
    public void setDismissText(String value) { dismiss.setAccessibleText(value); }
}
