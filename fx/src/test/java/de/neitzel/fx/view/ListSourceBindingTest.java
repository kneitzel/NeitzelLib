package de.neitzel.fx.view;

import de.neitzel.fx.control.AutoCompleteTextField;
import java.util.Map;
import javafx.beans.property.ListProperty;
import javafx.beans.property.SimpleListProperty;
import javafx.collections.FXCollections;
import javafx.scene.control.ComboBox;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Exercises list source binding through its observable behavior and failure cases. */
class ListSourceBindingTest {

    /** Creates the ListSourceBindingTest fixture. */
    ListSourceBindingTest() {}

    /** Supplies the tags fixture for {@code ListSourceBindingTest}. */
    public static class Tags {

        /** Creates the Tags fixture. */
        public Tags() {}

        /**
         * Observable tags exposed to JavaFX bindings.
         * The public property is writable and is observed on the JavaFX application thread.
         */
        private final ListProperty<String> tags =
                new SimpleListProperty<>(FXCollections.observableArrayList("First"));
        public ListProperty<String> tagsProperty() { return tags; }
    }

    /**
     * Initializes JavaFX for the test class.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @BeforeAll static void toolkit() throws Exception { DataGridTest.start(); }

    /**
     * Checks that view binding tracks equal list replacement and restores the previous items.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Test void viewBindingTracksEqualListReplacementAndRestoresThePreviousItems() throws Exception {
        DataGridTest.fx(() -> {
            var model = new Tags();
            var combo = new ComboBox<String>();
            var previous = combo.getItems();
            var binding = new DirectBinding();
            binding.setControl("combo");
            binding.setProperty("items");
            binding.setPath("tags");
            binding.setDirection("view");
            try (var models = new ViewModelContext(); var lifetime = new ViewLifetime(models)) {
                DirectBindingApplier.apply(Map.of("combo", combo), model, binding,
                        new ViewInstances(new TestViews()), lifetime);
                assertSame(model.tags.get(), combo.getItems());
                var replacement = FXCollections.observableArrayList("First");
                model.tags.set(replacement);
                assertSame(replacement, combo.getItems());
                model.tags.set(null);
                assertNull(combo.getItems());
            }
            assertSame(previous, combo.getItems());
            model.tags.set(FXCollections.observableArrayList("Detached"));
            assertSame(previous, combo.getItems());
        });
    }

    /**
     * Checks that ordinary java fx binding returns to fixed suggestions on unbind.
     *
     * @throws Exception if a fixture action fails or its result cannot be obtained
     */
    @Test void ordinaryJavaFxBindingReturnsToFixedSuggestionsOnUnbind() throws Exception {
        DataGridTest.fx(() -> {
            var field = new AutoCompleteTextField();
            field.getSuggestions().add("Fixed");
            var model = new Tags();
            field.suggestionsSourceProperty().bind(model.tags);
            assertSame(model.tags.get(), field.getSuggestionsSource());
            field.suggestionsSourceProperty().unbind();
            assertNull(field.getSuggestionsSource());
            model.tags.set(FXCollections.observableArrayList("Detached"));
            assertNull(field.getSuggestionsSource());
            assertEquals(java.util.List.of("Fixed"), field.getSuggestions());
        });
    }
}
