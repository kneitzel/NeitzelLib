package de.neitzel.fx.view;

import de.neitzel.fx.grid.filter.FilterColumn;
import de.neitzel.grid.*;

import lombok.Getter;
import lombok.Setter;

import java.lang.reflect.InvocationTargetException;
import java.math.BigDecimal;

/** Declarative column shared by rendering, local queries, filters, grouping and saved setups. */
@Getter
@Setter
public final class DataGridColumn {

    /** Creates an instance of {@code DataGridColumn}. */
    public DataGridColumn() {}

    /**
     * Identifier used to look up this entry.
     * @return identifier used to look up this entry
     * @param id identifier used to look up this entry
     */
    private String id;
    /**
     * Column or tab header targeted by the interaction.
     * @return column or tab header targeted by the interaction
     * @param header column or tab header targeted by the interaction
     */
    private String header;
    /**
     * Property key to read from the model or native element.
     * @return property key to read from the model or native element
     * @param attribute property key to read from the model or native element
     */
    private String attribute;
    /**
     * Model attribute used as the column's typed grouping value.
     * @return model attribute used as the column's typed grouping value
     * @param groupAttribute model attribute used as the column's typed grouping value
     */
    private String groupAttribute;

    /**
     * Mapping used to produce display labels for grouping values.
     * @return mapping used to produce display labels for grouping values
     */
    @Setter(lombok.AccessLevel.NONE)
    private final java.util.Map<String, String> groupLabels = new java.util.LinkedHashMap<>();

    /** Adds one FXML group label whose key can contain spaces, paths or other non-name characters.
     * @param column column definition or identifier for the target value
     * @param entry application model or mapped entry supplied to this operation
     */
    public static void setGroupLabel(DataGridColumn column, javafx.util.Pair<String, String> entry) {
        column.groupLabels.put(java.util.Objects.requireNonNull(entry.getKey(), "group key"),
                java.util.Objects.requireNonNull(entry.getValue(), "group label"));
    }

    /**
     * Extent in logical pixels.
     * @return extent in logical pixels
     * @param width extent in logical pixels
     */
    private double width = 150;
    /**
     * Bound on the allowed column width in logical pixels.
     * @return bound on the allowed column width in logical pixels
     * @param minimumWidth bound on the allowed column width in logical pixels
     */
    private double minimumWidth = 80;
    /**
     * Bound on the allowed column width in logical pixels.
     * @return bound on the allowed column width in logical pixels
     * @param maximumWidth bound on the allowed column width in logical pixels
     */
    private double maximumWidth = 1200;
    /**
     * Constraint on repositioning this column.
     * @return constraint on repositioning this column
     * @param fixedPosition constraint on repositioning this column
     */
    private int fixedPosition = -1;
    /**
     * Discriminator selecting the applicable representation.
     * @return discriminator selecting the applicable representation
     * @param kind discriminator selecting the applicable representation
     */
    private MemoryColumn.Kind kind = MemoryColumn.Kind.TEXT;
    /**
     * Whether this column exposes filter editing.
     * @return whether this column exposes filter editing
     * @param filterable whether this column exposes filter editing
     */
    private boolean filterable = true;
    /**
     * Candidate enumeration policy for the filter editor.
     * @return candidate enumeration policy for the filter editor
     * @param checklist candidate enumeration policy for the filter editor
     */
    private FilterColumn.Checklist checklist = FilterColumn.Checklist.DISABLED;
    /**
     * Candidate values available for selection.
     * @return candidate values available for selection
     * @param candidates candidate values available for selection
     */
    private FilterCandidates.Provider candidates;
    /**
     * Kind of value expected by the caller.
     * @return kind of value expected by the caller
     * @param type kind of value expected by the caller
     */
    private String type;

    /**
     * Builds the neutral schema definition for this displayed column.
     *
     * @return the neutral schema definition for this displayed column
     */
    ResultColumn definition() {
        if (kind == null || checklist == null)
            throw new IllegalArgumentException("Column kind and checklist are required");
        return new ResultColumn(id, header, width, minimumWidth, maximumWidth, fixedPosition);
    }

    /**
     * Reads value to read or apply.
     *
     * @param row source row being read or displayed
     * @return value to read or apply
     */
    public Object getValue(Object row) {
        return read(row, attribute == null ? id : attribute);
    }

    /**
     * Extracts the declared attribute from a model row.
     *
     * @param row source row being read or displayed
     * @param attribute property key to read from the model or native element
     * @return model value found at the mapped column attribute
     */
    static Object read(Object row, String attribute) {
        if (row == null) return null;
        if (attribute == null || attribute.isBlank())
            throw new IllegalArgumentException("Missing row attribute");
        String suffix = Character.toUpperCase(attribute.charAt(0)) + attribute.substring(1);
        for (String name : new String[] {"get" + suffix, "is" + suffix, attribute}) {
            try {
                return row.getClass().getMethod(name).invoke(row);
            } catch (NoSuchMethodException absent) {
                // JavaBeans and record-style scalar accessors are both supported.
            } catch (IllegalAccessException | InvocationTargetException error) {
                throw new IllegalArgumentException(
                        "Could not read row attribute " + attribute, error);
            }
        }
        throw new IllegalArgumentException(
                "No row attribute " + attribute + " on " + row.getClass().getName());
    }

    /**
     * Extracts the typed key used to place a row into a group.
     *
     * @param row source row being read or displayed
     * @return typed value identifying the row's group
     */
    FilterValue groupValue(Object row) {
        return scalar(groupAttribute == null ? getValue(row) : read(row, groupAttribute));
    }

    /**
     * Formats a grouping value for display in a heading.
     *
     * @param value typed group value to format as a header
     * @return display caption for the typed group value
     */
    String groupLabel(FilterValue value) {
        String display = GroupColumn.display(value);
        return groupLabels.getOrDefault(display, display);
    }

    /**
     * Obtains the typed value used for a result column.
     *
     * @param row source row being read or displayed
     * @return the typed value used for a result column
     */
    FilterValue value(Object row) {
        return scalar(getValue(row));
    }

    /**
     * Converts the model attribute into the scalar type defined for the column.
     *
     * @param value application value to convert to a typed grid scalar
     * @return typed scalar corresponding to the supplied model value
     */
    private FilterValue scalar(Object value) {
        if (value == null) return null;
        return switch (kind) {
            case TEXT -> new FilterValue.Text(value.toString());
            case INTEGER ->
                    new FilterValue.IntegerValue(new BigDecimal(value.toString()).longValueExact());
            case DECIMAL -> new FilterValue.Decimal(new BigDecimal(value.toString()));
            case BOOLEAN -> {
                if (!(value instanceof Boolean bool))
                    throw new IllegalArgumentException("Boolean value required for " + id);
                yield new FilterValue.BooleanValue(bool);
            }
        };
    }

    /**
     * Identifies the persisted column type used during setup restoration.
     *
     * @return the persisted column type used during setup restoration
     */
    String schemaType() {
        return type == null
                ? "neitzel." + kind.name().toLowerCase(java.util.Locale.ROOT) + ".v1"
                : type;
    }
}
