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

[Repertoire](../../../chess/src/main/java/de/neitzel/chess/opening/Repertoire.java)
uses the existing opening index key, including usable en passant rights.
[RepertoireTest](../../../chess/src/test/java/de/neitzel/chess/opening/RepertoireTest.java)
checks the paths, acceptable alternative, unknown move, malformed data and
the exact mating reply.
