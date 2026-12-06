package de.neitzel.lib.nativebindings;

import de.neitzel.fx.view.ViewModelClass;
import javafx.fxml.FXML;
import javafx.scene.control.TextField;

/** Applies a name change through a private FXML-injected field and handler. */
@ViewModelClass(DeskViewModel.class)
public final class DeskController {

    /** Editor injected by FXMLLoader. */
    @FXML
    private TextField name;

    /** Creates the controller for the fixture. */
    public DeskController() {}

    /**
     * Supplies the computed label from the current input.
     * @return text computed from the editor
     */
    public String greeting() {
        return "Hello " + name.getText();
    }

    /** Edits the text input through the ordinary FXML action. */
    @FXML
    private void rename() {
        name.setText("Bea");
    }
}
