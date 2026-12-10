# Saving and indexing native chess documents

## Purpose and inputs

A native game document contains a persistent UUID, the initial position,
ordered variation nodes, selected node, metadata, comments and numeric
glyphs. It can also carry a played line with its clock balances and engine
evidence keyed by node ID. The played line stays intact when the study's
main continuation changes.

## Invariants and steps

```mermaid
flowchart TD
    Edit[Study and optional played-game record] --> Snapshot[Copy the independent document]
    Snapshot --> Encode[Encode version, IDs, children, moves and annotations]
    Encode --> Temp[Write and flush a temporary file in destination folder]
    Temp --> Move[Atomically replace the saved document]
    Move --> Header[Read UUID and tags for collection index]
    Header --> Search[Filter by either player, date, result, opening or ECO]
    Search --> Open[Open by UUID and replay all legal edges]
    Open --> Restore[Restore cursor and node annotations]
```

```text
store move edges with their saved IDs and ordered children
write a complete versioned file next to the destination and flush it
replace the destination atomically
rebuild index entries from the archive filenames and their headers
open a selected ID and replay its edges from the initial position
validate the clock's active side and restore the cursor
```

## Worked example

A collection may contain two games between the same players on different
dates. Searching by either name returns both entries. Combining a date
prefix, `0-1` and ECO `C20` finds the intended one. The selection uses the
document's UUID. When opened, any nested variants continue in their saved
order and comments still belong to their original nodes.

## Cost and limits

Restoring a tree replays one legal move per edge. The native format bounds
file size and entry counts. A rejected write leaves the previous complete
document in place. Index rebuild reads only metadata from the stored
properties and keeps malformed headers as individual failures. Full
validation, including legal move replay, occurs when opening a result.

NChess saves recovery copies after a short editing pause and before closing
a changed study. It offers explicit recovery so an existing live or study
document can remain in place while the user decides. The default local
data directory is `~/.nchess`; `-Dnchess.dataDir` overrides it.

## Implementation and verification

[Native document](../src/main/java/de/neitzel/chess/study/GameDocument.java) ·
[File format and replay](../src/main/java/de/neitzel/chess/study/GameDocuments.java) ·
[Archive index](../src/main/java/de/neitzel/chess/study/GameArchive.java) ·
[File and index tests](../src/test/java/de/neitzel/chess/study/GameDocumentsTest.java)
