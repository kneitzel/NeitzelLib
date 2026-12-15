# Chess library handbook

```mermaid
flowchart LR
    Console[Console application] --> Chess[chess]
    Desktop[JavaFX application] --> Presentation[chessfx]
    Presentation --> Chess
    Presentation --> JavaFX[JavaFX controls]
```

## Package layout

The shared board model and rules live in `de.neitzel.chess`. Packages
below it compile into the same Maven artifact.

| Subpackage | Responsibility |
| --- | --- |
| `game` | Played games, clocks and adjudication along the known path |
| `notation` | FEN, SAN and UCI coordinates for one position or move |
| `study` | Annotated game trees, editing, PGN and the versioned document archive |
| `evaluation` | Static scores and their feature breakdown |
| `search` | Search limits, reversible exploration, score bounds and results |
| `analysis` | Candidate reports and tactical evidence |
| `opening` | Opening data, reconstruction and search fallback |
| `endgame` | Endgame plans, exact mate distances and tablebase probes |
| `uci` | UCI protocol and external engine processes |
| `tools` | Repeatable matches and offline tuning |

These dependencies show how the game, analysis and adapters build on
the board rules. The study keeps document restoration with the variant
tree. The search uses the checked board traversal and shares its legal
move lists with adjudication.

```mermaid
flowchart TD
    Uci[UCI adapters] --> Analysis[Move analysis]
    Uci --> Notation[Position and move notation]
    Analysis --> Search[Search]
    Opening[Opening data and choices] --> Study[Study and documents]
    Opening --> Search
    Endgame[Endgame plans and probes] --> Search
    Tools[Matches and tuning] --> Study
    Tools --> Search
    Study --> Notation
    Study --> Game[Game and adjudication]
    Search --> Game
    Search --> Evaluation[Static evaluation]
    Search --> Core[Board, moves and rules]
    Game --> Core
    Evaluation --> Core
    Notation --> Core
```

## Chapters

- [Square notation](square-notation.md)
- [Position snapshots](position.md)
- [FEN interchange](fen.md)
- [Geometric attacks and move candidates](move-geometry.md)
- [Make and unmake a move](make-unmake.md)
- [Legal moves and Perft](legal-moves.md)
- [Game history and adjudication](game-history.md)
- [Variation tree](variation-tree.md)
- [Reversible variation editing](variation-editing.md)
- [SAN and UCI move notation](move-notation.md)
- [PGN variations and annotations](pgn.md)
- [Material and phase-weighted squares](static-evaluation.md)
- [Explainable positional features](positional-features.md)
- [Fixed-depth Negamax with alpha-beta pruning](negamax.md)
- [Quiescence and exchange ordering](quiescence.md)
- [Incremental keys and transpositions](transpositions.md)
- [Iterative deepening and budgets](iterative-search.md)
- [Candidate analysis and explanations](candidate-analysis.md)
- [Reproducible PGN corpus import](corpus-import.md)
- [Position-indexed opening data](opening-index.md)
- [Repertoire decisions and transpositions](repertoire.md)
- [Checking short training tasks](training-goals.md)
- [Choosing and leaving the opening book](book-selection.md)
- [Pawn endgame patterns and teaching variations](pawn-endgames.md)
- [Elementary queen and rook mates](elementary-mate.md)
- [Lucena and Philidor rook endgames](rook-endgames.md)
- [Probing local Syzygy tables](syzygy.md)
- [Running the reference engine over UCI](uci-engine.md)
- [Analyzing with an external UCI engine](uci-client.md)
- [Laying out the JavaFX chessboard](javafx-board.md)
- [Requesting legal moves from the JavaFX board](javafx-input.md)
- [Displaying check, last move and analysis annotations](javafx-markings.md)
- [Connecting the NChess desktop workspace](nchess-desktop.md)
- [Playing a local game in NChess](nchess-play.md)
- [Timing a local chess game](game-clock.md)
- [Editing a game as a variation tree](nchess-study.md)
- [Saving and indexing native chess documents](game-archive.md)
- [Searching one private collection by position](position-index.md)
- [Analyzing a position or a complete game](nchess-analysis.md)
- [Exchanging games and edited positions](nchess-interchange.md)
- [Configuring local data and external engines](nchess-settings.md)
- [Measuring correctness, runtime and match results](engine-measurement.md)
- [Comparing complete and selective search](search-variants.md)
- [Tuning classical evaluation weights offline](texel-tuning.md)
- [Incremental NNUE evaluation](nnue.md)
- [Policy and value search with PUCT](puct.md)
- [Explaining tactical motifs](tactical-motifs.md)
- [Exploring openings and endgame lessons](nchess-knowledge.md)
- [Building and checking the offline image](nchess-package.md)
- [Working through the bundled teaching game](nchess-teaching-game.md)

The presentation module maps screen cells to the same squares. With White
at the bottom, the top-left cell is a8. Turning the board places h1 at
that cell. The shared square constructor validates the resulting coordinates.

```mermaid
flowchart TD
    Cell[Column from left and row from top] --> Orientation{Side at bottom}
    Orientation -->|White| White[File is column and rank is 7 minus row]
    Orientation -->|Black| Black[File is 7 minus column and rank is row]
    White --> Square[Construct and validate shared square]
    Black --> Square
```

## Maintaining the handbook

Use the [chapter template](chapter-template.md) for each implemented algorithm.
From `chess/docs/tools/`, run the pinned checker with a Node.js version declared in tools/package.json.

```sh
npm ci --ignore-scripts
npm run check
```

The check parses each Mermaid block and resolves local links and Markdown
headings. It reports the file and source line for each failure. The Java
build and runtime use Maven. Node.js is used only for the handbook check.

From the NeitzelLib checkout, generate and check production and test JavaDoc
with the same reactor and toolchain used for the tests.

```sh
./mvnw -B -ntp -pl chess,chessfx -am verify javadoc:test-javadoc
```

[Mermaid parser API](https://mermaid.js.org/config/usage.html#syntax-validation-without-rendering)
