package de.neitzel.fx.control;

import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.StringProperty;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;

/** A rounded tag label with an optional remove action. */
public final class TagChip extends HBox {
    /** Display text corresponding to the stored value. */
    private final Label label = new Label();
    /** Control or callback used to remove this item. */
    private final Button remove = new Button("×");
    /** Whether the chip displays its remove action. */
    private final BooleanProperty removable = new SimpleBooleanProperty(this, "removable");

    /** Creates the tag chip with its initial state. */
    public TagChip() {
        getStyleClass().add("tag-chip");
        getStylesheets().add(TagChip.class.getResource("tag-chip.css").toExternalForm());
        setAlignment(Pos.CENTER_LEFT);
        setSpacing(3);
        remove.getStyleClass().add("tag-chip-remove");
        remove.accessibleTextProperty().bind(Bindings.concat("Remove ", label.textProperty()));
        remove.visibleProperty().bind(removable);
        remove.managedProperty().bind(removable);
        getChildren().addAll(label, remove);
    }

    /**
     * Creates the tag chip with characters read or displayed by the operation.
     *
     * @param text characters read or displayed by the operation
     */
    public TagChip(String text) {
        this();
        setText(text);
    }

    /**
     * Exposes characters read or displayed by the operation for JavaFX observation and binding.
     *
     * @return observable characters read or displayed by the operation
     */
    public StringProperty textProperty() { return label.textProperty(); }
    /**
     * Reads characters read or displayed by the operation.
     *
     * @return characters read or displayed by the operation
     */
    public String getText() { return label.getText(); }
    /**
     * Updates characters read or displayed by the operation.
     *
     * @param value label displayed on the chip
     */
    public void setText(String value) { label.setText(value); }
    /**
     * Exposes whether the chip displays its remove action for JavaFX observation and binding.
     *
     * @return observable whether the chip displays its remove action
     */
    public BooleanProperty removableProperty() { return removable; }
    /**
     * Reports whether the chip displays its remove action.
     *
     * @return whether the chip displays its remove action
     */
    public boolean isRemovable() { return removable.get(); }
    /**
     * Updates whether the chip displays its remove action.
     *
     * @param value whether the chip offers a removal action
     */
    public void setRemovable(boolean value) { removable.set(value); }
    /**
     * Reads on remove.
     *
     * @return on remove
     */
    public EventHandler<ActionEvent> getOnRemove() { return remove.getOnAction(); }
    /**
     * Updates on remove.
     *
     * @param handler callback invoked when the event occurs
     */
    public void setOnRemove(EventHandler<ActionEvent> handler) { remove.setOnAction(handler); }
}
