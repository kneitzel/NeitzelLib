# Building and checking the offline application image

## Purpose and inputs

NChess uses the normal Maven package phase to make a host-native
application image with JDK 25. The application and NeitzelLib JARs are on
the launcher class path. JavaFX base, graphics and controls are loaded from
the platform-specific modular JARs, through a module path relative to the
packaged application directory.

## Invariants and steps

```mermaid
flowchart TD
    Build[Build both NeitzelLib snapshots and NChess] --> Stage[Stage the app, libraries and notices]
    Stage --> Modules[Place only native JavaFX classifiers on their module path]
    Stage --> Java[Create bundled Java runtime using jpackage]
    Modules --> Launcher[Host-specific launcher]
    Java --> Launcher
    Launcher --> Check[Run locally without network]
    Check --> Roundtrip[Play a game and validate PGN and native study round-trip]
```

```text
resolve the platform dependencies during the build
stage runtime dependencies and corresponding notices
package the launcher with a local Java runtime and named JavaFX modules
start the built executable with --smoke-test in an offline environment
inspect the app resources, native classifiers and runtime legal notices
```

## Worked example

On macOS, the built launcher is
`target/app/NChess.app/Contents/MacOS/NChess`. On Linux it is
`target/app/NChess/bin/NChess`. On Windows use
`target\app\NChess\NChess.exe` on a Windows build machine.
Pass `--smoke-test` to validate the real application window, play Fool's
Mate and open and export the original teaching game.

## Cost and limits

Maven build resolution may use the network. The packaged executable needs
the target operating system's native display stack and has local chess
logic, original sample data and its own Java runtime. Larger data sets
and native engines can be configured locally. The platform image is built
separately on each OS. Automated headless JavaFX test runs can use a
virtual display on Linux.

## Implementation and verification

[Desktop integration](nchess-desktop.md) · [Native document](game-archive.md) ·
[PGN and FEN exchange](nchess-interchange.md)

NChess's `THIRD-PARTY-NOTICES.md` and bundled license directory describe
the packaged sources and original sample assets. The workspace effort
records actual test platforms and results.

[JDK 25 packaging guide](https://docs.oracle.com/en/java/javase/25/jpackage/packaging-overview.html)
