package de.neitzel.fx.docking;

/** Side-effect-free result of checking a proposed move. */
public sealed interface MoveCheck {
    /**
     * Carries the resolved destination for a move that passed validation.
     *
     * @param destination requested destination for the operation
     */
    record Allowed(ResolvedDockTarget destination) implements MoveCheck { }
    /** Indicates that applying the proposed move would leave the layout unchanged. */
    record NoChange() implements MoveCheck { }
    /**
     * Explains the validation failure that prevents moving the content.
     *
     * @param failure exception explaining the unsuccessful operation
     */
    record Rejected(DockFailure failure) implements MoveCheck { }
}
