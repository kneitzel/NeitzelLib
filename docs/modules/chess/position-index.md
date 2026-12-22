# A private main-line index

Use one authorized directory of native documents at a time. The index is
disposable. Documents retain their own comments even for duplicate lines.

```mermaid
flowchart TD
    Docs[Sorted files and SHA-256] --> Mode{Direct scan?}
    Mode -->|Yes| Replay[Project every main-line position]
    Mode -->|No| Verify{Version and sources match?}
    Verify -->|Yes| Filter[Read projected rows and check trailing digest]
    Filter --> Good{Entire stream valid?}
    Good -->|Yes| Hits[Return matching file and ply]
    Good -->|No| Rebuild[Rebuild temporary index]
    Verify -->|No| Rebuild
    Rebuild --> Replay
    Replay --> Install[For rebuild verify inputs and atomically replace]
    Install --> Hits
```

```text
stop on cancellation, unreadable originals or unsupported links
match one document digest per sorted slot and verify the whole cache
on a miss replay root and each first child, write projections if requested
test each enabled filter, preserve separate file and ply for every occurrence
recheck the source digest when reopening a hit
```

After Nf3 d5 d4 Nf6 and d4 Nf6 Nf3 d5 the same rule position occurs
at ply four. The direct and indexed paths each return both hits.
Positions compare [opening keys](repertoire.md) including usable en
passant and castling rights. The material and pawn filters compare sorted
colored signatures. Check concerns the resulting position. Capture,
castling and promotion concern the incoming move. Date is a PGN prefix
and time control an exact field, never an estimate of elapsed time.

A warm query hashes all source bytes and streams the index. Processing
cost is linear in source and cache size plus file sorting. Memory holds
file references and hits, and one decoded game during a build. Returning
all common positions can therefore consume substantial memory. The digest
detects damage and is no proof of authorship. Only use trusted local
files. Rebuilds replay all documents. Deleting a source invalidates the
next indexed query, and deleting the private index removes the derived
data. Direct search never updates or purges an existing cache.

See [PositionIndex](../../../chess/src/main/java/de/neitzel/chess/study/PositionIndex.java)
and [PositionIndexTest](../../../chess/src/test/java/de/neitzel/chess/study/PositionIndexTest.java).
