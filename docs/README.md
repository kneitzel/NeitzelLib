# NeitzelLib product handbook

[Repository and Maven setup](../README.md) · [Integration recipes](integration.md) · [Packages and code](packages.md) · [Build, verification and incident guide](operations.md)

**Library baseline** · 1.0.13 at [53d477b](https://github.com/kneitzel/NeitzelLib/tree/53d477bc6e673abdeeef347c391bd5e37c851919) · Reviewed 19 December 2026

NeitzelLib is a collection of independently usable Java modules. Start with the problem to solve and add the smallest set of artifacts that covers it. This handbook describes the checked-out implementation and selected observable contracts. It carries no guarantee of future API stability.

## Choose a path

- **Build a desktop application.** Start with [a runnable text field and label](../fx/docs/quick-start.md), explore [Person Desk](modules/fx-example.md), then pick [managed Views](modules/fx.md), [docking](../fx/docs/docking.md), [themes](../fx/docs/themes.md) and [fixture tests](modules/fx-test.md) as needed.
- **Browse and save a large result set.** Follow [the query from a filter to the database and back](integration.md#move-from-a-collection-to-h2). See [saved setup formats](../fx/docs/saved-setups.md) before persisting a layout.
- **Read mail or administer a server.** Compare [JMAP, Stalwart and IMAPS](modules/net.md). Check [write outcomes](integration.md#recover-after-an-interrupted-write) before retrying.
- **Embed a remote session.** Choose [the transport and graphics profile](modules/rdp.md), then [attach a JavaFX view](modules/fx-rdp.md).
- **Build a chess application.** [Replay one move](integration.md#replay-a-move-without-javafx), explore the [algorithm handbook](../chess/docs/README.md) and connect [board input](modules/chessfx.md).
- **Maintain a library consumer.** Follow [the upgrade checklist](operations.md#change-a-dependency) and review the verification rows for the affected modules. Consult the [source and distribution policy](../RIGHTS.md) for a handoff.

## Module index

Each chapter has a task, functional rules, implementation responsibilities, an operational check and direct links to source and assertions. Rule identifiers refer to the current behavior. A link to an opt-in test does not mean that test ran. See [how to interpret the evidence](operations.md#read-the-evidence).

| Area | Module | Responsibility | Views |
| --- | --- | --- | --- |
| Foundations | [core](modules/core.md) | Command lines, resources and images | [Use](modules/core.md#integration) · [Code](modules/core.md#implementation) · [Operate](modules/core.md#operations) · [Check](modules/core.md#verification-by-rule) |
| Foundations | [encryption](modules/encryption.md) | Format-preserving wrapper | [Use](modules/encryption.md#integration) · [Code](modules/encryption.md#implementation) · [Operate](modules/encryption.md#operations) · [Check](modules/encryption.md#verification-by-rule) |
| Foundations | [injection](modules/injection.md) | Component discovery and lifetimes | [Use](modules/injection.md#integration) · [Code](modules/injection.md#implementation) · [Operate](modules/injection.md#operations) · [Check](modules/injection.md#verification-by-rule) |
| Data | [data-grid](modules/data-grid.md) | Queries, snapshots and published pages | [Use](modules/data-grid.md#integration) · [Code](modules/data-grid.md#implementation) · [Operate](modules/data-grid.md#operations) · [Check](modules/data-grid.md#verification-by-rule) |
| Data | [data-grid-jdbc](modules/data-grid-jdbc.md) | Consistent H2 pages | [Use](modules/data-grid-jdbc.md#integration) · [Code](modules/data-grid-jdbc.md#implementation) · [Operate](modules/data-grid-jdbc.md#operations) · [Check](modules/data-grid-jdbc.md#verification-by-rule) |
| Data | [gson](modules/gson.md) | JSON adapters and durable grid preferences | [Use](modules/gson.md#integration) · [Code](modules/gson.md#implementation) · [Operate](modules/gson.md#operations) · [Check](modules/gson.md#verification-by-rule) |
| Desktop | [fx](modules/fx.md) | Managed Views and desktop controls | [Use](modules/fx.md#integration) · [Code](modules/fx.md#implementation) · [Operate](modules/fx.md#operations) · [Check](modules/fx.md#verification-by-rule) |
| Desktop | [fx-test](modules/fx-test.md) | Isolated JavaFX fixture for JUnit | [Use](modules/fx-test.md#integration) · [Code](modules/fx-test.md#implementation) · [Operate](modules/fx-test.md#operations) · [Check](modules/fx-test.md#verification-by-rule) |
| Desktop | [fx-injection](modules/fx-injection.md) | Neitzel services in FXML | [Use](modules/fx-injection.md#integration) · [Code](modules/fx-injection.md#implementation) · [Operate](modules/fx-injection.md#operations) · [Check](modules/fx-injection.md#verification-by-rule) |
| Desktop | [fx-example](modules/fx-example.md) | Person Desk and workspace demonstrations | [Use](modules/fx-example.md#integration) · [Code](modules/fx-example.md#implementation) · [Operate](modules/fx-example.md#operations) · [Check](modules/fx-example.md#verification-by-rule) |
| Desktop | [fx-rdp](modules/fx-rdp.md) | An embedded remote desktop | [Use](modules/fx-rdp.md#integration) · [Code](modules/fx-rdp.md#implementation) · [Operate](modules/fx-rdp.md#operations) · [Check](modules/fx-rdp.md#verification-by-rule) |
| Network | [net](modules/net.md) | Mail, synchronization and Stalwart administration | [Use](modules/net.md#integration) · [Code](modules/net.md#implementation) · [Operate](modules/net.md#operations) · [Check](modules/net.md#verification-by-rule) |
| Network | [rdp](modules/rdp.md) | Remote desktop sessions | [Use](modules/rdp.md#integration) · [Code](modules/rdp.md#implementation) · [Operate](modules/rdp.md#operations) · [Check](modules/rdp.md#verification-by-rule) |
| Network | [rdp-h264](modules/rdp-h264.md) | AVC graphics for remote desktops | [Use](modules/rdp-h264.md#integration) · [Code](modules/rdp-h264.md#implementation) · [Operate](modules/rdp-h264.md#operations) · [Check](modules/rdp-h264.md#verification-by-rule) |
| Chess | [chess](modules/chess.md) | Standard chess rules, game records and analysis | [Use](modules/chess.md#integration) · [Code](modules/chess.md#implementation) · [Operate](modules/chess.md#operations) · [Check](modules/chess.md#verification-by-rule) |
| Chess | [chessfx](modules/chessfx.md) | Interactive chessboard | [Use](modules/chessfx.md#integration) · [Code](modules/chessfx.md#implementation) · [Operate](modules/chessfx.md#operations) · [Check](modules/chessfx.md#verification-by-rule) |
| Operations | [log4j](modules/log4j.md) | Legacy Log4j configuration lookup | [Use](modules/log4j.md#integration) · [Code](modules/log4j.md#implementation) · [Operate](modules/log4j.md#operations) · [Check](modules/log4j.md#verification-by-rule) |
| Operations | [quarkus](modules/quarkus.md) | HTTP request logging filters | [Use](modules/quarkus.md#integration) · [Code](modules/quarkus.md#implementation) · [Operate](modules/quarkus.md#operations) · [Check](modules/quarkus.md#verification-by-rule) |

## Architecture

Arrows point from consumer to direct NeitzelLib dependency. This view omits external dependencies and test fixtures. Each chapter links to its Maven descriptor.

```mermaid
flowchart TD
    Example[fx-example] --> Bridge[fx-injection]
    Example --> JDBC[data-grid-jdbc]
    Example --> Gson[gson]
    Example --> RDP[rdp]
    Example --> Desktop[fx-rdp]
    Example --> AVC[rdp-h264]
    Bridge --> FX[fx]
    Bridge --> Injection[injection]
    Test[fx-test] --> FX
    FX --> Grid[data-grid]
    FX --> Core[core]
    JDBC --> Grid
    Gson --> Grid
    Gson --> Core
    Desktop --> RDP
    AVC --> RDP
    Board[chessfx] --> Chess[chess]
```

The [network client](modules/net.md), [legacy logging helper](modules/log4j.md), [request filters](modules/quarkus.md) and [experimental format wrapper](modules/encryption.md) have no direct production dependency on another module in this reactor. The network client uses the external Gson library directly. The similarly named NeitzelLib module contains adapters for other consumers.

## Extended references

Use [FXML controls](../fx/docs/fxml-controls.md), [binding semantics](../fx/README.md), [component discovery](../injection/README.md), [Stalwart examples](../net/STALWART.md) and the [chess package map](../chess/docs/README.md#package-layout) for details beyond the selected contracts. The [Gitea Actions example](gitea-actions.md) describes another hosting setup. The current CI entry point is [GitHub Actions](../.github/workflows/maven.yml).
