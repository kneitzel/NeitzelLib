package de.neitzel.net.jmap;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** Finds adjacent groups that can be sent independently without moving any method. */
final class BatchPlanner {
    /** Keeps this collection of static operations uninstantiable. */
    private BatchPlanner() {}

    /**
     * Groups calls without separating a consumer from potential producers of its result or creation references.
     * @param request prepared request
     * @param limits capability limits to enforce
     * @return ordered request envelopes within the advertised limits
     * @throws IllegalArgumentException if a reference has no earlier producer or an indivisible envelope exceeds a limit
     */
    static List<JmapRequest> partition(JmapRequest request, RequestLimits limits) {
        if (limits.exceeded(request) == null) return List.of(request);
        List<JmapInvocation> calls = request.methodCalls();
        int[] firstDependency = new int[calls.size()];
        var producers = new HashMap<String, Integer>();
        var creations = new CreationDependencies(request.createdIds());
        for (int index = 0; index < calls.size(); index++) {
            var call = calls.get(index);
            boolean echo = "Core/echo".equals(call.name());
            int first = echo ? index : creations.recordProducers(call.arguments(), index);
            for (var argument : call.arguments().entrySet()) {
                if (argument.getKey().startsWith("#")) {
                    if (!(argument.getValue() instanceof Map<?, ?> reference)
                            || !(reference.get("resultOf") instanceof String id) || !producers.containsKey(id)) {
                        throw new IllegalArgumentException("Result reference has no preceding producer");
                    }
                    first = Math.min(first, producers.get(id));
                    // The server-supplied argument may itself contain creation-ID references.
                    if (!echo) first = Math.min(first, creations.firstProducer);
                } else if (!echo) {
                    first = Math.min(first, creations.earliestReference(argument.getValue(), index));
                }
            }
            firstDependency[index] = first;
            producers.putIfAbsent(call.callId(), index);
        }
        // Walk backwards: every referenced earlier invocation extends the current
        // contiguous group. Nested and overlapping intervals are visited once.
        var groups = new ArrayDeque<List<JmapInvocation>>();
        for (int end = calls.size(); end > 0;) {
            int start = end - 1;
            for (int scan = start; scan >= start; scan--) start = Math.min(start, firstDependency[scan]);
            groups.addFirst(calls.subList(start, end));
            end = start;
        }
        var parts = new ArrayList<JmapRequest>();
        var pending = new ArrayList<JmapInvocation>();
        for (var group : groups) {
            var candidate = new ArrayList<>(pending);
            candidate.addAll(group);
            if (!pending.isEmpty() && limits.exceeded(request.withCalls(candidate)) != null) {
                parts.add(request.withCalls(pending));
                pending.clear();
            }
            pending.addAll(group);
            String exceeded = limits.exceeded(request.withCalls(pending));
            if (exceeded != null) throw new IllegalArgumentException("Indivisible invocation group exceeds " + exceeded);
        }
        if (pending.isEmpty() && parts.isEmpty()) {
            throw new IllegalArgumentException("Empty request envelope exceeds maxSizeRequest");
        }
        if (!pending.isEmpty()) parts.add(request.withCalls(pending));
        return List.copyOf(parts);
    }

    /** Tracks the first method that could have assigned each creation ID within this envelope. */
    @RequiredArgsConstructor(access = AccessLevel.PACKAGE)
    private static final class CreationDependencies {
        /** Initial bindings supplied in the envelope's createdIds member. */
        private final Map<String, String> seeded;
        /** First producing call index for each statically named creation ID. */
        private final Map<String, Integer> explicit = new HashMap<>();
        /** Earliest call that can produce any creation ID. */
        private int firstProducer = Integer.MAX_VALUE;
        /** Earliest call whose creation IDs depend on a result reference. */
        private int firstDynamic = Integer.MAX_VALUE;

        /**
         * Records explicit and dynamically resolved creation maps at the current call index.
         * @param arguments named invocation arguments
         * @param index position of the current call in its envelope
         * @return earliest potentially overlapping producer, or the current index
         */
        int recordProducers(Map<String, Object> arguments, int index) {
            int first = index;
            for (String member : List.of("create", "emails")) {
                if (arguments.containsKey("#" + member)) {
                    // Its creation IDs are supplied at execution time and may repeat any earlier ID.
                    first = Math.min(first, firstProducer);
                    firstDynamic = Math.min(firstDynamic, index);
                    firstProducer = Math.min(firstProducer, index);
                }
                if (arguments.get(member) instanceof Map<?, ?> entries && !entries.isEmpty()) {
                    first = Math.min(first, firstDynamic);
                    firstProducer = Math.min(firstProducer, index);
                    for (var id : entries.keySet()) {
                        Integer previous = explicit.putIfAbsent((String) id, index);
                        if (previous != null) first = Math.min(first, previous);
                    }
                }
            }
            return first;
        }

        /**
         * Searches nested keys and values for creation references that constrain a batch boundary.
         * @param value wire value to inspect
         * @param own index of the consuming call
         * @return earliest method that must stay with this consumer
         */
        int earliestReference(Object value, int own) {
            int first = own;
            if (value instanceof String text && text.startsWith("#")) {
                String id = text.substring(1);
                // Any local producer may supersede the seed, depending on which methods succeed.
                int fallback = seeded != null && seeded.containsKey(id) ? own : 0;
                first = Math.min(firstDynamic, explicit.getOrDefault(id, fallback));
            } else if (value instanceof Map<?, ?> map) {
                for (var entry : map.entrySet()) {
                    first = Math.min(first, earliestReference(entry.getKey(), own));
                    first = Math.min(first, earliestReference(entry.getValue(), own));
                }
            } else if (value instanceof List<?> list) {
                for (var item : list) first = Math.min(first, earliestReference(item, own));
            }
            return first;
        }
    }
}
