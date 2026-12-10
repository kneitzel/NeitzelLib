# Exploring openings and endgame lessons

## Purpose and inputs

NChess queries the opening index with the selected position and known path.
With an installed index it shows the observations and dataset version.
The bundled reference book is rebuilt from four original illustrative
PGNs. Their outcomes are synthetic labels for testing the counting
algorithm. Endgame lessons present geometric heuristics, verified reference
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
use the configured book or rebuild the illustrative book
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

## Cost and limits

Book retrieval is by normalized position. The learning view computes
lessons away from the JavaFX thread and rejects stale results. A missing
external book falls back to the built-in illustrative data. Missing table
files leave regular play and analysis available.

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
