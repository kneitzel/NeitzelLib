package de.neitzel.injection.testcomponents.injection.success;

import jakarta.inject.Singleton;

/**
 * Shared singleton dependency used by the injection fixtures.
 */
@Singleton
public class RootDependency {

    /** Creates the RootDependency fixture. */
    public RootDependency() {}
}
