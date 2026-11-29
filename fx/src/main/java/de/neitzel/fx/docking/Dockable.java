package de.neitzel.fx.docking;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.scene.Node;
import lombok.Getter;
import lombok.Setter;
import java.util.function.Supplier;

import java.util.Objects;

/** Existing live content with stable identity and bindable tab presentation. */
public final class Dockable {
    /**
     * Whether this dockable must remain in the main workspace.
     * @return whether this dockable must remain in the main workspace
     * @param mainWindowOnly whether this dockable must remain in the main workspace
     */
    @Getter @Setter private boolean mainWindowOnly;
    /**
     * Identifier used to look up this entry.
     * @return identifier used to look up this entry
     */
    @Getter private final DockableId id;
    /**
     * User interface content associated with the dockable.
     * @return user interface content associated with the dockable
     */
    @Getter private final Node content;
    /**
     * Node that should receive keyboard focus when content is activated.
     * @return node that should receive keyboard focus when content is activated
     * @param focusTarget node that should receive keyboard focus when content is activated
     */
    @Getter @Setter private Supplier<? extends Node> focusTarget;
    /**
     * Cleanup callback for prepared content discarded before attachment.
     * @return cleanup callback for prepared content discarded before attachment
     * @param onDiscarded cleanup callback for prepared content discarded before attachment
     */
    @Getter @Setter private Runnable onDiscarded;
    /**
     * Asynchronous decision consulted before removing the content.
     * @return asynchronous decision consulted before removing the content
     * @param closeCheck asynchronous decision consulted before removing the content
     */
    @Getter @Setter private CloseCheck closeCheck;
    /**
     * Cleanup callback invoked after committed closure.
     * @return cleanup callback invoked after committed closure
     * @param onClosed cleanup callback invoked after committed closure
     */
    @Getter @Setter private Runnable onClosed;
    /** Human-readable label displayed for the content. */
    private final StringProperty title = new SimpleStringProperty(this, "title", "");
    /** Text identifying a dockable to accessibility tools. */
    private final StringProperty accessibleName = new SimpleStringProperty(this, "accessibleName", "");
    /** Graphic representing the action or content. */
    private final ObjectProperty<Node> icon = new SimpleObjectProperty<>(this, "icon");

    /**
     * Creates the dockable with identifier used to look up this entry, user interface content associated with the dockable.
     *
     * @param id identifier used to look up this entry
     * @param content user interface content associated with the dockable
     */
    public Dockable(DockableId id, Node content) {
        this.id = Objects.requireNonNull(id, "id");
        this.content = Objects.requireNonNull(content, "content");
    }

    /** Name spoken for an icon-only tab; tabs with visible text use their title.
     * @return observable text identifying a dockable to accessibility tools
     */
    public StringProperty accessibleNameProperty() { return accessibleName; }
    /**
     * Reads text identifying a dockable to accessibility tools.
     *
     * @return text identifying a dockable to accessibility tools
     */
    public String getAccessibleName() { return accessibleName.get(); }
    /**
     * Updates text identifying a dockable to accessibility tools.
     *
     * @param value label exposed to assistive technology
     */
    public void setAccessibleName(String value) { accessibleName.set(value); }

    /**
     * Exposes human-readable label displayed for the content for JavaFX observation and binding.
     *
     * @return observable human-readable label displayed for the content
     */
    public StringProperty titleProperty() { return title; }
    /**
     * Reads human-readable label displayed for the content.
     *
     * @return human-readable label displayed for the content
     */
    public String getTitle() { return title.get(); }
    /**
     * Updates human-readable label displayed for the content.
     *
     * @param value title of the dockable tab
     */
    public void setTitle(String value) { title.set(value); }
    /**
     * Exposes graphic representing the action or content for JavaFX observation and binding.
     *
     * @return observable graphic representing the action or content
     */
    public ObjectProperty<Node> iconProperty() { return icon; }
    /**
     * Reads graphic representing the action or content.
     *
     * @return graphic representing the action or content
     */
    public Node getIcon() { return icon.get(); }
    /**
     * Updates graphic representing the action or content.
     *
     * @param value graphic displayed with the dockable tab
     */
    public void setIcon(Node value) { icon.set(value); }
}
