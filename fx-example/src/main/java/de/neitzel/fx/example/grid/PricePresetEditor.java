package de.neitzel.fx.example.grid;

import de.neitzel.fx.grid.filter.*;
import de.neitzel.grid.*;

import javafx.beans.property.*;
import javafx.fxml.*;
import javafx.scene.Parent;
import javafx.scene.control.TextField;

import java.io.IOException;
import java.math.BigDecimal;

/** Custom FXML editor emitting the portable numeric condition, executable on both backends. */
public final class PricePresetEditor implements FilterEditor {

    /** Creates an instance of {@code PricePresetEditor}. */
    public PricePresetEditor() {}

    /** FXML-injected {@code TextField} for Upper bound used by the current operation. */
    @FXML private TextField maximum;
    /** Root node of the owned presentation or layout subtree. */
    private Parent root;
    /** Column definition or identifier for the target value. */
    private String column;
    /** Feedback describing an invalid editor draft. */
    private final ReadOnlyStringWrapper validation = new ReadOnlyStringWrapper("");

    /**
     * Loads the price-preset FXML and initializes its controller from the active editor context.
     *
     * @param context context in which the operation resolves its inputs
     * @return configured price-preset editor loaded from FXML
     */
    public static PricePresetEditor load(FilterEditorContext context) {
        try {
            var loader =
                    new FXMLLoader(PricePresetEditor.class.getResource("PricePresetEditor.fxml"));
            Parent root = loader.load();
            PricePresetEditor editor = loader.getController();
            editor.root = root;
            editor.column = context.columnId();
            if (context.committed() instanceof NumericFilter n)
                editor.maximum.setText(n.operand().toPlainString());
            editor.maximum.textProperty().addListener((o, a, b) -> editor.validate());
            editor.validate();
            return editor;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load price preset", e);
        }
    }

    /** Validates the current draft for the filter popup. */
    private void validate() {
        try {
            draft();
            validation.set("");
        } catch (RuntimeException e) {
            validation.set(
                    "Enter an exact price with at most two decimal places (0–9,999,999,999.99)");
        }
    }

    /**
     * Builds a filter condition from the selected price preset.
     *
     * @return a filter condition from the selected price preset
     */
    public FilterCondition draft() {
        var price =
                new BigDecimal(maximum.getText()).setScale(2, java.math.RoundingMode.UNNECESSARY);
        if (price.signum() < 0 || price.precision() > 12)
            throw new IllegalArgumentException("Price outside domain");
        return new NumericFilter(column, NumericFilter.Operator.LESS_OR_EQUAL, price, null);
    }

    /**
     * Exposes top-level object from which traversal begins.
     *
     * @return top-level object from which traversal begins
     */
    public Parent view() {
        return root;
    }

    /**
     * Exposes validation message for JavaFX observation and binding.
     *
     * @return observable validation message
     */
    public ReadOnlyStringProperty validationMessageProperty() {
        return validation.getReadOnlyProperty();
    }

    /** Releases the resources owned by {@code PricePresetEditor}. */
    public void close() {}
}
