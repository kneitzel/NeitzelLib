package de.neitzel.fx.view;

import lombok.Getter;
import lombok.Setter;

/**
 * A repeat element declared in a {@link BindingList}.
 * <p>
 * The element names the pane by {@code fx:id}, the Component class, and the collection
 * Attribute. The library keeps one Component child in that pane for each Model instance, in
 * list order.
 */
@Getter
@Setter
public class Repeat {

    /** Creates an instance of {@code Repeat}. */
    public Repeat() {}

    /**
     * The {@code fx:id} of the pane that holds the Component children.
     * @return javaFX container responsible for the controls
     * @param pane javaFX container responsible for the controls
     */
    private String pane;

    /**
     * The Component class name. Each element gets a new instance of that class.
     * @return the Component class name
     * @param component the Component class name
     */
    private String component;

    /**
     * The collection Attribute. The list holds the Model instances.
     * @return the collection Attribute
     * @param collection the collection Attribute
     */
    private String collection;

}
