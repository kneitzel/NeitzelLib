# Analyzing with an external UCI engine

## Purpose and inputs

The client starts a configured local executable for one analysis and sends the
initial position and the known move sequence. The request specifies depth,
candidate count, and a deadline for the complete conversation. A Java thread
interruption cancels the request. Standard error remains separate from the
protocol and provides bounded diagnostics when communication fails.

## Invariants and steps

```mermaid
sequenceDiagram
    participant Caller
    participant Client as UCI client
    participant Process as External engine
    Caller->>Client: Position history and analysis limits
    Client->>Process: uci
    Process-->>Client: Identification, options and uciok
    opt MultiPV available
        Client->>Process: setoption MultiPV
    end
    Client->>Process: isready
    Process-->>Client: readyok
    Client->>Process: position, then go depth
    Process-->>Client: Ranked depth info, then bestmove
    Client->>Process: quit with bounded cleanup
    Client-->>Caller: Validated candidate report
```

```text
start the executable with a literal argument list and drain both streams
read identity and supported MultiPV range, then set the requested count
wait for readiness and send the full move history
decode each numbered variation by replaying every move on the root
skip incomplete or invalid analysis updates
keep the latest group containing all requested ranks at the same depth
verify bestmove and close the process even if the request fails
```

## Worked example

A two-line engine can emit these lines while analyzing the initial position.

```text
info depth 2 multipv 2 score mate -2 upperbound pv d2d4 d7d5
info depth 2 multipv 1 score cp 33 pv e2e4 e7e5
bestmove e2e4
```

The report orders `e2e4` before `d2d4`. Its scores are +33 centipawns and
an upper bound of a four-half-move losing mate score in the shared model.
Both scores are relative to the root side. The two stream replies are
syntax fixtures for the adapter, with score values chosen to exercise the
conversion. The result marks feature contributions as unavailable.

## Cost and limits

A process starts for each request. Handshake, writes and search share one
deadline. The client caps line size, queue length and diagnostic history.
It validates reported variations in linear time in their number of moves,
plus legal move generation. A fresh process prevents mixing lines across
requests. Without MultiPV the client requests a single line. If the engine
stops before reporting a complete group, the report contains the available
ranked lines from the latest depth. Incomplete updates, invalid numbers and
illegal continuations are skipped. The final best move must still be legal.
A played move is annotated when it appears in the returned candidates.

## Implementation and verification

[External engine adapter](../../../chess/src/main/java/de/neitzel/chess/uci/ExternalUciEngine.java) ·
[Process lifecycle](../../../chess/src/main/java/de/neitzel/chess/uci/UciProcess.java) ·
[Separate JVM tests](../../../chess/src/test/java/de/neitzel/chess/uci/ExternalUciEngineTest.java)

The fixture tests negotiate two variants, accept a delayed single-line engine,
skip malformed updates, reject an illegal best move and reach a deadline
when the engine stays silent.
They check that the native process has exited after the request.

[April 2006 UCI specification](https://backscattering.de/chess/uci/)
