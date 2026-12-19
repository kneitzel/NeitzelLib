package de.neitzel.lib.nativegrid;

/** Conventional JavaBean row consumed by declarative columns. */
public final class StockItem {
    /** Stable row key. */
    private final long id;
    /** Title displayed by the caption column. */
    private final String title;
    /** Value read through the column ID fallback. */
    private final String code;
    /** Category used by the caption column's grouping attribute. */
    private final String department;

    /**
     * Creates the bean consumed by the ordinary FXML grid.
     * @param id stable row key
     * @param title displayed title
     * @param code displayed code
     * @param department grouping value
     */
    public StockItem(long id, String title, String code, String department) {
        this.id = id;
        this.title = title;
        this.code = code;
        this.department = department;
    }

    /**
     * Provides the bean key used for selection.
     * @return stable row key
     */
    public long getId() { return id; }

    /**
     * Provides the value for the caption column.
     * @return displayed title
     */
    public String getTitle() { return title; }

    /**
     * Provides the value for the ID-only code column.
     * @return displayed code
     */
    public String getCode() { return code; }

    /**
     * Provides the value used by the caption grouping.
     * @return grouping value
     */
    public String getDepartment() { return department; }
}
