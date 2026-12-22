# Probing local Syzygy tables

## Purpose and inputs

A Syzygy query uses an exact endgame position. The Fathom adapter passes its
six-field FEN, including side to move, en passant target, and half-move clock.
The user configures a Fathom executable and a directory with matching
`.rtbw` and `.rtbz` files. Some material classes require files for simpler
positions reachable by capture or promotion.

WDL describes the outcome for the side to move. The five values are win,
cursed win, draw, blessed loss, and loss. A cursed win would win without the
fifty-move rule. A blessed loss would lose without it. DTZ describes distance
toward zeroing the half-move clock, with mate as an endpoint and special
encodings for the two fifty-move-sensitive classes. The adapter exposes the
unsigned magnitude reported by Fathom. Mate in a specific number of moves
requires a distance-to-mate source.

## Invariants and steps

```mermaid
flowchart TD
    Start[Game path and search budget] --> History{Draw action or unsupported root}
    History -->|Yes| Search[Search with remaining budget]
    History -->|No| Run[Pass full FEN to the local probe]
    Run --> Reply{Known WDL and DTZ and legal PV head}
    Reply -->|No| Search
    Reply -->|Yes| Claim{Winning move yields an immediate draw}
    Claim -->|Yes| Search
    Claim -->|No| Table[Return table move and evidence]
```

```text
if history offers a draw action, search normally
reject terminal roots, castling rights and positions beyond seven pieces
query the configured native tool within the remaining time
decode WDL and DTZ, and validate the first variation move
if a winning recommendation gives the opponent an immediate draw, search normally
return the table decision, or use remaining time for search
```

The request starts one process with an argument list. A background reader
drains up to 128 KiB, and the request checks cancellation while waiting.
Timeouts, incompatible output and unavailable data yield typed statuses.

## Worked example

With `7k/8/5KQ1/8/8/8/8/8 w - - 0 1`, the tables return `Win`, DTZ
magnitude `1` and the move `Qg7#`. With
`7k/8/4K3/5Q2/8/8/8/8 b - - 0 1`, they return `Loss`, magnitude `6` and
`Kg7` for Black. With `7k/6Q1/8/8/8/8/8/4K3 b - - 0 1`, Black can capture
the queen with `Kxg7`. Fathom returns `Draw` and magnitude `0`.

## Cost and limits

A probe pays the startup, file access and lookup costs of the native process.
The table model lacks the played position sequence. The adapter checks draw
rights at the root and after a recommended winning move. Repetitions later in
a continuation require game history and search. A failed query falls back to
the regular engine, which owns the game-path rules.

## Implementation and verification

[Syzygy adapter](../../../chess/src/main/java/de/neitzel/chess/endgame/Syzygy.java) ·
[Probe fixtures and fallback test](../../../chess/src/test/java/de/neitzel/chess/endgame/SyzygyTest.java)

The three examples were checked using locally installed KQvK tables. The Java
tests use a minimal reply for each example and also cover an absent executable
and malformed output. The library distribution includes neither the native
executable nor the table data.

[Fathom repository](https://github.com/jdart1/Fathom) ·
[Lichess Syzygy data directory](https://tablebase.lichess.ovh/tables/standard/)
