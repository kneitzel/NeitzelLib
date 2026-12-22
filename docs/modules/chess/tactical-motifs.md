# Explaining tactical motifs in legal variations

## Purpose and inputs

The motif detector consumes a starting position and a legal continuation.
Each explanation identifies a half-move offset, attacking side, occupied
or vacated squares, an evidence label and a replayable line. It supplements
the ordinary score.

## Invariants and steps

```mermaid
flowchart TD
    PV[Legal candidate or variation] --> Replay[Replay the next move]
    Replay --> Geometry[Compare attack squares and occupied ray segments]
    Geometry --> Pattern{Recognized pattern}
    Pattern -->|Pin, skewer or discovered attack| Record[Record its squares and legal move]
    Pattern -->|Fork or mate threat| Defenses[Test legal replies and immediate follow-ups]
    Defenses -->|Reply defeats the checked follow-up| Defense[Return the legal counterexample]
    Defenses -->|All allow the follow-up| Proof[Return a confirmed local witness]
    Pattern -->|None| Score[Keep ordinary evaluation]
```

```text
replay every candidate before annotating its effect
test significant targets reached from the moved piece
scan rays for a king behind a pinned piece or in front of a skewered piece
compare the original and new attack rays to detect a newly exposed slider
check real defenses when claiming an immediate fork follow-up or mate
```

## Worked example

A White knight moving from `e4` to `f6` attacks the queen on `e8` and
the rook on `h5` in the fixture. The engine can exhibit a legal reply
after which neither original target yields the checked immediate exchange
gain. The evidence is a threat and includes that defense for replay.

A separate position uses `Qg5 Kh7 Qg7#`. Before recording a confirmed
mate threat, the detector examines each legal Black defense and finds
a legal mate on White's next turn. Absolute pins, king skewers and newly
opened slider rays provide geometric evidence with the participating squares.

## Cost and limits

Ray scans visit at most seven squares per direction. Fork verification
checks legal defenses and a local exchange score. A positive exchange
after every immediate reply is a bounded material statement. Mate-threat
verification is limited to direct mate in one after a reply. The
hypothetical waiting position is used for discovery only. Every returned
move is replayed from the real position and has ordinary legality.

## Implementation and verification

[Structured motif detector](../../../chess/src/main/java/de/neitzel/chess/analysis/TacticalMotifs.java) ·
[Curated legal motifs and defense](../../../chess/src/test/java/de/neitzel/chess/analysis/TacticalMotifsTest.java) ·
[Static exchange scoring](quiescence.md)
