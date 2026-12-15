# Repertoire decisions

## Purpose and inputs

A plan groups legal lines by opening position for one learning objective.
The active side is the learner. The first choice is the main continuation.
The remaining choices represent other taught plans.

## Invariants and steps

```mermaid
flowchart TD
    Path[Replay the path] --> Key{Position indexed?}
    Key -->|No| Outside[No lesson]
    Key -->|Yes| Note[Keep only the actual route note]
    Note --> Choice{Authored learner move?}
    Choice -->|Yes| Plan[Explain plan and typical replies]
    Choice -->|No| Mate{Avoidable mate in one?}
    Mate -->|Yes| Proof[Show mating reply]
    Mate -->|No| Unknown[Leave unreviewed]
```

```text
replay and validate all routes to the same legal key
reject conflicting plans or illegal responses
match the actual sequence separately from the position
for an untaught move, try each legal reply
report an error only if it permits immediate mate and a taught choice avoids it
```

## Worked example

After 1.e4 e5 2.Nf3 Nc6 3.Bc4, both 3...Bc5 4.c3 Nf6 5.d3 and
3...Nf6 4.d3 Bc5 5.c3 reach the black decision. Accept 5...d6 and
5...O-O. The note about playing c3 first belongs only to the first path.
After 1.f3 e5, 2.g4 permits 2...Qh4# while 2.e4 leaves e2 available.

## Cost and limits

Building replays every path and validates every taught reply. A lookup
replays the supplied moves, uses a hash lookup and compares candidate paths
linearly. The proof checks at most one reply layer per choice and generates
evasions for checking moves. Only opening positions without history-dependent
claims are in scope. No evaluation follows from absence, rarity or an
illustrative line. The author remains responsible for the taught choices.

## Implementation and verification

[Repertoire](../src/main/java/de/neitzel/chess/opening/Repertoire.java)
uses the existing opening index key, including usable en passant rights.
[RepertoireTest](../src/test/java/de/neitzel/chess/opening/RepertoireTest.java)
checks the paths, acceptable alternative, unknown move, malformed data and
the exact mating reply.

## Local practice

The desktop trainer loads the reviewed lesson, keeping its exercise position
separate from any open game. On a learner move, remember the first attempt,
assess it and show the example reply if present. Untaught but illustrated
lines keep their neutral label. Free play changes only the exercise board.

```mermaid
flowchart LR
    Question --> Hint --> Question
    Question --> Attempt --> Feedback
    Feedback --> Explore --> Retry
    Feedback --> Retry --> Question
    Feedback --> Next[Next question]
```

```text
identify the card by publisher, course, objective, revision, legal key and sorted choices
on retry or restart restore the decision, hint count and first attempt
on next advance within the selected color and start a fresh round
persist local progress by writing and atomically renaming a sibling file
```

For example, after 3...Nd4, trying 4.Nxe5 shows 4...Qg5. Returning from
free play keeps 4.Nxe5 as the first attempt. NChess
`TrainingSessionTest.resumes` verifies this sequence with a temporary
profile. The six-question deck uses a linear scan for each selection.
Profile rewrites cost linear time in stored bytes. Only one application
instance should use a given profile. The profile cannot restore a free-play
line and is never a course export.

## Local teaching packages

The desktop class `LessonPackage` creates a strict, single-source subset
of study data. Choose one variation and specify the ply before each
decision. The canonical PGN contains only the requested paths and the
freshly annotated solutions. Input headers, original annotations,
personal progress and account details are outside the projection.

```mermaid
flowchart TD
    Path[Original move paths and authored questions] --> Verify[Validate routes and all legal answers]
    Verify --> Rebuild[Rebuild annotated PGN and static worksheet]
    Rebuild --> Match{Received files match exactly?}
    Match -->|No| Reject[Do not import]
    Match -->|Yes| Local[Confirm permission for private practice]
    Local --> Check{Separate evidence for this exact edition?}
    Check -->|No| Stop[No re-export or printing]
    Check -->|Yes| Write[Write fresh directory and verify round trip]
```

```text
restrict names and size, reject links, extra files and unsupported versions
read UTF-8 companion, require one consistent attribution per task
replay UCI paths, verify mover and solutions, generate a clean variation tree
compare deterministic PGN, SHA-256, canonical metadata and escaped HTML
allow private practice only after authorization
re-export only after separate permission and exact digest confirmation
```

For the path e4 e5 the learner is White. The answer g1f3 becomes Nf3.
Changing the side to Black or the answer to g1g5 invalidates the package.
A lawful file can still be unsuitable for redistribution. A digest only
binds bytes. It cannot prove who the author is. The desktop
`LessonPackageTest` exercises altered files and a complete exchange.

Runtime includes legal generation along each supplied path. Space is
bounded by the three size-limited files and the reconstructed tree. A
package holds at most 50 questions with up to 200 prior plies and 20
answers per question. PGN tags and SAN are described in the
[study handbook](nchess-study.md).
