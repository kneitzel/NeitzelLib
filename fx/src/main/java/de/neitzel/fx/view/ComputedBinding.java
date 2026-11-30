package de.neitzel.fx.view;

import lombok.Getter;
import lombok.Setter;

/**
 * A Computed binding declared in FXML.
 * <p>
 * The element names the control by {@code fx:id}, the control property, and a no-argument
 * method on the Controller. The method value uses a {@code #method} prefix, such as
 * {@code #workingAge}. The method may read the Controller's fields. Its result is written to
 * the control property. The method does not write the Model.
 */
@Getter
@Setter
public class ComputedBinding {

    /** Creates an instance of {@code ComputedBinding}. */
    public ComputedBinding() {}

    /**
     * The {@code fx:id} of the control that receives the method result.
     * @return target control identifier or node used by the binding
     * @param control target control identifier or node used by the binding
     */
    private String control;

    /**
     * The control property that receives the method result, such as {@code text}.
     * @return named attribute or observable endpoint used in the operation
     * @param property named attribute or observable endpoint used in the operation
     */
    private String property;

    /**
     * The Controller method, written as {@code #method}.
     * @return method selected for the reflected invocation
     * @param method method selected for the reflected invocation
     */
    private String method;

}
