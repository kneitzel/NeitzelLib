package de.neitzel.chess.search;

import java.time.Duration;
import java.util.Objects;

/**
 * Upper bounds for one iterative search invocation.
 *
 * @param maxDepth maximum completed depth in half-moves
 * @param maxNodes maximum visited search nodes, including quiescence nodes
 * @param time total time allowance, including the reserve
 * @param reserve part of the allowance left for reporting and scheduling
 */
public record SearchLimits(int maxDepth, long maxNodes, Duration time, Duration reserve) {

    /** Maximum supported reference depth in half-moves. */
    public static final int MAX_DEPTH = 128;

    /**
     * Validates that limits fit the supported depth and monotonic clock range.
     *
     * @param maxDepth maximum completed depth in half-moves
     * @param maxNodes maximum visited search nodes, including quiescence nodes
     * @param time total time allowance, including the reserve
     * @param reserve part of the allowance left for reporting and scheduling
     * @throws IllegalArgumentException if a limit is negative or exceeds the supported range
     * @throws NullPointerException if a duration is null
     */
    public SearchLimits {
        Objects.requireNonNull(time, "time");
        Objects.requireNonNull(reserve, "reserve");
        if (maxDepth < 1 || maxDepth > MAX_DEPTH || maxNodes < 0 || time.isNegative()
                || reserve.isNegative() || reserve.compareTo(time) > 0) {
            throw new IllegalArgumentException("Invalid depth, node limit, time or reserve");
        }
        try {
            time.toNanos();
        } catch (ArithmeticException overflow) {
            throw new IllegalArgumentException("Time allowance exceeds the supported nanosecond range", overflow);
        }
    }

    /**
     * Uses a fixed maximum depth with effectively unbounded time and node allowances.
     *
     * @param maxDepth maximum depth in half-moves
     * @return limits for a reproducible fixed-depth iteration
     */
    public static SearchLimits depth(int maxDepth) {
        return new SearchLimits(maxDepth, Long.MAX_VALUE, Duration.ofNanos(Long.MAX_VALUE), Duration.ZERO);
    }
}
