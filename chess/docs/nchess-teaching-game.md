# Working through the bundled teaching game

## Purpose and inputs

The original NChess teaching game demonstrates the path from an opening
index to an annotated tree and a verified elementary ending. It contains
a constructed legal move sequence and editorial comments. Its positions
serve as a guided demonstration of the algorithms.

## Invariants and steps

```mermaid
flowchart LR
    Build[Rebuild the four-game illustrative opening index] --> Open[Open the bundled teaching PGN]
    Open --> Opening[After e4 and c5 identify B20]
    Opening --> Fork[Replay the knight fork and a legal defense]
    Fork --> Endgame[At rook versus king replay the exact mate]
    Endgame --> Export[Export PGN and save a native document]
    Export --> Reopen[Reopen and compare all variants and annotations]
```

```text
use the Lehre tab at the node after 1... c5
open the nested branch 1... e5 and its second-move alternatives
at 11.Nxg6, replay 11... fxg6 as a defense to the apparent fork
after 34.Rxb6, read the three-piece rook-mate distance and step through the plan
save or export the annotated tree and reopen it
```

## Worked example

In NChess choose “Datei” and “Lehrpartie öffnen.” The branch after
`1. e4` contains both `1... c5` and `1... e5`. The latter branches at
White's second move into `Nf3` and `Bc4`. At `11. Nxg6` the knight
attacks a bishop and a rook, and `11... fxg6` removes the attacker.
The main line later enters the exact K+R versus K model at the position
`8/4k3/1R6/8/8/8/8/5K2 b - - 0 34`. The verified distance there is 26
half-moves with optimal play. The included line ends with `47. Ra6#`.

## Cost and limits

The sample runs without a downloaded database or external engine. The
illustrative book counts represent synthetic results, and the teaching
game uses its own constructed moves and notes. Native game documents keep
cursor identity and application-specific evidence in addition to the
standard PGN content.

## Implementation and verification

[Rebuild the opening book](nchess-knowledge.md) · [Tactical evidence](tactical-motifs.md) ·
[Elementary mate oracle](elementary-mate.md) · [Archive file format](game-archive.md)

The NChess launcher validates the demonstration when invoked with
`--smoke-test`. Its headless test exercises the same PGN import, position
history, book, tactic, endgame and native document operations.
