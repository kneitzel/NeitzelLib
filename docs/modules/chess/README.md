# Standard chess rules, game records and analysis

[Handbook](../../README.md) · [Integration paths](../../integration.md) · [Packages](../../packages.md#chess) · [Build and diagnosis](../../operations.md)

**`de.neitzel.lib:chess`** · [Module POM](../../../chess/pom.xml)

Use the Java domain library for position validation, play, analysis and interchange. The [algorithm handbook](algorithms.md) contains the detailed treatment of board traversal, notation, endgames, opening data, evaluation, search, training and engines.

## Integration
<!-- doc: id=chess.use kind=task audience=developer -->
<!-- relates: CHESS-01 CHESS-02 CHESS-03 CHESS-04 CHESS-05 CHESS-06 CHESS-07 CHESS-08 CHESS-09 CHESS-10 CHESS-11 CHESS-12 -->

1. Parse an initial position with `Fen.parse`. Use `ChessRules.legalMoves` for UI choices. A pseudo-legal move alone may leave the king in check. Keep the chronological position path when adjudicating or searching.
2. Record accepted moves through `Game.play`. For timed play, pass a validated move through `GameClock.completeMove` and let the action report whether play continues. On an expired flag the action must stay untouched.
3. For batch PGN input use `Pgn.importGames` and inspect failures alongside the successful records. Keep the original file and identify the affected records before editing an archive.
4. For analysis, supply the relevant position history and a bounded search. Treat an external UCI process as optional. Check legal responses before offering the result to the user.

## Functional specification

[CHESS-01 – CHESS-12](../../SPECIFICATION.md#chess) · [Assessed outcomes](../../VERIFICATION.md#chess)

## Implementation
<!-- doc: id=chess.structure kind=implementation audience=developer -->
<!-- relates: CHESS-01 CHESS-02 CHESS-03 CHESS-04 CHESS-05 CHESS-06 CHESS-07 CHESS-08 CHESS-09 CHESS-10 CHESS-11 CHESS-12 -->

`Position` and `Move` are shared across the rules, history and presentation layers. `ChessRules` filters candidate moves for king safety. `Game` tracks history and termination. `GameClock` uses an injected monotonic time source. A FEN describes a position and counters. Restoring repetition history requires the played path.

`Pgn` separates record recovery from loading one strict document. `Negamax` uses the search path and supplied evaluation function. `ExternalUciEngine` negotiates options and consumes a bounded engine response. The [board control](../chessfx/README.md) submits requests to the application, which decides how to update the game.

An [archive import](corpus-import.md) produces a reproducible local corpus. A [variation tree](variation-tree.md) preserves independent histories even when branches reach the same position. Track [tactical evidence](tactical-motifs.md), [tablebase availability](syzygy.md) and [engine measurements](engine-measurement.md) separately from the legal game result.

## Operations
<!-- doc: id=chess.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: CHESS-01 CHESS-02 CHESS-03 CHESS-04 CHESS-05 CHESS-06 CHESS-07 CHESS-08 CHESS-09 CHESS-10 CHESS-11 CHESS-12 -->

To reproduce a rule issue, capture the initial FEN, legal moves in order, claimed result and clock readings. Compare board state and history independently. For a corpus error, isolate the failed record and compare the number of accepted games before replacing any index. Use only separately authorized engines, datasets and game records. The library version and a downstream desktop application’s pinned dependency may differ.

Run `./mvnw -pl chess -am test` from the repository root. Inspect [the run conditions](../../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=chess.check kind=reference audience=developer -->
<!-- relates: CHESS-01 CHESS-02 CHESS-03 CHESS-04 CHESS-05 CHESS-06 CHESS-07 CHESS-08 CHESS-09 CHESS-10 CHESS-11 CHESS-12 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| CHESS-01 | [ChessRules](../../../chess/src/main/java/de/neitzel/chess/ChessRules.java#L44) | [ChessRulesTest](../../../chess/src/test/java/de/neitzel/chess/ChessRulesTest.java#L76-L81) | Check the occupied squares after the capture. |
| CHESS-02 | [Game](../../../chess/src/main/java/de/neitzel/chess/game/Game.java#L133) | [GameTest](../../../chess/src/test/java/de/neitzel/chess/game/GameTest.java#L59-L76) | Use the played history. |
| CHESS-03 | [GameClock](../../../chess/src/main/java/de/neitzel/chess/game/GameClock.java#L133) | [GameClockTest](../../../chess/src/test/java/de/neitzel/chess/game/GameClockTest.java#L63-L77) | Controlled monotonic time source. |
| CHESS-04 | [Pgn](../../../chess/src/main/java/de/neitzel/chess/study/Pgn.java#L81) | [PgnRecoveryTest](../../../chess/src/test/java/de/neitzel/chess/study/PgnRecoveryTest.java#L57-L74) | Inspect the actual source record separately. |
| CHESS-05 | [Negamax](../../../chess/src/main/java/de/neitzel/chess/search/Negamax.java#L130) | [NegamaxTest](../../../chess/src/test/java/de/neitzel/chess/search/NegamaxTest.java#L40-L56) | Fixed test positions only. |
| CHESS-06 | [ExternalUciEngine](../../../chess/src/main/java/de/neitzel/chess/uci/ExternalUciEngine.java#L99) | [ExternalUciEngineTest](../../../chess/src/test/java/de/neitzel/chess/uci/ExternalUciEngineTest.java#L104-L114) | Controlled test subprocesses. |
| CHESS-07 | [VariationTree](../../../chess/src/main/java/de/neitzel/chess/study/VariationTree.java#L66) | [VariationTreeTest](../../../chess/src/test/java/de/neitzel/chess/study/VariationTreeTest.java#L43-L61) | Retain annotations on the intended path. |
| CHESS-08 | [PgnCorpus](../../../chess/src/main/java/de/neitzel/chess/study/PgnCorpus.java#L110) | [PgnCorpusTest](../../../chess/src/test/java/de/neitzel/chess/study/PgnCorpusTest.java#L65-L79) | Use licensed local source material. |
| CHESS-09 | [Syzygy](../../../chess/src/main/java/de/neitzel/chess/endgame/Syzygy.java#L105) | [SyzygyTest](../../../chess/src/test/java/de/neitzel/chess/endgame/SyzygyTest.java#L48-L56) | No external tablebase data is required for this fallback. |
| CHESS-10 | [TacticalMotifs](../../../chess/src/main/java/de/neitzel/chess/analysis/TacticalMotifs.java#L38) | [TacticalMotifsTest](../../../chess/src/test/java/de/neitzel/chess/analysis/TacticalMotifsTest.java#L28-L33) | The line and affected squares remain visible. |
| CHESS-11 | [EngineMatches](../../../chess/src/main/java/de/neitzel/chess/tools/EngineMatches.java#L48) | [EngineMatchesTest](../../../chess/src/test/java/de/neitzel/chess/tools/EngineMatchesTest.java#L65-L83) | A sample result is not a strength guarantee. |
| CHESS-12 | [Square](../../../chess/src/main/java/de/neitzel/chess/Square.java#L9) | [SquareTest](../../../chess/src/test/java/de/neitzel/chess/SquareTest.java) and [OpenJML](../../../scripts/check-chess-openjml.py) | Constructor and parse contracts cover board bounds and non-null lowercase notation. |

### Verify the square coordinate contracts

On Linux x86_64, run the source proof and its boundary counterexample from the
repository root with the OpenJML 21.0.30 launcher.

```bash
python3 scripts/check-chess-openjml.py /path/to/openjml
```

The runner checks construction and parsing separately, with feasibility checks
at the preconditions and exits. It uses the bundled String contracts for the
parser. The Maven module tests use JDK 25.

## Further reading

[Module guide](../../../chess/README.md) · [Game history, draw claims and automatic results](game-history.md) · [Timing a local chess game](game-clock.md) · [PGN variations and annotations](pgn.md) · [Iterative deepening and budgets](iterative-search.md) · [A private main-line index](position-index.md)
