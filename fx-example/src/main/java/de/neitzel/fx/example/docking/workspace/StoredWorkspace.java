package de.neitzel.fx.example.docking.workspace;

import de.neitzel.fx.docking.DockableId;
import de.neitzel.fx.docking.LayoutSnapshot;

import java.util.Map;
import java.util.Objects;

/** Application data: document contents are stored separately from the library's layout snapshot.
 * @param version format or schema version used to interpret the data
 * @param layout workspace arrangement used for this operation
 * @param documents stored document states keyed by docking identity
 */
public record StoredWorkspace(int version, LayoutSnapshot layout, Map<DockableId, Document> documents) {
    /** Constant for current version used by {@code StoredWorkspace}. */
    public static final int CURRENT_VERSION = 1;

    /**
     * Creates the stored workspace with format or schema version used to interpret the data, workspace arrangement used for this operation.
     *
     * @param version format or schema version used to interpret the data
     * @param layout workspace arrangement used for this operation
     * @param documents stored document states keyed by docking identity
     */
    public StoredWorkspace {
        Objects.requireNonNull(layout, "layout");
        documents = Map.copyOf(documents);
    }

    /** Text documents have no dependency on their plain-JavaFX or optional MVVM presentation.
     * @param title human-readable label displayed for the content
     * @param text characters read or displayed by the operation
     */
    public record Document(String title, String text) {
        /**
         * Initializes {@code Document} for {@code StoredWorkspace}.
         *
         * @param title human-readable label displayed for the content
         * @param text characters read or displayed by the operation
         */
        public Document {
            Objects.requireNonNull(title, "title");
            Objects.requireNonNull(text, "text");
        }
    }
}
