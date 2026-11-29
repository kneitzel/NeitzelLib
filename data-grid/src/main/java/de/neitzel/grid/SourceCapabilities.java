package de.neitzel.grid;

/** Source-level page support; filter semantics are validated separately.
 * @param exactTotal whether an exact matching count can be supplied
 * @param all whether the source supports unbounded queries
 * @param maximumPageSize largest permitted bounded page size
 */
public record SourceCapabilities(boolean exactTotal, boolean all, int maximumPageSize) {
    /**
     * Creates the source capabilities with whether an exact matching count can be supplied, whether the source supports unbounded queries.
     *
     * @param exactTotal whether an exact matching count can be supplied
     * @param all whether the source supports unbounded queries
     * @param maximumPageSize largest permitted bounded page size
     */
    public SourceCapabilities {
        if (maximumPageSize <= 0) throw new IllegalArgumentException("Invalid maximum page size");
    }

    /**
     * Rejects a query that requests unsupported source operations.
     *
     * @param request request describing the desired operation
     */
    public void validate(PageRequest request) {
        java.util.Objects.requireNonNull(request);
        if (request instanceof PageRequest.All && !all)
            throw new IllegalArgumentException("Source does not support All");
        if (request instanceof PageRequest.Paged p && p.pageSize() > maximumPageSize)
            throw new IllegalArgumentException("Unsupported page size");
    }
}
