package de.neitzel.fx.injection.fixture;

import jakarta.inject.Singleton;
import java.util.IdentityHashMap;
import java.util.Map;

/** Supplies the lifecycle fixture for {@code Lifecycle}. */
@Singleton
public final class Lifecycle {

    /** Creates the Lifecycle fixture. */
    public Lifecycle() {}

    /** Acquisition and release counts keyed by fixture component. */
    private final Map<Object, Integer> counts = new IdentityHashMap<>();

    /**
     * Records the fixture's dependency lifecycle transition.
     *
     * @param instance object supplying the requested member or service
     */
    public void opened(Object instance) { counts.put(instance, 0); }

    /**
     * Records the fixture's dependency lifecycle transition.
     *
     * @param instance object supplying the requested member or service
     */
    public void closed(Object instance) { counts.computeIfPresent(instance, (key, count) -> count + 1); }

    /**
     * Reads the number of lifecycle releases observed by the fixture.
     *
     * @param instance object supplying the requested member or service
     * @return the number of lifecycle releases observed by the fixture
     */
    public int closeCount(Object instance) { return counts.get(instance); }
}
