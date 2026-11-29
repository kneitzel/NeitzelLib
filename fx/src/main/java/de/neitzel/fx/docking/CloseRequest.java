package de.neitzel.fx.docking;

import javafx.stage.Window;

import java.util.Objects;

/** Consent context, including the actual hosting window to use as dialog owner.
 * @param scope extent of the data covered by this request
 * @param owner object responsible for the target's lifecycle
 */
public record CloseRequest(CloseScope scope, Window owner) {
    /**
     * Creates the close request with extent of the data covered by this request, object responsible for the target's lifecycle.
     *
     * @param scope extent of the data covered by this request
     * @param owner object responsible for the target's lifecycle
     */
    public CloseRequest {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(owner, "owner");
    }
}
