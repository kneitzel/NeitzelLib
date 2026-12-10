# Editing a game as a variation tree

## Purpose and inputs

NChess has a live game and an independent study document. When it first opens
the study, it copies the known played line. A study cursor is a stable node ID.
The board, notation and comment panels show the same selected node and its path.

## Invariants and steps

```mermaid
flowchart TD
    Live[Live game chronology] --> Copy[Copy known moves into the study on entry]
    Copy --> Study[Independent variation editor]
    Tree[Tree navigation] --> Cursor[Select stable node ID]
    Study --> Cursor
    Cursor --> View[Show node position, SAN path and comments]
    View --> Play[Play a legal move on the study board]
    Play --> Study
    View --> Edit[Annotate, promote, delete, undo or redo]
    Edit --> Study
```

```text
choose a node by ID and read its path
show the position and annotations from the same document snapshot
on a study-board move, select the existing child or add a new legal child
apply annotations to the active ID and preserve other paths
after undo or redo, keep the same ID if it survives
otherwise select its nearest surviving ancestor
```

## Worked example

Open a game containing `1. e4 e5 2. Nf3` in the analysis tab. Go back to
`1. e4` and play `c5` on the board to create a different Black response.
After `1... c5`, add both `2. Nf3` and `2. c3`. Select `2. c3`, add a
comment and `$1`, then make it the main continuation after `1... c5`.
Deleting the branch and undoing the edit restores the same node ID and its
annotations. The live game still contains the original moves.

## Cost and limits

A navigation step reads only the selected ancestry. An edit obtains a fresh
tree snapshot and rebuilds the visible tree items while restoring expansion
and cursor state. Tree traversal is iterative. Comments before and after the
move and PGN glyphs are stored on the node. Entering the independent study
pauses live time and invalidates pending computer work.

## Implementation and verification

[Variation tree and stable IDs](variation-tree.md) ·
[Reversible editing](variation-editing.md) · [Local play](nchess-play.md)

The NChess headless tests exercise nested editing and validate that the
live path remains unchanged. Its native smoke check edits in analysis mode,
verifies the corresponding board marker and switches back to the paused game.
