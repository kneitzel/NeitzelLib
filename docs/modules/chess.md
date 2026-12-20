# Standard chess rules, game records and analysis

[Handbook](../README.md) · [Integration paths](../integration.md) · [Packages](../packages.md#chess) · [Build and diagnosis](../operations.md)

**`de.neitzel.lib:chess`** · [Module POM](../../chess/pom.xml)

Use the Java domain library for position validation, play, analysis and interchange. The [algorithm handbook](../../chess/docs/README.md) contains the detailed treatment of board traversal, notation, endgames, opening data, evaluation, search, training and engines.

## Integration
<!-- doc: id=chess.use kind=task audience=developer -->
<!-- relates: CHESS-01 CHESS-02 CHESS-03 CHESS-04 CHESS-05 CHESS-06 CHESS-07 CHESS-08 CHESS-09 CHESS-10 CHESS-11 -->

1. Parse an initial position with `Fen.parse`. Use `ChessRules.legalMoves` for UI choices. A pseudo-legal move alone may leave the king in check. Keep the chronological position path when adjudicating or searching.
2. Record accepted moves through `Game.play`. For timed play, pass a validated move through `GameClock.completeMove` and let the action report whether play continues. On an expired flag the action must stay untouched.
3. For batch PGN input use `Pgn.importGames` and inspect failures alongside the successful records. Keep the original file and identify the affected records before editing an archive.
4. For analysis, supply the relevant position history and a bounded search. Treat an external UCI process as optional. Check legal responses before offering the result to the user.

## Functional specification

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| CHESS-01 | An en passant capture would expose the moving side’s king. | The capture is excluded from legal play. |
| CHESS-02 | The same eligible position is encountered repeatedly. | The game distinguishes claimable repetition from automatic termination. |
| CHESS-03 | Restore clock balances and try to move after expiry. | Both balances are restored and the expired side cannot commit the move. |
| CHESS-04 | Import a batch containing malformed games. | Invalid records are reported separately from accepted games. |
| CHESS-05 | Search for a repetition claim with and without its preceding history. | The path distinguishes an available or announced claim from the same board alone. |
| CHESS-06 | An external engine returns an illegal result or stays silent. | The caller reclaims the offending engine process. |
| CHESS-07 | Two move orders lead to the same position. | Their tree nodes keep separate parents and histories. |
| CHESS-08 | Abort a corpus rebuild or supply a malformed game. | The previous output bytes survive both failures. |
| CHESS-09 | Select a move with no usable tablebase source. | The decision can fall back to search. |
| CHESS-10 | Analyze a fork with a legal refutation. | The explanation calls the fork a threat. |
| CHESS-11 | Run a paired engine schedule with swapped colors. | The report records both color assignments and the measured result interval. |

## Implementation
<!-- doc: id=chess.structure kind=implementation audience=developer -->
<!-- relates: CHESS-01 CHESS-02 CHESS-03 CHESS-04 CHESS-05 CHESS-06 CHESS-07 CHESS-08 CHESS-09 CHESS-10 CHESS-11 -->

`Position` and `Move` are shared across the rules, history and presentation layers. `ChessRules` filters candidate moves for king safety. `Game` tracks history and termination. `GameClock` uses an injected monotonic time source. A FEN describes a position and counters. Restoring repetition history requires the played path.

`Pgn` separates record recovery from loading one strict document. `Negamax` uses the search path and supplied evaluation function. `ExternalUciEngine` negotiates options and consumes a bounded engine response. The [board control](chessfx.md) submits requests to the application, which decides how to update the game.

An [archive import](../../chess/docs/corpus-import.md) produces a reproducible local corpus. A [variation tree](../../chess/docs/variation-tree.md) preserves independent histories even when branches reach the same position. Track [tactical evidence](../../chess/docs/tactical-motifs.md), [tablebase availability](../../chess/docs/syzygy.md) and [engine measurements](../../chess/docs/engine-measurement.md) separately from the legal game result.

## Operations
<!-- doc: id=chess.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: CHESS-01 CHESS-02 CHESS-03 CHESS-04 CHESS-05 CHESS-06 CHESS-07 CHESS-08 CHESS-09 CHESS-10 CHESS-11 -->

To reproduce a rule issue, capture the initial FEN, legal moves in order, claimed result and clock readings. Compare board state and history independently. For a corpus error, isolate the failed record and compare the number of accepted games before replacing any index. Use only separately authorized engines, datasets and game records. The library version and a downstream desktop application’s pinned dependency may differ.

Run `./mvnw -pl chess -am test` from the repository root. Inspect [the run conditions](../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=chess.check kind=reference audience=developer -->
<!-- relates: CHESS-01 CHESS-02 CHESS-03 CHESS-04 CHESS-05 CHESS-06 CHESS-07 CHESS-08 CHESS-09 CHESS-10 CHESS-11 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| CHESS-01 | [ChessRules](../../chess/src/main/java/de/neitzel/chess/ChessRules.java#L44) | [ChessRulesTest](../../chess/src/test/java/de/neitzel/chess/ChessRulesTest.java#L74-L79) | Check the occupied squares after the capture. |
| CHESS-02 | [Game](../../chess/src/main/java/de/neitzel/chess/game/Game.java#L133) | [GameTest](../../chess/src/test/java/de/neitzel/chess/game/GameTest.java#L57-L74) | Use the played history. |
| CHESS-03 | [GameClock](../../chess/src/main/java/de/neitzel/chess/game/GameClock.java#L133) | [GameClockTest](../../chess/src/test/java/de/neitzel/chess/game/GameClockTest.java#L61-L75) | Controlled monotonic time source. |
| CHESS-04 | [Pgn](../../chess/src/main/java/de/neitzel/chess/study/Pgn.java#L81) | [PgnRecoveryTest](../../chess/src/test/java/de/neitzel/chess/study/PgnRecoveryTest.java#L55-L72) | Inspect the actual source record separately. |
| CHESS-05 | [Negamax](../../chess/src/main/java/de/neitzel/chess/search/Negamax.java#L130) | [NegamaxTest](../../chess/src/test/java/de/neitzel/chess/search/NegamaxTest.java#L38-L54) | Fixed test positions only. |
| CHESS-06 | [ExternalUciEngine](../../chess/src/main/java/de/neitzel/chess/uci/ExternalUciEngine.java#L99) | [ExternalUciEngineTest](../../chess/src/test/java/de/neitzel/chess/uci/ExternalUciEngineTest.java#L102-L112) | Controlled test subprocesses. |
| CHESS-07 | [VariationTree](../../chess/src/main/java/de/neitzel/chess/study/VariationTree.java#L66) | [VariationTreeTest](../../chess/src/test/java/de/neitzel/chess/study/VariationTreeTest.java#L41-L59) | Retain annotations on the intended path. |
| CHESS-08 | [PgnCorpus](../../chess/src/main/java/de/neitzel/chess/study/PgnCorpus.java#L110) | [PgnCorpusTest](../../chess/src/test/java/de/neitzel/chess/study/PgnCorpusTest.java#L63-L77) | Use licensed local source material. |
| CHESS-09 | [Syzygy](../../chess/src/main/java/de/neitzel/chess/endgame/Syzygy.java#L105) | [SyzygyTest](../../chess/src/test/java/de/neitzel/chess/endgame/SyzygyTest.java#L46-L54) | No external tablebase data is required for this fallback. |
| CHESS-10 | [TacticalMotifs](../../chess/src/main/java/de/neitzel/chess/analysis/TacticalMotifs.java#L38) | [TacticalMotifsTest](../../chess/src/test/java/de/neitzel/chess/analysis/TacticalMotifsTest.java#L26-L31) | The line and affected squares remain visible. |
| CHESS-11 | [EngineMatches](../../chess/src/main/java/de/neitzel/chess/tools/EngineMatches.java#L48) | [EngineMatchesTest](../../chess/src/test/java/de/neitzel/chess/tools/EngineMatchesTest.java#L63-L81) | A sample result is not a strength guarantee. |

## Further reading

[Module guide](../../chess/README.md) · [Game history, draw claims and automatic results](../../chess/docs/game-history.md) · [Timing a local chess game](../../chess/docs/game-clock.md) · [PGN variations and annotations](../../chess/docs/pgn.md) · [Iterative deepening and budgets](../../chess/docs/iterative-search.md) · [A private main-line index](../../chess/docs/position-index.md)
