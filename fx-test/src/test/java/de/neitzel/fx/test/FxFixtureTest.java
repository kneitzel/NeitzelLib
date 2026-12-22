package de.neitzel.fx.test;

import de.neitzel.fx.view.ViewDependencies;
import de.neitzel.fx.view.ViewObject;
import java.util.Optional;
import java.io.IOException;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import lombok.Getter;
import lombok.Setter;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Exercises fx fixture through its observable behavior and failure cases. */
@FxTest
public class FxFixtureTest {

    /** Creates the FxFixtureTest fixture. */
    public FxFixtureTest() {}

    /**
     * Propagates an FX error, reports a named timeout and remains usable afterwards.
     *
     * @param fx JavaFX fixture
     * @throws Exception if a fixture action fails unexpectedly
     */
    @Tag("FIXTURE-01")
    @Test
    void reportsTheTimedOutConditionAndRemainsUsable(FxFixture fx) throws Exception {
        var cause = new AssertionError("scene callback failed");
        assertSame(cause, assertThrows(AssertionError.class, () -> fx.run(() -> { throw cause; })));
        var timeout = assertThrows(AssertionError.class, () -> fx.await("synthetic event never arrives", () -> false));
        assertEquals("Timed out waiting for synthetic event never arrives", timeout.getMessage());
        fx.await("toolkit available", Platform::isFxApplicationThread);
    }

    /** Supplies the person fixture for {@code FxFixtureTest}. */
    @Getter @Setter
    public static class Person {

        /** Creates the Person fixture. */
        public Person() {}

        /** Name used to resolve the requested entry. */
        private String name = "Ada";
    }

    /**
     * Checks that teardown detaches loaded views and reports unhandled callbacks.
     *
     * @param fx fixture owning the JavaFX thread and view lifecycle
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Tag("FIXTURE-02")
    @Test
    void teardownDetachesLoadedViewsAndReportsUnhandledCallbacks(FxFixture fx) throws Exception {
        var person = new Person();
        var nested = new FxFixture();
        var problem = new IllegalStateException("callback failed");
        nested.start();
        var view = nested.loadWithDependencies(getClass().getResource("name.fxml"), person, new ViewDependencies() {
            /** {@inheritDoc} */
            public boolean isComponent(Class<?> type) { return false; }
            /** {@inheritDoc} */
            public <T> Optional<T> findService(Class<T> type) { return Optional.empty(); }
            /** {@inheritDoc} */
            public <T> ViewObject<T> createViewObject(Class<T> type) {
                throw new AssertionError("Unexpected view type: " + type);
            }
        });
        var field = nested.call(() -> (TextField) view.getRoot());
        var stage = nested.call(() -> {
            assertEquals("Ada", field.getText());
            field.setText("Lin");
            assertEquals("Lin", person.getName());
            var window = new Stage();
            window.setScene(new Scene(field));
            window.show();
            return window;
        });
        nested.run(() -> Platform.runLater(() -> { throw problem; }));
        assertSame(problem, assertThrows(AssertionError.class, nested::finish).getCause());

        fx.run(() -> {
            assertFalse(stage.isShowing());
            field.setText("Detached");
            assertEquals("Lin", person.getName());
        });
    }

    /**
     * Checks that nested calls propagate the original failure and cannot block the fx thread.
     *
     * @param fx fixture owning the JavaFX thread and view lifecycle
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Test
    void nestedCallsPropagateTheOriginalFailureAndCannotBlockTheFxThread(FxFixture fx) throws Exception {
        var problem = new IOException("failed");
        assertSame(problem, assertThrows(IOException.class, () -> fx.run(() -> {
            assertTrue(fx.call(Platform::isFxApplicationThread));
            assertThrows(IllegalStateException.class, () -> fx.await("next pulse", () -> false));
            throw problem;
        })));
    }
}
