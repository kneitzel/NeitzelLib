# Exploring openings and endgame lessons

## Purpose and inputs

NChess queries the opening index with the selected position and known path.
The offline dictionary has 3,865 named positions, independent of the selected
observations. The four original illustrative games have synthetic outcomes.
A local book or PGN replaces these counts and may supply additional labels. Endgame lessons present geometric heuristics, verified reference
positions, exact elementary mates and optional Syzygy values.

## Invariants and steps

```mermaid
flowchart TD
    Cursor[Current study node and history] --> Book[Read position index and opening name]
    Cursor --> Endgame[Check material and available endgame sources]
    Book --> Counts[Show legal candidates and observation counts]
    Endgame --> Proof[Show evidence type and related logical squares]
    Counts --> Adopt[Insert a chosen candidate as a study variation]
    Proof --> Replay[Replay legal evidence without editing the study]
```

```text
use the verified selection or the clearly labeled illustrative book
look up names independently of counts, showing the distance to the match
filter position-index candidates through legal moves
label counts, heuristic patterns, verified endings and table values separately
use the appropriate verified move list for the teaching preview
```

## Worked example

After `1. e4 c5`, the sample book identifies B20, Sicilian Defense, and
offers `Nf3` and `Nc3` as observed moves. The user can add either to the
tree. Open a pawn opposition FEN to see its marked key squares and finite
search continuation. The Lucena reference in the rook-endgame chapter
plays a bridge-building line. A three-piece queen mate displays its exact
mate distance and step motivations. Syzygy keeps the WDL class and DTZ
magnitude separately.

## Switching a local file safely

The settings editor prepares a candidate on a worker before changing
preferences. The current snapshot stays usable during the check.

```mermaid
flowchart TD
    Select[Select local index or PGN] --> Hash[Hash the selected file]
    Hash --> Check{Expected digest matches or empty?}
    Check -->|No| Keep[Keep previous settings]
    Check -->|Yes| Same{Same loaded path and digest?}
    Same -->|Yes| Save[Save preferences atomically]
    Same -->|No| Load[Parse and hash the same stream]
    Load --> Valid{Nonempty valid data and same digest?}
    Valid -->|No| Keep
    Valid -->|Yes| Save
    Save -->|Failure| Keep
    Save -->|Success| Publish[Share snapshot between play and study]
```

```text
hash file and check the optional pin
reuse an active matching snapshot or decode while verifying the observed digest
for PGN count the first twelve plies of finished games from the normal start
only after successful validation save path and digest together
publish the prepared settings only if the atomic save succeeds
```

For example, after a book is replaced at the same path the previously
saved digest fails. Supplying the new trusted digest or clearing the field
starts a new selection. A second change during parsing fails the second
digest check. An unpinned first import cannot authenticate its origin.
In a PGN each game record counts separately, even if the file repeats it.

## Cost and limits

Book retrieval is by normalized position. The learning view computes
lessons away from the JavaFX thread and rejects stale results. A missing
external book falls back to the built-in illustrative data. Missing table
files leave regular play and analysis available. The dictionary loads once.
A selected version loads on first use after restart and is shared by
both consumers. Explicitly saving settings checks the file again.
Hashing is linear in file bytes. Decoding also validates keys and moves.
The snapshot holds all distinct keys, names and candidates. A switch
can briefly require memory for both versions. PGN processing replays
the entire main line and variations even though only early main-line
moves count. Very large corpora should be aggregated offline.

## Implementation and verification

[Rebuild the illustrative book](../src/main/java/de/neitzel/chess/opening/TeachingOpenings.java) ·
[Original bundled samples](../src/main/resources/de/neitzel/chess/opening/teaching-openings.pgn) ·
[Pawn endings](pawn-endgames.md) · [Rook endings](rook-endgames.md) ·
[Elementary mate](elementary-mate.md) · [Syzygy](syzygy.md)

From a built NeitzelLib checkout, rebuild the deployment-neutral book with
`java -cp chess/target/classes de.neitzel.chess.opening.TeachingOpenings /tmp/teaching-book.tsv`.
The original illustrative PGN uses the NeitzelLib MIT license. The small
set of ECO labels follows the Lichess opening-name reference.

[Lichess opening names and license](https://github.com/lichess-org/chess-openings)
