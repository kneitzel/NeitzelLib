# Exchanging games and edited positions

## Purpose and inputs

NChess reads PGN games from UTF-8 files or the text clipboard. PGN exports
include tags, legal move order, recursive variations, comments and glyphs
that the standard can represent. Native documents also retain local IDs,
clock snapshots and saved analysis evidence. FEN transfers one position
with all six standard fields.

## Invariants and steps

```mermaid
flowchart TD
    Input[PGN file or clipboard text] --> Decode[Read one game at a time]
    Decode --> Valid[Collect valid documents]
    Decode --> Problem[Report damaged game and continue at a recognizable boundary]
    Valid --> Choose[User selects a game]
    Choose --> Open[Open independent study]
    Draft[Edit individual pieces and FEN fields] --> Validate[Validate complete snapshot with core FEN parser]
    Validate -->|Valid| Target[Open study or start a new local game]
    Validate -->|Invalid| Keep[Keep draft and opened game]
```

```text
parse PGN records independently
on a damaged record, report its token and resume at a visible boundary
open a selected game only after validating its full tree
construct the placement and five remaining draft fields
parse the resulting FEN before substituting the current position
```

## Worked example

A valid opening followed by an illegal `1. e5` game and another valid game
produces two selectable results and one diagnostic. A candidate FEN with
en passant on `d6` after Black moved its `d`-pawn two squares requires a
half-move clock of zero. Leaving the clock at one keeps the position editor
open so the fields can be corrected.

## Cost and limits

The tolerant scanner uses the same SAN and recursive-variation parser as
strict import. It can recover at a game result marker or a new recognizable
tag block. A malformed lexical token that consumes the rest of the file,
such as an unclosed brace comment, can prevent recovery of later games.
PGN output rejects a comment character that cannot be represented safely.
Use the native format for arbitrary local comments and analysis data.

## Implementation and verification

[PGN parser and recovery](../src/main/java/de/neitzel/chess/study/Pgn.java) ·
[Recovery fixtures](../src/test/java/de/neitzel/chess/study/PgnRecoveryTest.java) ·
[FEN checks](fen.md) · [Native document](game-archive.md)

NChess tests reimport an exported annotated nested variation and verify all
position-editing fields, including rejection of inconsistent en passant data.
