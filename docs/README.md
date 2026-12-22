# NeitzelLib product handbook

[Product specification](SPECIFICATION.md) · [Architecture decisions](SPECIFICATION.md#architecture-decisions) · [Verification](VERIFICATION.md)

**Handbooks** · [Integration](handbooks/integration.md) · [Operator](handbooks/operator.md) · [Developer](handbooks/developer.md)

[Repository and Maven setup](../README.md) · [Integration recipes](integration.md) · [Packages and code](packages.md) · [Build, verification and incident guide](operations.md)

**Development** · 1.0.14-SNAPSHOT · Module guides reorganized on 21 December 2026.

**Library baseline** · 1.0.13 at [53d477b](https://github.com/kneitzel/NeitzelLib/tree/53d477bc6e673abdeeef347c391bd5e37c851919) · Reviewed 19 December 2026

NeitzelLib is a collection of independently usable Java modules. Start with the problem to solve and add the smallest set of artifacts that covers it. This handbook describes the checked-out implementation and selected observable contracts. It carries no guarantee of future API stability.

[Module dependencies](#architecture) · [Algorithm handbook](modules/chess/algorithms.md) · [JavaFX board](modules/chessfx/README.md)

## Choose a path

- **Build a desktop application.** Start with [a runnable text field and label](modules/fx/quick-start.md), explore [Person Desk](modules/fx-example/README.md), then pick [managed Views](modules/fx/README.md), [docking](modules/fx/docking.md), [themes](modules/fx/themes.md) and [fixture tests](modules/fx-test/README.md) as needed.
- **Browse and save a large result set.** Follow [the query from a filter to the database and back](integration.md#move-from-a-collection-to-h2). See [saved setup formats](modules/fx/saved-setups.md) before persisting a layout.
- **Read mail or administer a server.** Compare [JMAP, Stalwart and IMAPS](modules/net/README.md). Check [write outcomes](integration.md#recover-after-an-interrupted-write) before retrying.
- **Embed a remote session.** Choose [the transport and graphics profile](modules/rdp/README.md), then [attach a JavaFX view](modules/fx-rdp/README.md).
- **Build a chess application.** [Replay one move](integration.md#replay-a-move-without-javafx), explore the [algorithm handbook](modules/chess/algorithms.md) and connect [board input](modules/chessfx/README.md).
- **Maintain a library consumer.** Follow [the upgrade checklist](operations.md#change-a-dependency) and review the verification rows for the affected modules. Consult the [source and distribution policy](../RIGHTS.md) for a handoff.

## Module index

Each chapter has a task, functional rules, implementation responsibilities, an operational check and direct links to source and assertions. Rule identifiers refer to the current behavior. A link to an opt-in test does not mean that test ran. See [how to interpret the evidence](operations.md#read-the-evidence).

| Area | Module | Responsibility | Views |
| --- | --- | --- | --- |
| Foundations | [core](modules/core/README.md) | Command lines, resources and images | [Use](modules/core/README.md#integration) · [Code](modules/core/README.md#implementation) · [Operate](modules/core/README.md#operations) · [Check](modules/core/README.md#verification-by-rule) |
| Foundations | [encryption](modules/encryption/README.md) | Format-preserving wrapper | [Use](modules/encryption/README.md#integration) · [Code](modules/encryption/README.md#implementation) · [Operate](modules/encryption/README.md#operations) · [Check](modules/encryption/README.md#verification-by-rule) |
| Foundations | [injection](modules/injection/README.md) | Component discovery and lifetimes | [Use](modules/injection/README.md#integration) · [Code](modules/injection/README.md#implementation) · [Operate](modules/injection/README.md#operations) · [Check](modules/injection/README.md#verification-by-rule) |
| Data | [data-grid](modules/data-grid/README.md) | Queries, snapshots and published pages | [Use](modules/data-grid/README.md#integration) · [Code](modules/data-grid/README.md#implementation) · [Operate](modules/data-grid/README.md#operations) · [Check](modules/data-grid/README.md#verification-by-rule) |
| Data | [data-grid-jdbc](modules/data-grid-jdbc/README.md) | Consistent H2 pages | [Use](modules/data-grid-jdbc/README.md#integration) · [Code](modules/data-grid-jdbc/README.md#implementation) · [Operate](modules/data-grid-jdbc/README.md#operations) · [Check](modules/data-grid-jdbc/README.md#verification-by-rule) |
| Data | [gson](modules/gson/README.md) | JSON adapters and durable grid preferences | [Use](modules/gson/README.md#integration) · [Code](modules/gson/README.md#implementation) · [Operate](modules/gson/README.md#operations) · [Check](modules/gson/README.md#verification-by-rule) |
| Desktop | [fx](modules/fx/README.md) | Managed Views and desktop controls | [Use](modules/fx/README.md#integration) · [Code](modules/fx/README.md#implementation) · [Operate](modules/fx/README.md#operations) · [Check](modules/fx/README.md#verification-by-rule) |
| Desktop | [fx-test](modules/fx-test/README.md) | Isolated JavaFX fixture for JUnit | [Use](modules/fx-test/README.md#integration) · [Code](modules/fx-test/README.md#implementation) · [Operate](modules/fx-test/README.md#operations) · [Check](modules/fx-test/README.md#verification-by-rule) |
| Desktop | [fx-injection](modules/fx-injection/README.md) | Neitzel services in FXML | [Use](modules/fx-injection/README.md#integration) · [Code](modules/fx-injection/README.md#implementation) · [Operate](modules/fx-injection/README.md#operations) · [Check](modules/fx-injection/README.md#verification-by-rule) |
| Desktop | [fx-example](modules/fx-example/README.md) | Person Desk and workspace demonstrations | [Use](modules/fx-example/README.md#integration) · [Code](modules/fx-example/README.md#implementation) · [Operate](modules/fx-example/README.md#operations) · [Check](modules/fx-example/README.md#verification-by-rule) |
| Desktop | [fx-rdp](modules/fx-rdp/README.md) | An embedded remote desktop | [Use](modules/fx-rdp/README.md#integration) · [Code](modules/fx-rdp/README.md#implementation) · [Operate](modules/fx-rdp/README.md#operations) · [Check](modules/fx-rdp/README.md#verification-by-rule) |
| Network | [net](modules/net/README.md) | Mail, synchronization and Stalwart administration | [Use](modules/net/README.md#integration) · [Code](modules/net/README.md#implementation) · [Operate](modules/net/README.md#operations) · [Check](modules/net/README.md#verification-by-rule) |
| Network | [rdp](modules/rdp/README.md) | Remote desktop sessions | [Use](modules/rdp/README.md#integration) · [Code](modules/rdp/README.md#implementation) · [Operate](modules/rdp/README.md#operations) · [Check](modules/rdp/README.md#verification-by-rule) |
| Network | [rdp-h264](modules/rdp-h264/README.md) | AVC graphics for remote desktops | [Use](modules/rdp-h264/README.md#integration) · [Code](modules/rdp-h264/README.md#implementation) · [Operate](modules/rdp-h264/README.md#operations) · [Check](modules/rdp-h264/README.md#verification-by-rule) |
| Chess | [chess](modules/chess/README.md) | Standard chess rules, game records and analysis | [Use](modules/chess/README.md#integration) · [Code](modules/chess/README.md#implementation) · [Operate](modules/chess/README.md#operations) · [Check](modules/chess/README.md#verification-by-rule) |
| Chess | [chessfx](modules/chessfx/README.md) | Interactive chessboard | [Use](modules/chessfx/README.md#integration) · [Code](modules/chessfx/README.md#implementation) · [Operate](modules/chessfx/README.md#operations) · [Check](modules/chessfx/README.md#verification-by-rule) |
| Operations | [log4j](modules/log4j/README.md) | Legacy Log4j configuration lookup | [Use](modules/log4j/README.md#integration) · [Code](modules/log4j/README.md#implementation) · [Operate](modules/log4j/README.md#operations) · [Check](modules/log4j/README.md#verification-by-rule) |
| Operations | [quarkus](modules/quarkus/README.md) | HTTP request logging filters | [Use](modules/quarkus/README.md#integration) · [Code](modules/quarkus/README.md#implementation) · [Operate](modules/quarkus/README.md#operations) · [Check](modules/quarkus/README.md#verification-by-rule) |

## Architecture

[Architecture decisions](SPECIFICATION.md#architecture-decisions) · [Dependency graph](SPECIFICATION.md#direct-module-dependencies)

## Extended references

Use [FXML controls](modules/fx/fxml-controls.md), [binding semantics](modules/fx/usage.md), [component discovery](modules/injection/usage.md), [Stalwart examples](modules/net/stalwart.md) and the [chess package map](modules/chess/algorithms.md#package-layout) for details beyond the selected contracts. The [Gitea Actions example](gitea-actions.md) describes another hosting setup. The current CI entry point is [GitHub Actions](../.github/workflows/maven.yml).
