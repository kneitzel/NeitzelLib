package de.neitzel.lib.nativefx;

import de.neitzel.fx.control.TagChip;
import java.io.IOException;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.TextField;
import javafx.stage.Stage;

/** Displays input and echoes a submitted value through the library's tag control. */
public final class FxReferenceApp extends Application {

    /** Creates the application instance used by the JavaFX launcher. */
    public FxReferenceApp() {}

    /**
     * Loads the packaged view and opens a window that accepts text followed by Enter.
     *
     * @param stage the JavaFX primary stage
     * @throws IOException if the packaged view cannot be loaded
     */
    @Override
    public void start(Stage stage) throws IOException {
        var loader = new FXMLLoader(FxReferenceApp.class.getResource("Reference.fxml"));
        Parent root = loader.load();
        var input = (TextField) loader.getNamespace().get("input");
        var tag = (TagChip) loader.getNamespace().get("tag");
        input.setOnAction(event -> {
            tag.setText(input.getText());
            System.out.println("Submitted: " + tag.getText());
            stage.close();
        });
        stage.setTitle("NeitzelLib Native FX");
        stage.setScene(new Scene(root, 360, 120));
        stage.show();
        input.requestFocus();
    }
}
