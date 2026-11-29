package de.neitzel.fx.control;

import javafx.beans.NamedArg;
import javafx.beans.property.ObjectProperty;
import javafx.scene.control.Spinner;

/** Bounded integer input available directly in FXML, including immediate valid typing. */
public final class NonNegativeIntegerSpinner extends Spinner<Integer> {
    /**
     * Creates the non negative integer spinner with bound accepted by the target value or dimension, bound accepted by the target value or dimension.
     *
     * @param minimum bound accepted by the target value or dimension
     * @param maximum bound accepted by the target value or dimension
     * @param initialValue integer displayed by the spinner when created
     */
    public NonNegativeIntegerSpinner(
            @NamedArg(value = "minimum", defaultValue = "0") int minimum,
            @NamedArg(value = "maximum", defaultValue = "2147483647") int maximum,
            @NamedArg(value = "initialValue", defaultValue = "0") int initialValue) {
        super(minimum, maximum, initialValue);
        IntegerSpinners.configure(this, minimum, maximum, initialValue);
    }

    /** Writable property for DirectBinding; Spinner.valueProperty itself is read-only.
     * @return observable number
     */
    public ObjectProperty<Integer> numberProperty() {
        return getValueFactory().valueProperty();
    }

    /**
     * Reads number.
     *
     * @return number
     */
    public Integer getNumber() {
        return numberProperty().get();
    }

    /**
     * Updates number.
     *
     * @param value requested numeric value of the spinner
     */
    public void setNumber(Integer value) {
        numberProperty().set(value);
    }
}
