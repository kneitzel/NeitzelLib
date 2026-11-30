package de.neitzel.fx.view.computed;

import javafx.fxml.FXML;
import javafx.scene.control.TextField;

/**
 * Controller that derives a label from the name field and does not write the model.
 */

public class WorkingAgeController {

    /** Creates the WorkingAgeController fixture. */
    public WorkingAgeController() {}

    /**
     * The name field a computed binding reads.
     */
    @FXML
    private TextField nameField;

    /**
     * Returns a literal chosen from the current name field.
     *
     * @return the value written to the label
     */
    public String workingAge() {
        if ("Ada".equals(nameField.getText())) {
            return "initial-age";
        }
        if ("Grace".equals(nameField.getText())) {
            return "typed-age";
        }
        return "model-age";
    }
}
