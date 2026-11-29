package de.neitzel.fx.grid.filter;

import de.neitzel.grid.FilterCondition;

import javafx.beans.property.ReadOnlyStringProperty;
import javafx.scene.Parent;

/** Fresh per session; controllers own drafts only. Null draft explicitly clears the filter. */
public interface FilterEditor extends AutoCloseable {
    /**
     * Exposes the JavaFX node that edits this condition.
     *
     * @return the JavaFX node that edits this condition
     */
    Parent view();

    /**
     * Exposes validation message for JavaFX observation and binding.
     *
     * @return observable validation message
     */
    ReadOnlyStringProperty validationMessageProperty();

    /** Throws an actionable IllegalArgumentException for invalid input; never mutates a query.
     * @return condition represented by the current editor inputs
     */
    FilterCondition draft();

    /**
     * Checks whether a child chooser is open inside the filter editor.
     *
     * @return whether a child chooser is open inside the filter editor
     */
    default boolean nestedPopupShowing() {
        return false;
    }

    /** Dismisses the editor's active child chooser. */
    default void closeNestedPopup() {}

    /** {@inheritDoc} */
    @Override
    void close();
}
