# Integration recipes

[Module index](README.md#module-index) · [Operations](operations.md)

## Choose the installation boundary

The 1.0.13 artifacts share the Maven group `de.neitzel.lib`. Use the
[registry example](../README.md#use-a-release-from-maven) in a consuming project
or run the library build from its root. Keep the parent and all requested
artifacts at the same version. The snippets below assume Java 25. The two
short Java examples are standalone source files once their corresponding
dependencies are on the classpath.

| Task | Start with | Add when needed |
| --- | --- | --- |
| Read configuration and scale images | [core](modules/core/README.md) | [injection](modules/injection/README.md) for managed services |
| Query a collection | [data-grid](modules/data-grid/README.md) | [data-grid-jdbc](modules/data-grid-jdbc/README.md) and a driver for H2, [gson](modules/gson/README.md) for saved setups |
| Load a form | [fx](modules/fx/README.md) and an application adapter | [fx-injection](modules/fx-injection/README.md) for the Neitzel container, [fx-test](modules/fx-test/README.md) at test scope |
| Browse mail and administer a Stalwart server | [net](modules/net/README.md) | A frontend with its own credential, permission and confirmation policy |
| Display an RDP session | [fx-rdp](modules/fx-rdp/README.md) which brings [rdp](modules/rdp/README.md) | [rdp-h264](modules/rdp-h264/README.md) for AVC offers |
| Show a position and receive moves | [chessfx](modules/chessfx/README.md) which brings [chess](modules/chess/README.md) | An application policy for turn ownership, clocks and game storage |

## Move from a collection to H2

Keep the same column IDs in memory, query translation and saved setup data.
For a first comparison use a unique numeric key, a display name and its
lower-case companion. Give rows 1 and 2 the names `Z%ed` and `A%na`. Give row
3 the name `Ada`. A literal percent filter should find two rows. A page
size of one makes the order and total count independently observable.

Save this as `PercentQuery.java`. It constructs the query to send to either source.

```java
import de.neitzel.grid.GridQuery;
import de.neitzel.grid.PageRequest;
import de.neitzel.grid.SortKey;
import de.neitzel.grid.TextFilter;
import java.util.List;

public class PercentQuery {
    public static void main(String[] args) {
        var match = new TextFilter("name", TextFilter.Operator.CONTAINS, "%", false);
        var query = new GridQuery(List.of(match),
                List.of(new SortKey("name", SortKey.Direction.ASCENDING)),
                new PageRequest.Paged(1, 1));
        if (match.matches("Ada") || !match.matches("Z%ed")) {
            throw new AssertionError("Unexpected wildcard behavior");
        }
        System.out.println(query);
    }
}
```

1. Configure the [memory source](modules/data-grid/usage.md#local-execution) with
   the same name mapping and key ordering as H2. Request page index 1. Expect
   `Z%ed` and a total of two. Confirm that the original collection kept its order.
2. Use the [JDBC constructor](modules/data-grid-jdbc/usage.md). Write the comparison
   column with `Locale.ROOT` lowercasing when inserting and updating each name.
   The [H2 test](modules/data-grid-jdbc/README.md#verification-by-rule) checks the
   second page and literal filtering.
3. Attach the source to [DataGrid](modules/fx/data-grid.md). Change filters
   twice quickly. Verify that only the latest accepted query reaches the
   display. Cause a read failure and check that the prior page remains intact.
4. Save the [setup](modules/fx/saved-setups.md) and reopen it. The saved
   view starts from its initial page. Deliberately move past the All warning
   threshold using disposable rows. A previous approval must not carry over.
5. For a complete application compare the [product grid demo](modules/fx-example/product-grid.md).
   It includes both sources and deliberate failure scenarios.

## Give two windows the same data

Start from [HelloApp](modules/fx/quick-start.md). Keep a single Person instance
and a single `ViewModelContext` in the application. Load the FXML twice, each
time passing those same two objects and the adapter. Use the two returned
roots in separate scenes. In this variant each window closes only its own
`LoadedView`. Close the shared context after the last window has finished.

Type a name in the first window. The second window should update immediately.
Close the first. Edit the second and confirm that the original Model still
receives changes. When the application needs independent drafts, give each
one its own editable Model and an explicit save policy. A second context
cannot isolate edits to the same mutable object.

For docking, move the existing editor and its View between groups. Reserve
disposal for actual closure. Use [the move example](modules/fx-example/docking-mvvm.md)
and [shutdown coordination](modules/fx/docking/shutdown.md) to check that a
veto preserves the editor. Store the document and layout together if the
application needs both to recreate the workspace.

## Recover after an interrupted write

Consider a [JMAP](modules/net/README.md) update where the server may have received
the request but the reply is lost. Preserve the account, object IDs, intended
fields and prior state in the application's operation record. Keep access
tokens and message bodies out of diagnostics.

| Observation | Next step |
| --- | --- |
| Explicit conflict | Reload the server object and compare the changed fields before preparing a new update. |
| Some object results failed | Keep acknowledged changes. Reconcile failures by object ID. |
| Reply is missing, malformed or incomplete | Mark the outcome unknown. Read the affected objects back before any retry. |
| Session or schema changed | Refresh session, permissions and schema. Confirm that the operation remains available. |
| Local checkpoint no longer matches the account or query | Reconstruct the local view for the new scope before continuing incremental updates. |

Read [the service-specific mapping](modules/net/stalwart.md) for the distinction
between HTTP access, registry reads and qualified writes. The library cannot
decide whether an administrator intended to overwrite a concurrent change.

## Attach a desktop and reclaim it

Keep endpoint configuration, authentication and certificate decisions in the
application. For the [FX adapter](modules/fx-rdp/README.md), use this ownership order.

1. Prepare the view and observer on the FX thread. Begin a fresh attachment
   for the target keyboard layout.
2. Pass the attachment as the [RDP listener](modules/rdp/README.md). Bind the
   returned session. Keep the event listener fast.
3. Use current activation geometry for pointer input. Confirm that the
   requested graphics profile was selected before debugging AVC output.
4. On connection failure, detach the view. If a session was returned, close
   it too. On replacement repeat the sequence with a new attachment.
5. Rehearse cleanup with the [reference launcher](modules/fx-example/usage.md#remote-desktop-example)
   only in an authorized test environment. Keep real credentials out of examples.

## Replay a move without JavaFX

Save this as `FirstMove.java` with only the `chess` library. It checks the
legal starting choices, commits a move and rebuilds the same position from
history. The resulting FEN is useful for comparison. The move list preserves
information that the position alone cannot convey.

```java
import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Position;
import de.neitzel.chess.game.Game;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.notation.UciMove;

public class FirstMove {
    public static void main(String[] args) {
        var start = Position.initial();
        if (ChessRules.legalMoves(start).size() != 20) {
            throw new AssertionError("Unexpected initial move count");
        }
        var game = new Game(start);
        game.play(UciMove.parseLegal(start, "e2e4"));
        var replay = Game.restore(start, game.moves(), game.result());
        if (!replay.position().equals(game.position())) {
            throw new AssertionError("Replay diverged");
        }
        System.out.println(Fen.format(replay.position()));
    }
}
```

In a desktop application, submit the [board request](modules/chessfx/README.md)
to the current game. For a timed game first validate the request, then
commit it inside the clock action. Publish the resulting position only
when committed. Keep a clock snapshot if the user needs to resume play.
See [game history](modules/chess/game-history.md) and
[clock transitions](modules/chess/game-clock.md).
