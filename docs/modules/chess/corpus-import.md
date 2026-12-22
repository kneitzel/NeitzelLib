# Reproducible PGN corpus import

An offline import reads a licensed UTF-8 PGN source one game at a
time. Finished standard games can be filtered by minimum rating
on both sides. A duplicate key covers the start, played main line,
players, date, round and result. Annotations can differ without
creating another observation of the same game.

```text
stream games using the shared PGN reader
skip records excluded by the source filters
hash the stable game identity and skip repetitions
write canonical PGN and compute SHA-256
write provenance and counts into the same archive
publish the finished archive by atomic rename
```

```mermaid
flowchart TD
    Source[Licensed UTF-8 PGN] --> Parse[Read one game]
    Parse --> Accept{Passes filter and new identity?}
    Accept -->|Yes| Append[Write canonical game and update checksum]
    Accept -->|No| Count[Count filtered or duplicate game]
    Append --> End{End of input?}
    Count --> End
    End -->|No| Parse
    End -->|Yes| Manifest[Write versioned provenance manifest]
    Manifest --> Publish[Atomically publish the archive]
```

The example corpus contains a game twice, a game below the rating
limit and an unfinished game. Importing it with a minimum rating of
1200 accepts one game, skips one duplicate and filters two. The
manifest includes the source URI, license, filter, format version
and input and output checksums. The test corpus is synthetic and
uses the repository's MIT terms.

Memory holds the current game and a set of accepted identities
rather than the accumulated game trees. Duplicate storage grows
linearly with accepted records. The output is a ZIP containing
games and manifest together. A failed parse or cancelled build
leaves the previous archive available. A supported filesystem
must provide atomic replacement in the output directory.

See [PgnCorpus.java](../../../chess/src/main/java/de/neitzel/chess/study/PgnCorpus.java)
and its [roundtrip and interruption tests](../../../chess/src/test/java/de/neitzel/chess/study/PgnCorpusTest.java).
