package de.neitzel.grid;

import java.util.Set;

/**
 * Independent registration capabilities; a translator must additionally validate each concrete
 * condition.
 * @param localEvaluation whether the condition can be evaluated in memory
 * @param persistence whether the condition supports storage and restoration
 * @param adapters identifiers of adapters supporting this condition type
 */
public record FilterCapabilities(
        boolean localEvaluation, boolean persistence, Set<String> adapters) {
    /**
     * Creates the filter capabilities with whether the condition can be evaluated in memory, whether the condition supports storage and restoration.
     *
     * @param localEvaluation whether the condition can be evaluated in memory
     * @param persistence whether the condition supports storage and restoration
     * @param adapters identifiers of adapters supporting this condition type
     */
    public FilterCapabilities {
        adapters = Set.copyOf(adapters);
        adapters.forEach(Checks::id);
    }
}
