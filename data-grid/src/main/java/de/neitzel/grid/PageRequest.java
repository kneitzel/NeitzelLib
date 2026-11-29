package de.neitzel.grid;

/** Explicit offset paging or unpaged execution. All is never encoded as a magic page size. */
public sealed interface PageRequest {
    /** Zero-based page index. UI page labels may be one-based.
     * @param pageIndex zero-based index of the requested page
     * @param pageSize maximum number of rows in one bounded page
     */
    record Paged(long pageIndex, int pageSize) implements PageRequest {
        /**
         * Initializes {@code Paged} for {@code PageRequest}.
         *
         * @param pageIndex zero-based index of the requested page
         * @param pageSize maximum number of rows in one bounded page
         */
        public Paged {
            if (pageIndex < 0 || pageSize <= 0) throw new IllegalArgumentException("Invalid page");
            Math.multiplyExact(pageIndex, (long) pageSize);
        }

        /**
         * Computes the zero-based row offset for the requested page.
         *
         * @return the zero-based row offset for the requested page
         */
        public long offset() {
            return Math.multiplyExact(pageIndex, (long) pageSize);
        }
    }

    /** Requests all matching rows under the source's consent and resource policy. */
    record All() implements PageRequest {}
}
