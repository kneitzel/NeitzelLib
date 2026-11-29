package de.neitzel.grid;

import java.io.IOException;
import java.util.Objects;

/** Blocking store port. The configuration service calls it off the UI thread. */
public interface GridSetupStore {
    /**
     * Identifies one grid configuration within its application context.
     *
     * @param gridId stable identifier for persisting and restoring this grid
     * @param context context in which the operation resolves its inputs
     */
    record Key(String gridId, String context) {
        /**
         * Initializes {@code Key} for {@code GridSetupStore}.
         *
         * @param gridId stable identifier for persisting and restoring this grid
         * @param context context in which the operation resolves its inputs
         */
        public Key {
            Checks.id(gridId);
            if (context != null) Checks.id(context);
        }
    }

    /**
     * Couples the persisted setup with its revision for conflict detection.
     *
     * @param setup grid configuration to apply or persist
     * @param revision token identifying the version of stored state
     */
    record Stored(GridSetup setup, String revision) {
        /**
         * Initializes {@code Stored} for {@code GridSetupStore}.
         *
         * @param setup grid configuration to apply or persist
         * @param revision token identifying the version of stored state
         */
        public Stored {
            Objects.requireNonNull(revision);
        }
    }

    /**
     * Reads the saved setup and its revision using the application context and grid key.
     *
     * @param key grid identifier and optional context selecting the stored setup
     * @return the saved setup and its revision using the application context and grid key
     * @throws IOException if the input or output operation cannot be completed
     */
    Stored load(Key key) throws IOException;

    /**
     * Revision alone must remain readable even when setup decoding fails, for explicit recovery.
     * @param key grid identifier and optional context selecting the stored setup
     * @return revision used to detect conflicting writes
     * @throws IOException if the input or output operation cannot be completed
     */
    String revision(Key key) throws IOException;

    /** Atomically compare revision and replace the entire setup; never a blind overwrite.
     * @param key grid identifier and optional context selecting the stored setup
     * @param expectedRevision last observed revision against which the write is compared
     * @param setup grid configuration to apply or persist
     * @return revision identifying the newly stored setup
     * @throws IOException if the input or output operation cannot be completed
     */
    String save(Key key, String expectedRevision, GridSetup setup) throws IOException;

    /** Signals that a saved revision changed before the caller's write. */
    final class Conflict extends IOException {
        /** Initializes {@code Conflict} for {@code GridSetupStore}. */
        public Conflict() {
            super(
                    "Saved grid setup changed in another application instance. Reload or explicitly"
                            + " overwrite.");
        }
    }
}
