package de.neitzel.injection;

/** Controls whether the application context caches a constructed component. */
public enum Scope {
    /** Reuses the instance held by this component's metadata within its context. */
    SINGLETON,
    /** Leaves instances uncached. The component scanner always assigns {@link #SINGLETON}. */
    PROTOTYPE
}
