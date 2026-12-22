# Iterative deepening and budgets

The outer loop searches depths 1, 2 and onward. Each search begins
from the same history and uses a shared node budget and cache. The
first legal move is saved for requests that expire before a result.
Only a complete iteration can replace the result.

```text
choose a legal fallback unless the root has ended
for each depth up to the limit:
    run full-window search using the request budget
    if complete, publish its result and principal variation
on abort, retain the previous completed result or fallback
```

```mermaid
flowchart TD
    Start[Starting history and limits] --> Fallback[Save a legal fallback]
    Fallback --> Search[Search next depth]
    Search --> Complete{Iteration completed?}
    Complete -->|Yes| Publish[Replace previous completed result]
    Complete -->|No| Return[Return latest completed result or fallback]
    Publish --> Done{Depth limit reached?}
    Done -->|No| Search
    Done -->|Yes| Return
```

The JVM monotonic clock supplies elapsed nanoseconds. A 100 ns
simulated allowance and a 20 ns reserve stop traversal at the next
checkpoint at or above 80 ns. The reserve leaves room to unwind the
search and report the result. The automatic stop is cooperative and
time-dependent. Checkpoints run at every visited search node, at
exchange expansions and before a result is published. A long-running
custom evaluator must return before execution can reach a checkpoint.

With a budget of 25 nodes in the initial position, depth one completes
in 21 search nodes under the static reference. The second iteration
runs out of nodes and the report keeps the depth-one result. The
partial work is counted in the total. The recursive search restores
the owned cursor and path as it unwinds. Completion reports include
an actual draw claim when it is the selected action.

See [IterativeSearch.java](../../../chess/src/main/java/de/neitzel/chess/search/IterativeSearch.java),
[SearchBudget.java](../../../chess/src/main/java/de/neitzel/chess/search/SearchBudget.java) and the
[budget tests](../../../chess/src/test/java/de/neitzel/chess/search/IterativeSearchTest.java).
