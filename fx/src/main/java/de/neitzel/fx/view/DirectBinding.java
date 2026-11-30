package de.neitzel.fx.view;

import lombok.Getter;
import lombok.Setter;

/**
 * A Direct binding declared in FXML.
 * <p>
 * The element names the control by {@code fx:id}, the control property, the Path, and the
 * direction, and an optional Converter class. A Path of one name is that Attribute of this
 * View's ViewModel. Further names step into the ViewModel of a Complex attribute, and the
 * direction applies to the last name. When that last name is complex, the control receives the
 * Model instance behind the ViewModel. Direction values are {@code view}, {@code model}, and
 * {@code both}. The last segment of a {@code view} binding may also name a public
 * {@code xxxProperty()} accessor returning a read-only observable. The Converter value is the
 * class name. The container creates that class.
 */
@Getter
@Setter
public class DirectBinding {

    /** Creates an instance of {@code DirectBinding}. */
    public DirectBinding() {}

    /**
     * The {@code fx:id} of the control.
     * @return target control identifier or node used by the binding
     * @param control target control identifier or node used by the binding
     */
    private String control;

    /**
     * The control property, such as {@code text}.
     * @return named attribute or observable endpoint used in the operation
     * @param property named attribute or observable endpoint used in the operation
     */
    private String property;

    /**
     * The Path. One name is an Attribute of this View's ViewModel.
     * @return location or hierarchy used to identify the target
     * @param path location or hierarchy used to identify the target
     */
    private String path;

    /**
     * The direction: {@code view}, {@code model}, or {@code both}.
     * @return requested ordering or movement direction
     * @param direction requested ordering or movement direction
     */
    private String direction;

    /**
     * The Converter class name, or {@code null} when values pass through.
     * @return converter bridging model and view values
     * @param converter converter bridging model and view values
     */
    private String converter;

}
