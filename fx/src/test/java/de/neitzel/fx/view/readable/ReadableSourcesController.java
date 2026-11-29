package de.neitzel.fx.view.readable;

import de.neitzel.fx.view.Converter;
import de.neitzel.fx.view.ViewModel;
import de.neitzel.fx.view.ViewModelClass;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import lombok.Getter;

/** Controller and presentation state for the read-only DirectBinding fixture. */

@ViewModelClass(ReadableSourcesController.Sources.class)
public class ReadableSourcesController {

    /** Sources include a JavaFX binding, a read-only property, and an observable-typed accessor. */
    public static class Sources extends ViewModel {
        /** Explicit expansion decisions indexed by group path. */
        @Getter
        private final ObservableList<String> choices = FXCollections.observableArrayList();
        /** Observed evaluations of the fixture's readable source. */
        @Getter
        private int evaluations;
        /** Sample control demonstrating this presentation state in the theme gallery. */
        private final BooleanBinding disabled = Bindings.createBooleanBinding(() -> {
            evaluations++;
            return choices.isEmpty();
        }, choices);
        /** Human-readable label displayed for the content. */
        private final ReadOnlyStringWrapper title = new ReadOnlyStringWrapper("First");

        /**
         * Initializes the sources fixture for {@code ReadableSourcesController}.
         *
         * @param model application object represented by the view or result row
         */
        public Sources(Object model) {
            super(model);
        }

        /**
         * Exposes sample control demonstrating this presentation state in the theme gallery for JavaFX observation and binding.
         *
         * @return observable sample control demonstrating this presentation state in the theme gallery
         */
        public BooleanBinding disabledProperty() {
            return disabled;
        }

        /**
         * Exposes human-readable label displayed for the content for JavaFX observation and binding.
         *
         * @return observable human-readable label displayed for the content
         */
        public ReadOnlyStringProperty titleProperty() {
            return title.getReadOnlyProperty();
        }

        /**
         * Exposes observable title for JavaFX observation and binding.
         *
         * @return observable observable title
         */
        public ObservableValue<String> observableTitleProperty() {
            return title;
        }

        /**
         * Updates human-readable label displayed for the content.
         *
         * @param value new text published by the test view model
         */
        public void setTitle(String value) {
            title.set(value);
        }
    }

    /** A display-only converter, with an invalid title for testing Message reporting. */

    public static class Caption implements Converter {
        /** {@inheritDoc} */
        @Override
        public Object toControlValue(Object value) {
            if ("".equals(value)) {
                throw new IllegalArgumentException("Caption is required");
            }
            return "Caption: " + value;
        }
    }
}
