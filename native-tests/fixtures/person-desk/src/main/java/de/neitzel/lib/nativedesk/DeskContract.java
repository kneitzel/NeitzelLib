package de.neitzel.lib.nativedesk;

import de.neitzel.fx.example.DeskApp;
import de.neitzel.fx.example.view.DeskController;
import de.neitzel.fx.view.ViewLoader;
import de.neitzel.fx.view.ViewModelContext;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import us.hebi.graalvm.reachability.annotations.ReachableFxResources;

import java.util.Objects;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Opens a real Person Desk with the application's DI context and executes its edit contract. */
@ReachableFxResources(value = "/de/neitzel/fx/example/view/*.fxml", condition = Object.class)
public final class DeskContract {

    /** Prevents construction of this executable entry point. */
    private DeskContract() {
    }

    /**
     * Runs the contract on the JavaFX thread and shuts down the toolkit.
     *
     * @param args unused command-line arguments
     * @throws Exception if the JavaFX operation fails or does not complete on time
     */
    public static void main(String[] args) throws Exception {
        var task = new FutureTask<Void>(() -> {
            checkDesk();
            return null;
        });
        Platform.startup(task);
        try {
            task.get(25, TimeUnit.SECONDS);
        } finally {
            Platform.exit();
        }
        System.out.println("Person Desk DI contract passed");
    }

    /** Opens the original FXML and checks Model, Computed and injected converter updates. */
    private static void checkDesk() {
        var person = DeskApp.sample();
        var stage = new Stage();
        try (var context = new ViewModelContext();
             var view = ViewLoader.loadWithDependencies(DeskController.class.getResource("Desk.fxml"),
                     person, DeskApp.dependencies(person), context)) {
            stage.setScene(new Scene(view.getRoot()));
            stage.show();
            var name = (TextField) view.getRoot().lookup("#nameField");
            var age = (TextField) view.getRoot().lookup("#ageField");
            var greeting = (Label) view.getRoot().lookup("#greetingLabel");

            requireEqual("initial name", "Ada Lovelace", name.getText());
            requireEqual("initial injected converter output", "years 36", age.getText());
            name.setText("Bea");
            requireEqual("Model name after edit", "Bea", person.getName());
            requireEqual("Computed greeting after edit", "Hello, Bea (36)", greeting.getText());

            age.setText("years 42");
            requireEqual("Model age after converter edit", 42, person.getAge());
            requireEqual("Computed greeting after converter edit", "Hello, Bea (42)", greeting.getText());
            age.setText("42");
            requireEqual("Model age after invalid converter edit", 42, person.getAge());
            requireEqual("converter validation source", "age", view.getViewModel().getLatestMessage().getSource());
            age.setText("years 43");
            requireEqual("Model age after correcting converter edit", 43, person.getAge());
            requireEqual("converter validation after correction", null, view.getViewModel().getLatestMessage());

            var home = view.getRoot().lookup("#homeForm");
            var heading = (Label) home.lookup("#headingLabel");
            requireEqual("setter-injected heading", "Address", heading.getText());
            var street = (TextField) home.lookup("#streetField");
            street.setText(" ");
            requireEqual("Model street after invalid edit", "Sample Street 1", person.getHome().getStreet());
            requireEqual("field-injected validation policy", "Street is required",
                    view.getViewModel().getLatestMessage().getText());
            street.setText(" New Road ");
            requireEqual("Model street after converter edit", "New Road", person.getHome().getStreet());
            requireEqual("street validation after correction", null, view.getViewModel().getLatestMessage());
        } finally {
            stage.close();
        }
    }

    /**
     * Checks one externally observable result.
     *
     * @param operation name of the operation under test
     * @param expected expected result
     * @param actual observed result
     * @throws AssertionError if the result differs
     */
    private static void requireEqual(String operation, Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(operation + ": expected " + expected + ", got " + actual);
        }
    }
}
