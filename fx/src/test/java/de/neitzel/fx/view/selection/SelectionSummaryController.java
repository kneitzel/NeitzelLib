package de.neitzel.fx.view.selection;

import de.neitzel.fx.view.DataGridSelection;
import de.neitzel.fx.view.ViewModelClass;
import javafx.beans.value.ObservableValue;

/** Supplies a read-only summary of the selected keys and available rows. */

@ViewModelClass(SelectionSummaryController.Summary.class)
public class SelectionSummaryController {

    /** Supplies the summary fixture for {@code SelectionSummaryController}. */
    public static class Summary {
        /** Text describing the selection received by the fixture controller. */
        private final ObservableValue<String> summary;

        /**
         * Initializes the summary fixture for {@code SelectionSummaryController}.
         *
         * @param selection grid selection observed by the fixture controller
         */
        public Summary(DataGridSelection<?, ?> selection) {
            summary = selection.selectionProperty().map(state ->
                    state.selectedKeys() + " · " + state.selectedElements().size() + " visible");
        }

        /**
         * Exposes text describing the selection received by the fixture controller for JavaFX observation and binding.
         *
         * @return observable text describing the selection received by the fixture controller
         */
        public ObservableValue<String> summaryProperty() {
            return summary;
        }
    }
}
