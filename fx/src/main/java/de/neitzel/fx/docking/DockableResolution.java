package de.neitzel.fx.docking;

/** Resolving stored identity distinguishes available content, absence and a technical load failure. */
public sealed interface DockableResolution {
    /**
     * Supplies a dockable prepared for installation during restore.
     *
     * @param dockable content registered with the docking workspace
     */
    record Available(Dockable dockable) implements DockableResolution { }
    /** Reports that no content can currently be supplied for the saved identifier. */
    record Missing() implements DockableResolution { }
    /**
     * Carries the cause of a content-resolution failure.
     *
     * @param cause exception explaining the unsuccessful operation
     */
    record Failed(Throwable cause) implements DockableResolution { }
}
