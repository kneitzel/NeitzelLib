package de.neitzel.fx.view;

/** Configures row selection independently of querying and saved grid layouts. */
public enum RowSelectionMode {
    /** Disables selection of result rows. */
    NONE,
        /** Allows at most one selected row. */
        SINGLE,
        /** Allows multiple stable row keys to be selected. */
        MULTIPLE
}
