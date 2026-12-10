package de.neitzel.chess.uci;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Set;

import de.neitzel.chess.Side;
import de.neitzel.chess.search.SearchLimits;

/**
 * Supported UCI search controls converted to a bounded library request.
 *
 * @param limits limits used by the search thread
 * @param infinite whether to wait for stop even when search finishes early
 */
record UciSearchRequest(SearchLimits limits, boolean infinite) {

    /** Clock and search controls accepted with a numeric value. */
    private static final Set<String> LIMITS = Set.of(
            "depth", "nodes", "movetime", "wtime", "btime", "winc", "binc", "movestogo");
    /** Largest millisecond count compatible with the nanosecond search clock. */
    private static final long MAX_MILLIS = Long.MAX_VALUE / 1_000_000;

    /**
     * Parses a finite or infinite search and estimates time for the active side.
     *
     * @param tokens tokens starting with go
     * @param side active side
     * @return validated request
     */
    static UciSearchRequest parse(List<String> tokens, Side side) {
        var parameters = new HashMap<String, Long>();
        boolean infinite = false;
        for (int index = 1; index < tokens.size(); index++) {
            String name = tokens.get(index);
            if ("infinite".equals(name)) {
                infinite = true;
            } else if (LIMITS.contains(name) && index + 1 < tokens.size()) {
                long value = Long.parseLong(tokens.get(++index));
                if (value < 0 || parameters.putIfAbsent(name, value) != null) {
                    throw new IllegalArgumentException("Invalid or repeated UCI limit " + name);
                }
            } else {
                throw new IllegalArgumentException("Unsupported or incomplete UCI limit " + name);
            }
        }
        String time = side == Side.WHITE ? "wtime" : "btime";
        String increment = side == Side.WHITE ? "winc" : "binc";
        long millis = MAX_MILLIS;
        if (parameters.containsKey("movetime")) {
            millis = Math.min(millis, parameters.get("movetime"));
        } else if (parameters.containsKey(time)) {
            long available = Math.min(millis, parameters.get(time));
            long moves = Math.max(1, parameters.getOrDefault("movestogo", 30L));
            millis = Math.min(available, available / moves
                    + Math.min(MAX_MILLIS, parameters.getOrDefault(increment, 0L)) / 2);
        }
        int defaultDepth = !infinite && !parameters.containsKey("nodes") && millis == MAX_MILLIS ? 4 : SearchLimits.MAX_DEPTH;
        int depth = Math.toIntExact(parameters.getOrDefault("depth", (long) defaultDepth));
        return new UciSearchRequest(new SearchLimits(depth, parameters.getOrDefault("nodes", Long.MAX_VALUE),
                Duration.ofMillis(millis), Duration.ZERO), infinite);
    }
}
