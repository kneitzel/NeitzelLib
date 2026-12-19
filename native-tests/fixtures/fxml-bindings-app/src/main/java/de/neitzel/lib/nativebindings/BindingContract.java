package de.neitzel.lib.nativebindings;

import de.neitzel.fx.view.DataGrid;
import de.neitzel.fx.view.ViewDependencies;
import de.neitzel.fx.view.ViewLoader;
import de.neitzel.fx.view.ViewModelContext;
import de.neitzel.fx.view.ViewObject;
import de.neitzel.lib.nativebindings.generated.GeneratedNoteViewModel;
import de.neitzel.lib.nativebindings.model.ExternalRow;
import de.neitzel.lib.nativebindings.model.Person;
import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import us.hebi.graalvm.reachability.annotations.ReachableFxResources;

/** Exercises the packaged view through the public FX runtime on a real JavaFX application thread. */
@ReachableFxResources(value = "/de/neitzel/lib/nativebindings/*.fxml", condition = Object.class)
public final class BindingContract {

    /** Prevents construction of this command-line entry point. */
    private BindingContract() {}

    /**
     * Starts JavaFX, exercises the loaded view and propagates any failure to the process.
     * @param args command-line arguments unused by the fixture
     * @throws InterruptedException if waiting for JavaFX is interrupted
     * @throws ExecutionException if the view or its behavior failed
     */
    public static void main(String[] args) throws InterruptedException, ExecutionException {
        var contract = new FutureTask<>(() -> {
            checkView();
            return checkExternalRecord();
        });
        Platform.startup(() -> {
            Platform.setImplicitExit(false);
            Platform.runLater(contract);
        });
        try {
            contract.get().toCompletableFuture().get();
            System.out.println("FXML binding contract passed");
        } finally {
            Platform.exit();
        }
    }

    /** Opens the views and exercises FXML-loaded controls against the same external Model. */
    private static void checkView() {
        var model = new Person();
        var stage = new Stage();
        var dependencies = new Objects();
        try (var context = new ViewModelContext()) {
            var desk = ViewLoader.loadWithDependencies(
                    BindingContract.class.getResource("Desk.fxml"), model, dependencies, context);
            var visits = ViewLoader.loadWithDependencies(
                    BindingContract.class.getResource("Visits.fxml"), model, dependencies, context);
            var root = new VBox(desk.getRoot(), visits.getRoot());
            stage.setScene(new Scene(root));
            stage.show();

            var name = (TextField) root.lookup("#name");
            var greeting = (Label) root.lookup("#greeting");
            var observedName = (Label) root.lookup("#observedName");
            var echo = (Label) root.lookup("#plainEcho");
            echo.textProperty().bind(name.textProperty());
            var age = (TextField) root.lookup("#age");
            var addVisit = (Button) root.lookup("#addVisit");
            require("From the dependency".equals(((Label) root.lookup("#dependencyLabel")).getText()),
                    "FXML include loads from the separate Model JAR");
            require("Ada".equals(name.getText()), "initial external Model value");
            require("Ada".equals(observedName.getText()), "initial read-only ViewModel property");
            require("Oak".equals(((Label) root.lookup("#home")).getText()), "nested read-only binding");
            require("Hello Ada".equals(greeting.getText()), "initial computed greeting");
            require(addVisit.isDisabled(), "command initially disabled");

            ((Button) root.lookup("#rename")).fire();
            require("Bea".equals(model.getName()), "FXML handler propagated to the inherited Model setter");
            require("Hello Bea".equals(greeting.getText()), "computed greeting follows the editor");
            require("Bea".equals(observedName.getText()), "read-only ViewModel property notifies the view");
            require("Bea".equals(echo.getText()), "directly wired JavaFX property follows the editor");
            require(!addVisit.isDisabled(), "command enabled after name changes");
            require("age 36".equals(age.getText()), "age converted toward the control");
            age.setText("invalid");
            require(model.getAge() == 36, "invalid age leaves the Model unchanged");
            age.setText("age 41");
            require(model.getAge() == 41, "valid age propagates to the Model");
            addVisit.fire();
            require(model.getVisits().size() == 2, "command adds a visit");
            require(showsCedar((Parent) root.lookup("#visits")), "repeat adds a new component");
            require(showsCedar((Parent) root.lookup("#table")), "table adds a new row");

            echo.textProperty().unbind();
            desk.close();
            name.setText("Detached");
            require("Bea".equals(model.getName()), "closed View no longer writes to the Model");
            require("Hello Bea".equals(greeting.getText()), "closed View no longer recomputes");
            require(addVisit.getOnAction() == null, "closed View releases command action");
            checkGeneratedModel(context, dependencies);
        } finally {
            stage.close();
        }
    }

    /**
     * Observes a newly created row through its rendered Label.
     * @param rows control containing the row nodes
     * @return whether the new visit is visible
     */
    private static boolean showsCedar(Parent rows) {
        return rows.lookupAll("#visitStreet").stream()
                .map(Label.class::cast)
                .anyMatch(label -> "Cedar".equals(label.getText()));
    }

    /**
     * Loads a column and key based on accessors on the external immutable Record.
     * @return completion of the asynchronous query and its assertions
     * @throws IOException if the declarative grid cannot load
     */
    private static CompletionStage<Void> checkExternalRecord() throws IOException {
        var row = new ExternalRow(7, "Quince");
        var loader = new FXMLLoader(BindingContract.class.getResource("ExternalGrid.fxml"));
        loader.getNamespace().put("rows", FXCollections.observableArrayList(row));
        DataGrid<Integer, ExternalRow> grid = loader.load();
        var checked = new CompletableFuture<Void>();
        grid.loadAsync().whenComplete((ignored, failure) -> Platform.runLater(() -> {
            try (grid) {
                if (failure != null) {
                    throw new IllegalStateException("grid query failed", failure);
                }
                require(grid.stateProperty().get().result().rows().getFirst().key() == 7,
                        "grid reads the external record key");
                require(grid.groupingColumns().contains("caption"),
                        "grid groups by the declared column id");
                require("Quince".equals(grid.getColumns().getFirst().getValue(row)),
                        "grid reads the external record column");
            } catch (RuntimeException | AssertionError error) {
                checked.completeExceptionally(error);
                return;
            }
            checked.complete(null);
        }));
        return checked;
    }

    /**
     * Verifies that generated registry metadata and FXML metadata work in the same process.
     * @param context context owning the view
     * @param dependencies application factories
     */
    private static void checkGeneratedModel(ViewModelContext context, ViewDependencies dependencies) {
        var note = new GeneratedNote();
        try (var view = ViewLoader.loadWithDependencies(
                BindingContract.class.getResource("Note.fxml"), note, dependencies, context)) {
            require(view.getViewModel() instanceof GeneratedNoteViewModel, "generated registry selects the adapter");
            var editor = (TextField) view.getRoot().lookup("#note");
            require("Draft".equals(editor.getText()), "generated Model initializes the editor");
            editor.setText("Complete");
            require("Complete".equals(note.getText()), "generated Model receives edits");
        }
    }

    /**
     * Makes failed observable behavior fail the process.
     * @param condition whether the required behavior was observed
     * @param behavior expected behavior
     */
    private static void require(boolean condition, String behavior) {
        if (!condition) {
            throw new AssertionError(behavior);
        }
    }

    /** Supplies only the fixture objects through application-owned factories. */
    private static final class Objects implements ViewDependencies {

        /** Creates the fixture adapter. */
        private Objects() {}

        /** {@inheritDoc} */
        @Override
        public boolean isComponent(Class<?> type) {
            return type == VisitRow.class;
        }

        /** {@inheritDoc} */
        @Override
        public <T> Optional<T> findService(Class<T> type) {
            return type == AgeConverter.class ? Optional.of(type.cast(new AgeConverter())) : Optional.empty();
        }

        /** {@inheritDoc} */
        @Override
        public <T> ViewObject<T> createViewObject(Class<T> type) {
            if (type == DeskController.class) {
                return new ViewObject<>(type.cast(new DeskController()), () -> {});
            }
            if (type == VisitRow.class) {
                return new ViewObject<>(type.cast(new VisitRow()), () -> {});
            }
            throw new IllegalArgumentException("Unmapped fixture type: " + type.getName());
        }
    }
}
