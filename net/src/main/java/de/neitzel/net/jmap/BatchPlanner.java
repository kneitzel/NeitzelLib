package de.neitzel.net.jmap;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Finds adjacent groups that can be sent independently without moving any method. */
final class BatchPlanner {
    private BatchPlanner() {}

    static List<JmapRequest> partition(JmapRequest request, RequestLimits limits) {
        if (limits.exceeded(request) == null) return List.of(request);
        List<JmapInvocation> calls = request.methodCalls();
        int[] firstDependency = new int[calls.size()];
        var producers = new HashMap<String, Integer>();
        var creations = new HashMap<String, Integer>();
        for (int index = 0; index < calls.size(); index++) {
            var call = calls.get(index);
            int first = index;
            boolean echo = "Core/echo".equals(call.name());
            if (!echo) {
                for (var member : List.of("create", "emails")) {
                    if (call.arguments().get(member) instanceof Map<?, ?> entries) {
                        for (var id : entries.keySet()) {
                            Integer earlier = creations.putIfAbsent((String) id, index);
                            if (earlier != null) first = Math.min(first, earlier);
                        }
                    }
                }
            }
            for (var argument : call.arguments().entrySet()) {
                if (argument.getKey().startsWith("#")) {
                    if (!(argument.getValue() instanceof Map<?, ?> reference)
                            || !(reference.get("resultOf") instanceof String id) || !producers.containsKey(id)) {
                        throw new IllegalArgumentException("Result reference has no preceding producer");
                    }
                    first = Math.min(first, producers.get(id));
                } else if (!echo) {
                    first = Math.min(first, earliestCreation(argument.getValue(), index, creations, request.createdIds()));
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

    private static int earliestCreation(Object value, int own, Map<String, Integer> creators, Map<String, String> seeded) {
        int first = own;
        if (value instanceof String text && text.startsWith("#")) {
            String id = text.substring(1);
            // An earlier method may succeed or fail. Preserve the server's accumulated
            // creation map even when the caller supplied an initial mapping for this ID.
            int fallback = seeded != null && seeded.containsKey(id) ? own : 0;
            first = creators.getOrDefault(id, fallback);
        } else if (value instanceof Map<?, ?> map) {
            for (var entry : map.entrySet()) {
                first = Math.min(first, earliestCreation(entry.getKey(), own, creators, seeded));
                first = Math.min(first, earliestCreation(entry.getValue(), own, creators, seeded));
            }
        } else if (value instanceof List<?> list) {
            for (var item : list) first = Math.min(first, earliestCreation(item, own, creators, seeded));
        }
        return first;
    }
}
