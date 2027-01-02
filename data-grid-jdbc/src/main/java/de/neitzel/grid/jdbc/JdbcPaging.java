package de.neitzel.grid.jdbc;

/** Evaluates page bounds using the count returned by the snapshot query. */
final class JdbcPaging {

    /** Keeps this arithmetic helper free of instances. */
    private JdbcPaging() {
    }

    /**
     * Determines whether the snapshot includes any rows after the requested page.
     *
     * @param count nonnegative row count in the snapshot
     * @param offset nonnegative offset of the requested page
     * @param pageSize positive page size
     * @return whether the snapshot has rows after the page boundary
     */
    /*@ normal_behavior
      @ requires count >= 0 && offset >= 0 && pageSize > 0;
      @ assignable \nothing;
      @ ensures \result == ((\bigint) offset + pageSize < count);
      @*/
    static boolean hasMore(long count, long offset, int pageSize) {
        return count - offset > pageSize;
    }
}
