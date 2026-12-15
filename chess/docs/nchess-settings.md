# Configuring local data and external engines

## Purpose and inputs

NChess stores local playing defaults, the board orientation and theme, an
optional opening book, a Fathom binary and Syzygy directory, and a selected
external UCI engine. A preferences file in the application data directory
restores the same choices at the next launch. An empty engine path selects
the reference engine.

## Invariants and steps

```mermaid
flowchart TD
    Form[Read complete settings dialog] --> Store[Atomically write preferences]
    Store --> Change{Search resources changed?}
    Change -->|No| Display[Keep the live search and refresh display]
    Change -->|Yes| Cancel[Cancel and invalidate the old search]
    Cancel --> Request[Capture new source and options for each request]
    Request --> UCI{External engine configured and usable}
    UCI -->|Yes| Negotiate[Negotiate option names, types and bounds]
    Negotiate --> Search[Search with provided request limits]
    UCI -->|No or failed| Local[Use valid book, table or built-in search]
    Search --> Apply[Apply only the current legal answer]
    Local --> Apply
```

```text
save the validated settings before changing the active configuration
invalidate the active request only when its engine or resources change
on external startup, apply only advertised options with valid values
preserve compatibility by negotiating MultiPV separately
when external lookup fails, use the internal engine with the remaining time
```

## Worked example

A setting of `Hash=32` applies when the external engine declares a spin
option named “Hash” whose range includes 32. A renamed executable displays
a notice in the application. In Settings, “Integrierte Engine nutzen”
clears the engine path. The current game remains in place and the new
engine uses its own request.

The optional `notation` and `reducedMotion` fields default to international
initials and a visible drag preview. The high-contrast palette is a third
board theme. German piece letters apply to individual SAN tokens in the
presentation. For example, `bxa8=Q+` appears as `bxa8=D+`. Comments,
PGN, UCI, saved moves and the promotion keys retain their original text.

## Cost and limits

Preferences are small and local. The UCI process starts per request and
supports bounded search and cancellation. Configured boolean, numeric,
combo and text options are limited to declarations received in the
handshake. From the active position the reference game can choose a book
move, consult installed tablebases or search; the study preserves its
actual engine identification and omits unavailable feature terms.

## Implementation and verification

[UCI client and supported settings](../src/main/java/de/neitzel/chess/uci/ExternalUciEngine.java) ·
[Opening book selection](book-selection.md) · [Local Syzygy](syzygy.md)

Tests reopen saved settings after a simulated missing engine, verify
option negotiation with a separate JVM and reject old moves after a
configuration change.
