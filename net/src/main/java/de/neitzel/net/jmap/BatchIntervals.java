package de.neitzel.net.jmap;

/** Finds the contiguous suffix required by the last invocation in a batch prefix. */
final class BatchIntervals {

    /** Keeps this collection of static operations uninstantiable. */
    private BatchIntervals() {
    }

    /**
     * Finds the start of the final dependency group in the specified prefix.
     *
     * @param firstDependency earliest index required by each invocation, or its own index
     * @param end end of the nonempty prefix, exclusive
     * @return the start of a nonempty group containing the dependencies of all its invocations
     */
    /*@ normal_behavior
      @ requires firstDependency != null && 0 < end && end <= firstDependency.length;
      @ requires (\forall int i; 0 <= i && i < end; 0 <= firstDependency[i] && firstDependency[i] <= i);
      @ assignable \nothing;
      @ ensures 0 <= \result && \result < end;
      @ ensures (\forall int i; \result <= i && i < end; \result <= firstDependency[i]);
      @*/
    static int groupStart(int[] firstDependency, int end) {
        int start = end - 1;
        int scan = start;
        /*@ maintaining 0 <= start && start < end;
          @ maintaining -1 <= scan && scan < end && scan + 1 >= start;
          @ maintaining (\forall int i; scan < i && i < end; start <= firstDependency[i]);
          @ loop_writes start, scan;
          @ decreases scan + 1;
          @*/
        while (scan >= start) {
            start = Math.min(start, firstDependency[scan]);
            scan--;
        }
        return start;
    }
}
