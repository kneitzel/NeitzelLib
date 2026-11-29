package de.neitzel.net.jmap.core;

import de.neitzel.net.jmap.JmapInvocation;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Getter;
import lombok.experimental.Accessors;

/**
 * Verified per-object results of a Standard JMAP Core {@code Type/set}
 * ({@code urn:ietf:params:jmap:core}, RFC 8620 §5.3). All collections are
 * deeply immutable; vendor error details can contain sensitive values.
 */
@Accessors(fluent = true)
public final class JmapSetResult {
    /**
     * Preserves the Standard JMAP Core wire methodResponses in their original order (RFC 8620 §§3.4, 3.6).
     * Includes implicit operations and their errors, such as Email/set following EmailSubmission/set
     * ({@code urn:ietf:params:jmap:submission}, RFC 8621 §7.5). Response properties may be sensitive.
     * @return immutable response invocations, including the primary set response
     */
    @Getter
    private final List<JmapInvocation> methodResponses;
    /**
     * Reads Standard JMAP Core wire property {@code accountId} (RFC 8620 §5.3).
     * @return the account receiving the changes
     */
    @Getter
    private final String accountId;
    /**
     * Reads Standard JMAP Core wire property {@code oldState} (RFC 8620 §5.3).
     * @return the previous revision, or null when unavailable
     */
    @Getter
    private final String oldState;
    /**
     * Reads Standard JMAP Core wire property {@code newState} (RFC 8620 §5.3).
     * @return the resulting required Standard JMAP state
     */
    @Getter
    private final String newState;
    /**
     * Reads Standard JMAP Core wire property {@code created} (RFC 8620 §5.3).
     * @return server-set fields for each successful creation ID
     */
    @Getter
    private final Map<String, Map<String, Object>> created;
    /**
     * Reads Standard JMAP Core wire property {@code updated} (RFC 8620 §5.3).
     * For Standard SieveScript activation this includes the implicit activation and
     * deactivation reported by the server (RFC 9661 §2.4).
     * @return server-set fields or null for each successfully updated ID
     */
    @Getter
    private final Map<String, Map<String, Object>> updated;
    /**
     * Reads Standard JMAP Core wire property {@code destroyed} (RFC 8620 §5.3).
     * @return all IDs successfully destroyed
     */
    @Getter
    private final List<String> destroyed;
    /**
     * Reads Standard JMAP Core wire property {@code notCreated} (RFC 8620 §5.3).
     * @return per-creation-ID errors, including extension properties
     */
    @Getter
    private final Map<String, Map<String, Object>> notCreated;
    /**
     * Reads Standard JMAP Core wire property {@code notUpdated} (RFC 8620 §5.3).
     * @return per-update-ID errors, including extension properties
     */
    @Getter
    private final Map<String, Map<String, Object>> notUpdated;
    /**
     * Reads Standard JMAP Core wire property {@code notDestroyed} (RFC 8620 §5.3).
     * @return per-destroy-ID errors, including extension properties
     */
    @Getter
    private final Map<String, Map<String, Object>> notDestroyed;

    /**
     * Decodes all six per-object outcomes and checks them against the initiating call.
     * @param wire arguments of the Set response
     * @param call initiating method invocation
     * @param methodResponses ordered responses including implicit results
     * @throws IllegalArgumentException if the outcomes are inconsistent with the submitted write
     */
    JmapSetResult(Map<String, Object> wire, JmapInvocation call, List<JmapInvocation> methodResponses) {
        var requested = call.arguments();
        this.methodResponses = List.copyOf(methodResponses);
        accountId = (String) wire.get("accountId");
        oldState = state(wire.get("oldState"));
        newState = state(wire.get("newState"));
        if (newState == null) throw new IllegalArgumentException("Missing newState");
        created = objects(wire, "created", false);
        updated = objects(wire, "updated", true);
        destroyed = ids(wire.get("destroyed"));
        notCreated = objects(wire, "notCreated", false);
        notUpdated = objects(wire, "notUpdated", false);
        notDestroyed = objects(wire, "notDestroyed", false);
        validate(created.keySet(), notCreated.keySet(), keys(requested.get("create")));
        for (var row : created.values()) {
            if (!(row.get("id") instanceof String)) throw new IllegalArgumentException("Missing created ID");
        }
        var requestedUpdates = new HashSet<String>();
        for (var id : keys(requested.get("update"))) requestedUpdates.add(resolve((String) id));
        allowSieveActivationUpdates(call, requestedUpdates);
        validateResolved(updated.keySet(), notUpdated.keySet(), requestedUpdates);
        validateResolved(destroyed, notDestroyed.keySet(), new HashSet<>(ids(requested.get("destroy"))));
        for (var errors : List.of(notCreated, notUpdated, notDestroyed)) {
            for (var row : errors.values()) {
                if (!(row.get("type") instanceof String)) throw new IllegalArgumentException("Missing error type");
            }
        }
    }

    /**
     * Includes the implicit script changes required by Standard JMAP Sieve (RFC 9661 §2.4).
     * Other object types and ordinary Sieve edits keep strict SetResponse membership checks.
     *
     * @param call actual outgoing method and extension arguments
     * @param expected explicitly requested update IDs, expanded by proven activation side effects
     */
    private void allowSieveActivationUpdates(JmapInvocation call, Set<String> expected) {
        if (!"SieveScript/set".equals(call.name()) || !notCreated.isEmpty()
                || !notUpdated.isEmpty() || !notDestroyed.isEmpty()) return;
        String activate = call.arguments().get("onSuccessActivateScript") instanceof String ref ? resolve(ref) : null;
        if (activate == null && !Boolean.TRUE.equals(call.arguments().get("onSuccessDeactivateScript"))) return;
        var activated = activate == null ? null : updated.get(activate);
        boolean mayReportDeactivation = Boolean.TRUE.equals(call.arguments().get("onSuccessDeactivateScript"))
                || activated != null && Boolean.TRUE.equals(activated.get("isActive"))
                || created.values().stream().anyMatch(row -> java.util.Objects.equals(activate,row.get("id"))
                        && Boolean.TRUE.equals(row.get("isActive")));
        boolean deactivated = false;
        for (var entry : updated.entrySet()) {
            if (expected.contains(resolve(entry.getKey()))) continue;
            Object active = entry.getValue() == null ? null : entry.getValue().get("isActive");
            if (Boolean.TRUE.equals(active) && entry.getKey().equals(activate)) {
                expected.add(entry.getKey());
            } else if (Boolean.FALSE.equals(active) && !deactivated && mayReportDeactivation) {
                expected.add(entry.getKey());
                deactivated = true;
            }
        }
    }

    /**
     * Checks complete outcome coverage after substituting IDs created in the same call.
     * @param successful keys of successful operations
     * @param errors keys of rejected operations
     * @param requested keys of the requested updates or removals
     */
    private void validateResolved(java.util.Collection<String> successful, Set<String> errors, Set<?> requested) {
        var resolved = new HashSet<String>();
        for (var key : requested) resolved.add(resolve((String) key));
        validate(successful.stream().map(this::resolve).toList(),
                errors.stream().map(this::resolve).collect(java.util.stream.Collectors.toSet()), resolved);
    }

    /**
     * Resolves a creation reference against the confirmed created objects.
     * @param reference object ID or in-request creation reference
     * @return server ID or the input reference if unresolved
     */
    private String resolve(String reference) {
        if (reference.startsWith("#")) {
            var object = created.get(reference.substring(1));
            if (object != null) return (String) object.get("id");
        }
        return reference;
    }

    /**
     * Checks the type of an optional state token.
     * @param value wire value to inspect
     * @return opaque state or null
     * @throws IllegalArgumentException if the state is present but is not a string
     */
    private static String state(Object value) {
        if (value == null || value instanceof String) return (String) value;
        throw new IllegalArgumentException("Invalid state");
    }

    /**
     * Extracts the keys of an optional Set argument.
     * @param map optional per-object argument map
     * @return requested keys, empty for an absent map
     */
    private static Set<?> keys(Object map) {
        return map instanceof Map<?, ?> object ? object.keySet() : Set.of();
    }

    /**
     * Requires exactly one successful or unsuccessful outcome for each requested key.
     * @param ok keys of successful operations
     * @param errors keys of rejected operations
     * @param expected keys in the submitted operation
     * @throws IllegalArgumentException if any key is duplicated, missing, or unexpected
     */
    private static void validate(java.util.Collection<String> ok, Set<String> errors, Set<?> expected) {
        var found = new HashSet<>(ok);
        if (found.size() != ok.size() || !Collections.disjoint(found, errors)) {
            throw new IllegalArgumentException("Duplicate SetResponse result");
        }
        found.addAll(errors);
        if (!found.equals(expected)) throw new IllegalArgumentException("Incomplete SetResponse");
    }

    /**
     * Validates the optional list of destroyed object IDs.
     * @param value wire value to inspect
     * @return ordered IDs, empty when omitted
     * @throws IllegalArgumentException if the field is present but is not a string array
     */
    private static List<String> ids(Object value) {
        if (value == null) return List.of();
        if (!(value instanceof List<?> items) || items.stream().anyMatch(id -> !(id instanceof String))) {
            throw new IllegalArgumentException("Invalid destroy list");
        }
        return items.stream().map(String.class::cast).toList();
    }

    /**
     * Checks the shape and nullability of per-object Set outcomes.
     * @param wire decoded SetResponse arguments
     * @param name per-object success or error property to read
     * @param nullable whether a per-object entry may be null
     * @return outcomes indexed by request key
     * @throws IllegalArgumentException if the field or an entry has an invalid shape
     */
    private static Map<String, Map<String, Object>> objects(Map<String, Object> wire, String name, boolean nullable) {
        var value = wire.get(name);
        if (value == null) return Map.of();
        if (!(value instanceof Map<?, ?> entries)) throw new IllegalArgumentException("Invalid result map");
        var result = new LinkedHashMap<String, Map<String, Object>>();
        for (var entry : entries.entrySet()) {
            if (entry.getValue() == null && nullable) result.put((String) entry.getKey(), null);
            else if (entry.getValue() instanceof Map<?, ?> object) {
                // JmapInvocation has already frozen every level and verified all keys are strings.
                @SuppressWarnings("unchecked") var fields = (Map<String, Object>) object;
                result.put((String) entry.getKey(), fields);
            } else throw new IllegalArgumentException("Invalid object result");
        }
        return Collections.unmodifiableMap(result);
    }
}
