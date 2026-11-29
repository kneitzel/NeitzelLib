package de.neitzel.fx.docking;

import java.util.List;

/** An applied restore reports missing identities; rejection separates its cause from cleanup diagnostics. */
public sealed interface RestoreResult {
    /**
     * Reports a completed restore and any content identifiers that were unavailable.
     *
     * @param missingIds identifiers that the resolver could not supply during restore
     */
    record Applied(List<DockableId> missingIds) implements RestoreResult {
        /**
         * Initializes {@code Applied} for {@code RestoreResult}.
         *
         * @param missingIds identifiers that the resolver could not supply during restore
         */
        public Applied { missingIds = List.copyOf(missingIds); }
    }
    /**
     * Reports the restore failure and problems releasing prepared resources.
     *
     * @param failure exception explaining the unsuccessful operation
     * @param cleanupFailures failures collected while releasing resources after the operation
     */
    record Rejected(DockFailure failure, List<DockFailure> cleanupFailures) implements RestoreResult {
        /**
         * Initializes {@code Rejected} for {@code RestoreResult}.
         *
         * @param failure exception explaining the unsuccessful operation
         * @param cleanupFailures failures collected while releasing resources after the operation
         */
        public Rejected { cleanupFailures = List.copyOf(cleanupFailures); }
    }
}
