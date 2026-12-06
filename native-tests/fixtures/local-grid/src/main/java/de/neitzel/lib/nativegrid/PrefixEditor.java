package de.neitzel.lib.nativegrid;

import de.neitzel.fx.grid.filter.FilterEditor;
import de.neitzel.fx.grid.filter.FilterEditorContext;
import de.neitzel.grid.TextFilter;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.scene.Parent;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

/** Application filter component that edits a literal title prefix. */
final class PrefixEditor implements FilterEditor {
    /** Column receiving the drafted predicate. */
    private final String column;
    /** Draft operand controlled by the operator. */
    private final TextField input = new TextField();
    /** Editor container installed in the real grid popup. */
    private final VBox view = new VBox(input);
    /** Empty validation text for the built-in string domain. */
    private final SimpleStringProperty validation = new SimpleStringProperty("");

    /**
     * Creates one editor for a filter popup session.
     * @param context current filter and column metadata
     */
    PrefixEditor(FilterEditorContext context) {
        column = context.columnId();
        input.setId("prefix");
        if (context.committed() instanceof TextFilter filter) input.setText(filter.operand());
    }

    /** {@inheritDoc} */
    @Override public Parent view() { return view; }

    /** {@inheritDoc} */
    @Override public ReadOnlyStringProperty validationMessageProperty() { return validation; }

    /** {@inheritDoc} */
    @Override public TextFilter draft() {
        return input.getText().isEmpty() ? null
                : new TextFilter(column, TextFilter.Operator.STARTS_WITH, input.getText(), false);
    }

    /** {@inheritDoc} */
    @Override public void close() {}
}
