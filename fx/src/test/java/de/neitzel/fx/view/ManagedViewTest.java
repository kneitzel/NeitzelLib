package de.neitzel.fx.view;

import de.neitzel.fx.view.fixture.Address;
import de.neitzel.fx.view.fixture.Host;
import de.neitzel.fx.view.fixture.Person;
import de.neitzel.fx.view.fixture.Visit;
import de.neitzel.fx.view.managed.ViewController;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Exercises managed view through its observable behavior and failure cases. */
class ManagedViewTest {

    /** Creates the ManagedViewTest fixture. */
    ManagedViewTest() {}

    /**
     * Starts the JavaFX toolkit before exercising the fixture.
     *
     * @throws InterruptedException if the waiting thread is interrupted
     */
    @BeforeAll
    static void start() throws InterruptedException {
        FxThread.start();
    }

    /**
     * Verifies that the implementation shares view model within context and closes only the requested view.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Tag("FX-01")
    @Test
    void sharesViewModelWithinContextAndClosesOnlyTheRequestedView() throws Exception {
        FxThread.onFx(() -> {
            var model = new Person("Ada");
            var injection = new TestViews();
            try (var models = new ViewModelContext(); var otherModels = new ViewModelContext()) {
                var first = ViewLoader.loadWithDependencies(fxml("managed-view.fxml"), model, injection, models);
                var second = ViewLoader.loadWithDependencies(fxml("managed-view.fxml"), model, injection, models);
                var other = ViewLoader.loadWithDependencies(fxml("managed-view.fxml"), model, injection, otherModels);
                assertSame(first.getViewModel(), second.getViewModel());
                assertNotSame(first.getViewModel(), other.getViewModel());

                var firstInput = field(first.getRoot(), "#name");
                var secondInput = field(second.getRoot(), "#name");
                assertNotSame(firstInput, secondInput);
                var firstController = (ViewController) firstInput.getUserData();
                var secondController = (ViewController) secondInput.getUserData();
                assertNotSame(firstController, secondController);

                firstInput.setText("Grace");
                assertEquals("Grace", secondInput.getText());
                first.close();
                first.close();

                firstInput.setText("Detached");
                assertEquals("Grace", model.getName());
                secondInput.setText("Lin");
                assertEquals("Lin", model.getName());
                assertEquals("Detached", firstInput.getText());
                assertEquals(1, firstController.getCloseCount());
                assertEquals(0, secondController.getCloseCount());
                models.close();

                secondInput.setText("Also detached");
                assertEquals("Lin", model.getName());
                assertEquals(1, secondController.getCloseCount());
                assertThrows(IllegalStateException.class,
                        () -> ViewLoader.loadWithDependencies(fxml("managed-view.fxml"), model, injection, models));
            }
        });
    }

    /**
     * Checks that failed binding closes controller and rolls back earlier binding.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Tag("FX-02")
    @Test
    void failedBindingClosesControllerAndRollsBackEarlierBinding() throws Exception {
        FxThread.onFx(() -> {
            var model = new Person("Ada");
            var injection = new TestViews();
            try (var models = new ViewModelContext()) {
                var registry = injection.findService(ViewController.Registry.class).orElseThrow();
                assertThrows(IllegalStateException.class,
                        () -> ViewLoader.loadWithDependencies(fxml("managed-invalid.fxml"), model, injection, models));
                var abandoned = registry.getLastCreated();
                assertEquals(1, abandoned.getCloseCount());
                assertNull(abandoned.getInput().getOnAction());
                abandoned.getInput().setText("Detached");
                assertEquals("Ada", model.getName());

                var loaded = ViewLoader.loadWithDependencies(fxml("managed-view.fxml"), model, injection, models);
                field(loaded.getRoot(), "#name").setText("Working");
                assertEquals("Detached", abandoned.getInput().getText());
                assertEquals("Working", model.getName());
            }
        });
    }

    /**
     * Verifies that the implementation opens a component directly and detaches only its own bindings.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Test
    void opensAComponentDirectlyAndDetachesOnlyItsOwnBindings() throws Exception {
        FxThread.onFx(() -> {
            var model = new Address("Main");
            var services = new TestViews();
            var type = de.neitzel.fx.view.component.AddressForm.class;
            try (var models = new ViewModelContext()) {
                var first = ViewLoader.loadComponentWithDependencies(type, model, services, models);
                var second = ViewLoader.loadComponentWithDependencies(type, model, services, models);
                assertSame(first.getViewModel(), second.getViewModel());
                var input = field(first.getRoot(), "#streetField");
                input.setText("Shared");
                assertEquals("Shared", field(second.getRoot(), "#streetField").getText());
                first.close();
                input.setText("Detached");
                assertEquals("Shared", model.getStreet());
            }
        });
    }

    /**
     * Checks that removing a repeat child detaches its bindings.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Test
    void removingARepeatChildDetachesItsBindings() throws Exception {
        FxThread.onFx(() -> {
            var person = new Person("Ada");
            var first = new Address("Main");
            var second = new Address("Water");
            person.setAddresses(new ArrayList<>(List.of(first, second)));
            try (var models = new ViewModelContext()) {
                var context = new TestViews();
                var loaded = ViewLoader.loadWithDependencies(fxml("repeat-addresses.fxml"), person, context, models);
                var pane = (VBox) loaded.getRoot().lookup("#addressPane");
                var detached = field(pane.getChildren().getFirst(), "#streetField");
                var active = field(pane.getChildren().getLast(), "#streetField");
                person.getAddresses().removeFirst();
                detached.setText("Detached");
                active.setText("Still active");
                assertEquals("Main", first.getStreet());
                assertEquals("Still active", second.getStreet());

                loaded.close();
                person.getAddresses().add(new Address("New"));
                assertEquals(0, pane.getChildren().size());
                active.setText("Also detached");
                assertEquals("Still active", second.getStreet());
            }
        });
    }

    /**
     * Checks that removing a table row detaches its bindings.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Test
    void removingATableRowDetachesItsBindings() throws Exception {
        FxThread.onFx(() -> {
            var host = new Host();
            var visit = new Visit("Main", "Darmstadt");
            host.setVisits(new ArrayList<>(List.of(visit)));
            try (var models = new ViewModelContext()) {
                var context = new TestViews();
                var loaded = ViewLoader.loadWithDependencies(fxml("show-visits.fxml"), host, context, models);
                var table = (Table) loaded.getRoot().lookup("#visitsTable");
                var scroll = (ScrollPane) table.lookup("." + Table.SCROLL_STYLE);
                var input = field(scroll.getContent(), "#streetField");
                host.getVisits().clear();
                input.setText("Detached");
                assertEquals("Main", visit.getStreet());

                loaded.close();
                host.getVisits().add(visit);
                assertEquals(0, ((VBox) scroll.getContent()).getChildren().size());
            }
        });
    }

    /**
     * Resolves the FXML resource for the managed view fixture.
     *
     * @param path location or hierarchy used to identify the target
     * @return the FXML resource for the managed view fixture
     */
    private static URL fxml(String path) {
        return ManagedViewTest.class.getResource(path);
    }

    /**
     * Locates the view field used in a managed-lifetime assertion.
     *
     * @param root top-level object from which traversal begins
     * @param id identifier used to look up this entry
     * @return the view field used in a managed-lifetime assertion
     */
    private static TextField field(javafx.scene.Node root, String id) {
        return (TextField) root.lookup(id);
    }
}
