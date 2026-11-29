package de.neitzel.fx.docking;

import java.util.List;

/** Final close outcome, kept separate from consent and resource-release errors. */
public sealed interface CloseResult {
    /**
     * Reports committed closure and any failures encountered during cleanup.
     *
     * @param cleanupFailures failures collected while releasing resources after the operation
     */
    record Closed(List<DockFailure> cleanupFailures) implements CloseResult {
        /**
         * Initializes {@code Closed} for {@code CloseResult}.
         *
         * @param cleanupFailures failures collected while releasing resources after the operation
         */
        public Closed { cleanupFailures = List.copyOf(cleanupFailures); }
    }

    /** Reports a close request that required no removal. */
    record NoChange() implements CloseResult { }

    /**
     * Identifies content or failed checks that prevented a close from committing.
     *
     * @param vetoingIds identifiers of contents that declined closure
     * @param checkFailures errors encountered while checking close consent
     */
    record Vetoed(List<DockableId> vetoingIds, List<DockFailure> checkFailures) implements CloseResult {
        /**
         * Initializes {@code Vetoed} for {@code CloseResult}.
         *
         * @param vetoingIds identifiers of contents that declined closure
         * @param checkFailures errors encountered while checking close consent
         */
        public Vetoed {
            vetoingIds = List.copyOf(vetoingIds);
            checkFailures = List.copyOf(checkFailures);
        }
    }

    /** Reports that a pending close decision was canceled. */
    record Canceled() implements CloseResult { }

    /**
     * Reports a close request that could not enter or complete its protocol.
     *
     * @param failure exception explaining the unsuccessful operation
     */
    record Rejected(DockFailure failure) implements CloseResult { }
}
