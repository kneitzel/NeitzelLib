# NeitzelLib product specification

**Development line 1.0.14-SNAPSHOT · Java 25**
NeitzelLib supplies individually consumable Java libraries, optional JavaFX adapters and a reference application. Consumers choose the smallest set of artifacts for their use case. Maintainers preserve the published contracts of each artifact and check the modules that consume it. This specification describes the current development line. An experimental wrapper or a sample application carries no production guarantee.

## Contents

[Architecture decisions](#architecture-decisions) · [Functional specification](#functional-specification)

- [Command lines, resources and images](#core)
- [Format-preserving wrapper](#encryption)
- [Component discovery and lifetimes](#injection)
- [Queries, snapshots and published pages](#data-grid)
- [Consistent H2 pages](#data-grid-jdbc)
- [JSON adapters and durable grid preferences](#gson)
- [Managed Views and desktop controls](#fx)
- [Neitzel services in FXML](#fx-injection)
- [Isolated JavaFX fixture for JUnit](#fx-test)
- [Person Desk and workspace demonstrations](#fx-example)
- [Mail, synchronization and Stalwart administration](#net)
- [Remote desktop sessions](#rdp)
- [AVC graphics for remote desktops](#rdp-h264)
- [An embedded remote desktop](#fx-rdp)
- [Standard chess rules, game records and analysis](#chess)
- [Interactive chessboard](#chessfx)
- [Legacy Log4j configuration lookup](#log4j)
- [HTTP request logging filters](#quarkus)

## Scope and vocabulary

- A **module** is an independently built Maven artifact. A dependency points from the consuming module to its provider. The Maven parent selects versions and shared build rules.
- A **View** binds controls to a model for a limited lifetime. A **context** owns shared ViewModels. A **grid setup** is a persisted description of a view of data. Source rows still belong to their provider.
- A **session** owns transport, authentication and event order. A **desktop attachment** connects a rendered desktop to one view. The consumer controls connection settings and shutdown.
- A **position** represents one chess state. A **game** adds history, result and timing. A **study** branches into annotated continuations. A board gesture requests an action from its owner.

## Integration constraints

Java 25 is the source and runtime baseline. Build consumers against a
compatible set of artifacts. JavaFX-dependent modules require a matching
toolkit and UI work on its application thread. Keep toolkit dependencies
out of the domain and data contracts. Treat local configuration, network
responses and stored documents as inputs that can be absent, malformed
or older than the software. Failures must remain diagnosable at the owning
boundary. A skipped platform check leaves its result unconfirmed on that
host. Native Image qualification ended on 10 December 2026.

## Architecture decisions

| Boundary | Decision | Reason and consequence |
| --- | --- | --- |
| Artifact selection | Keep shared version management in the parent and optional dependencies in their consuming artifacts. | Console, desktop and server consumers can select different dependency sets. Check direct consumers when changing a contract. |
| Source verification in CI | Run the CORE-15 and GRID-06 OpenJML checks in a separate Linux x86_64 workflow triggered by changes to their inputs or by manual dispatch. The tool archive is pinned and verified by SHA-256. | Each selected method requires a valid proof and a rejected counterexample with the expected diagnosis. The workflow is advisory. The mandatory Maven reactor uses JDK 25. |
| Core | Keep configuration, command processing and image helpers usable without JavaFX. Resolve local configuration explicitly before fallback. | Command-line tools run without a UI toolkit. Failed reloads must preserve usable state. |
| Experimental encryption API | Keep input policy in the wrapper and delegate the transformation to the dependency. | Input diagnostics are part of the Java contract. The examples provide no security qualification. |
| Injection | Discover components before resolution. Support both scanned and indexed registration. Keep the FX bridge optional. | A caller controls discovery scope. The view loader remains usable with another container. |
| Data access | Model a request and its result independently of a control. Keep JDBC and Gson in separate adapters. | A collection, a database and persisted settings can evolve independently. A later request must win over a stale response. |
| JDBC | Translate only mapped fields, bind operands and use a consistent snapshot for count and page. | The provider controls SQL and resource ownership. Concurrent changes cannot mix two page snapshots. |
| Persistence | Version the grid document and compare revisions before replacing saved state. | Readers can reject unknown data. A stale writer must not silently overwrite a newer layout. |
| JavaFX lifecycle | Release per-view bindings on close. Let the context manage shared state and the application own layout persistence. | Views can close independently. Closing an editor, a floating window or a workspace must respect vetoes and ownership. |
| Desktop tests and examples | Keep toolkit scheduling and cleanup in fx-test. Compose production APIs in fx-example. | A test can distinguish callback failure from timeout. The reference app exercises the same integration paths as consumers. |
| Mail | Keep batched calls dependency-aware and advance synchronization checkpoints only with the corresponding state. | Clients can resume after interruption and fall back to a full synchronization when a delta is unavailable. |
| Remote desktop | Separate transport and session state, codec implementation and FX rendering. Establish the peer identity before credential exchange. | Headless clients can consume session events. Codec resets do not transfer UI ownership. Each attachment handles its own fitted coordinates and FX dispatch. |
| Chess | Keep legal moves, history, evaluation and search independent of JavaFX. Test candidate moves for king safety. | Search can explore alternatives without changing the displayed game. End conditions use game history as well as positions. |
| Board | Project snapshots in chessfx, translate gestures through the current orientation and keep application markings separate from user drawings. | The application decides whether to accept a request. Cancellation or an incomplete promotion cannot advance the game. |
| Logging and services | Isolate legacy Log4j configuration from Quarkus request filters. Distinguish inbound, outbound and route lifecycles. | A consumer opts into each environment. Observing a request must preserve its continuation. |

### JavaFX table decisions

These decisions concern the collection-backed Table. The separate DataGrid provider contract governs remote result sets.

| Concern | Decision | Consequence |
| --- | --- | --- |
| Collection order | Apply sort and filter to the view. | A second view retains the model order. Clearing sort restores that order. |
| Row identity | Reuse one row component for each element while it belongs to the collection. | Hiding or reordering a row keeps its bindings and local state. |
| Sort | Use a single active column. A new column replaces the previous selection. | Header clicks toggle direction without maintaining a hidden secondary sort. |
| Filter | A column holds either a set of accepted values or one typed comparison. | A confirmed comparison replaces the value choice. Boolean and enum columns use value selection. |
| Alignment | Each row supplies a field for each column in header order. The table owns widths. | A width change keeps all fields aligned under their headings. |
| Popup | Apply sort and clear commands immediately. Commit a new filter on confirmation. | Dismissing an unfinished choice preserves the previous filter. |
| Selection | Expose the element through the selection property. | Clicking a field selects its row's element. Repeated selection retains it. Clicking empty body space clears it. |

### Direct module dependencies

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

The network client, legacy logging helper, request filters and experimental format wrapper have no direct production dependency on another module in this reactor. The network client uses the external Gson library directly. The similarly named NeitzelLib module contains adapters for other consumers.

## Functional specification

**Choose a starting point**

- **Import data in a batch job.** Start with [core](#core) for arguments, configuration and input handling. Add [component discovery](#injection) when several services share the work.
- **Browse and reopen a large result set.** [Grid queries](#data-grid) express the request, [JDBC](#data-grid-jdbc) can retrieve a page from H2, [JavaFX](#fx) presents it and [JSON settings](#gson) preserve the user's preferred view.
- **Embed a remote session.** [RDP](#rdp) connects to the host. Add the [video decoder](#rdp-h264) for negotiated AVC graphics and the [desktop view](#fx-rdp) for local interaction.
- **Build a chess application.** Use [chess](#chess) to decide what may happen in the game and [chessfx](#chessfx) to let a player request a move.

**How to read the rules.** Each section explains a use case and its limits.
The table then specifies individual actions and observable results. In
`CORE-01`, `CORE` identifies the area and `01` identifies a stable requirement
within it. Look up the same ID in the project's verification document.
A suffix such as `/A` identifies one assessed outcome. An ID is unique
within NeitzelLib and stays with the requirement when code moves.

### core

**Command lines, resources and images**

A developer building a batch importer needs to tell which input the operator selected,
which settings apply and whether a file can be read. The importer can process
command-line options, locate application resources and check text or XML before
consuming it. A missing option and a supplied value have different meanings. The
application decides which inputs are mandatory and how to report a rejected import.

Register an option with a nonblank name and a callback. Help options use
the parser's help handler automatically. Aliases may be omitted and descriptions
may be null. Each alias must be nonblank. Value counts must be nonnegative.
A maximum below the minimum is raised to the minimum. The default option
must accept at least one value. A successful registration captures the keys,
value counts, descriptions and callback for subsequent parsing and help.

An importer can inspect a token before consuming it. Check availability first,
then check the token itself before using it. A supplied null still occupies
a position. Parser accepts a missing array as empty. It checks all tokens before
dispatch so that a null token cannot leave a batch partially executed.
This guarantee is specific to null tokens. Other parsing errors may occur
after an earlier callback. All eight core packages use JSpecify defaults.
The regular Maven build runs NullAway on marked code during core source and
test compilation. A violation fails the build. Downstream applications choose
their own checker configuration.

The same helpers support smaller tasks independently. A caller can read just the first
matching database record and release the query, or fit an image into a preview without
enlarging it. Neither task requires JavaFX. Inspecting the foreground application
requires an accessible desktop.

To run a SQL statement, a caller supplies nonblank SQL text to `Query`.
Configure the text before calling `replace`. Execution checks the final text
after substitutions. To stream results, the caller also supplies a row factory
and consumes the stream inside the handler. SQL validation precedes the factory
check, and both checks precede any JDBC access. Configuration errors name the
missing step without including SQL or parameter values. JDBC validates SQL
syntax. SQL NULL, nullable mapped rows and nullable handler results are supported.

A caller with text can use `Strings.expandEnvironmentVariablesIn` or
`Strings.truncate` and use the result immediately. String
truncation keeps the leading UTF-16 code units within the supplied limit.
It returns the original reference when the text already fits. A negative
limit raises `IndexOutOfBoundsException` for non-null text.
For optional text,
`expandEnvironmentVariables` and `limitCharNumber` preserve null and
therefore expose nullable results. A missing configuration or translation
key uses the supplied fallback, which may itself be null. Plain
configuration string lookup returns a missing key's fallback as supplied.
Expansion, quote removal and message formatting still apply in their
respective derived operations.

For membership in a `char[]`, `int[]` or `long[]` array, a caller supplies a
non-null array and a matching primitive value to `ArrayUtils.contains`.
The search accepts an empty array, checks
through the last element and leaves the input unchanged.

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| CORE-01 | Traverse a nullable array of nullable strings with ArgumentProvider. | A null array acts like an empty one. While available, `peek()` preserves the position and `next()` consumes one element, including null. At exhaustion `peek()` returns null and `next()` throws `NoSuchElementException`. |
| CORE-02 | Load a file with `source=explicit` and then request an absent file without an available artifact directory. | The previously loaded `source` remains `explicit`. |
| CORE-03 | Stop streaming after the first result. | The query closes the statement and result set when the handler returns. |
| CORE-04 | Fit a smaller transparent image to a larger box with a background. | The result keeps its dimensions and composites transparent pixels onto the background. |
| CORE-05 | Observe an available desktop with another application in focus. | A system snapshot identifies the foreground application and the inventory contains applications. |
| CORE-06 | Resolve the application directory with configured Windows or Linux overrides. | Absolute overrides are honored and relative paths cannot redirect storage to the working directory. |
| CORE-07 | Supply an option alias with a mixed-case argument. | Alias handling preserves the argument’s case. |
| CORE-08 | Check XML with mismatched closing tags. | The well-formedness check rejects the document. |
| CORE-09 | Read a UTF-8 file carrying a byte order mark. | The reader handles the mark when detecting the encoding. |
| CORE-10 | Parse a missing or empty array, or an array containing a null token. | Missing and empty arrays do nothing. A null token anywhere raises `IllegalArgumentException` with its zero-based index before any callback. Empty strings remain valid values. |
| CORE-11 | Use the core API from a JSpecify-aware consumer. | All eight packages default to non-null references. Nullable results such as a snapshot’s window require a guard before dereference. The standard core build rejects unsafe dereferences without an extra profile. |
| CORE-12 | Register a command-line option, then edit its definition or attempt an invalid registration. | Later edits leave the registered option intact. Invalid definitions raise `IllegalArgumentException` before any name, alias or default mapping changes. |
| CORE-13 | Execute with absent or blank SQL, stream without a row factory, or call `replace` before supplying nonblank SQL. | `IllegalStateException` identifies the missing step before any JDBC access. `execute` with valid SQL requires no factory. |
| CORE-14 | Transform present or optional text, or read a missing configuration or translation key. | The non-null string operations return text on success. The nullable operations preserve null. Missing keys use the supplied fallback. Configuration and message formatting honor overrides of their lookup methods. |
| CORE-15 | Search a non-null char, int or long array for a matching value. | The search terminates and returns true exactly when a matching element exists. Every read uses a valid index and the array stays unchanged. |

### encryption

**Format-preserving wrapper**

A developer evaluating the experimental wrapper can use synthetic identifiers to check
how a Java application handles a fixed input format. The caller chooses the supported
format and length policy. Both directions must make invalid input recognizable to the
caller. An unchanged short value is a possible policy result. These examples establish
only the behavior of the wrapper on sample data.

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| FORMAT-01 | Enable the short-input option and supply `12x` for a six-character minimum. | Both methods return the short value unchanged. |
| FORMAT-02 | Place a letter at index five in a ten-character decimal sample. | Both directions report `IllegalArgumentException` with the invalid position. |
| FORMAT-03 | Pass null to either direction of the wrapper. | The wrapper returns null immediately before validating or delegating the input. |

### injection

**Component discovery and lifetimes**

An application developer assembles services so several parts of the application can
work with the same dependencies. For example, two editors may share one service while
each needs its own newly created component. The application chooses which classes are
discoverable and which instances to reuse.

Discovery can use a scan or a prepared index. If the chosen index cannot be read, the
developer needs a startup diagnostic. The JavaFX adapter can use the resulting context
to supply services when opening a view.

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| INJECT-01 | Request a fresh component after obtaining the shared instance. | Creation injects a distinct instance and preserves the existing singleton. |
| INJECT-02 | Load with a missing or invalid component index. | Startup reports the index problem. |
| INJECT-03 | Assign an instance through `ComponentData.setInstance`. | Prototype metadata leaves the instance field unchanged. An empty singleton stores the supplied value, with null leaving it empty. Metadata with an occupied singleton rejects reassignment and preserves the original reference. |

### data-grid

**Queries, snapshots and published pages**

A user filters a large list, changes the sort order and turns a page while the
previous search is still running. The application should show the most recent request
that succeeded and retain a usable page if its replacement fails. A row is identified
by its key even when sorting moves it to another page.

The same request can be served from a collection or by a database adapter. The
application defines the available fields and keys. Loading every match can be
expensive, so confirmation applies to the current request and the provider checks the
data again.

The query and result contracts stay independent of the UI toolkit, JDBC and
JSON codecs. JavaFX presentation, JDBC execution and Gson persistence are
provided by separate adapters that depend on the grid contracts. The
`data-grid` build checks this direction in compiled production classes.

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| GRID-01 | Search for a literal text fragment containing pattern characters. | The fragment is literal and a missing value differs from empty text. |
| GRID-02 | Request all filtered rows above the warning threshold, then approve. | The first attempt requests confirmation and the new attempt checks the current data. |
| GRID-03 | Complete obsolete work after a newer request. | Stale results cannot replace the current page. |
| GRID-04 | A replacement query fails and the user retries. | The previous page survives and retry targets the latest query. |
| GRID-05 | Compile and test the `data-grid` module. | A production class referencing JavaFX, JDBC, Gson or the corresponding NeitzelLib adapters fails the architecture test. |
| GRID-06 | Create a paged request and compute its offset. | A nonnegative index and positive page size yield their exact product as a long. An invalid index or size raises IllegalArgumentException. With otherwise valid inputs, an overflowing product raises ArithmeticException at construction. |

### data-grid-jdbc

**Consistent H2 pages**

A developer with a large H2 table wants a grid to display the requested rows and a
matching total without first loading the entire table into the application. When a
user filters and sorts, the adapter translates the grid request into a database query.
The count and page must describe the same snapshot.

The application supplies the connection source, approved field mappings, unique
ordering key and row conversion. A failed request must release the borrowed connection
so the user can retry. The documented behavior is scoped to H2.

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| JDBC-01 | Apply a text filter containing wildcard characters and page the sorted matches. | The adapter returns the literal matches in page order. |
| JDBC-02 | A database query fails after borrowing a connection. | The adapter releases the connection on failure. |
| JDBC-03 | Return a page with a nonnegative row count and offset and a positive page size. | The page reports a successor exactly when the count exceeds the offset plus the page size. The adapter's subtraction stays within the long range for all valid inputs. |

### gson

**JSON adapters and durable grid preferences**

A user who has arranged and filtered a grid wants to reopen that view in a later
session. The application saves the setup separately from the rows. Reopening applies
it to current data. A prior row selection or permission to fetch every match does not
carry over.

The developer controls which fields are exchanged and how custom filters are
represented. An unsupported setup or conflicting save needs explicit handling so that
an older application or a second window cannot silently replace a newer setup.

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| JSON-01 | Write an object with one excluded field. | The adapter omits that field from output and retains other fields. |
| JSON-02 | Read a setup with a stored format version and codec identifiers. | Only formats 1 and 2 reach schema validation. Format 2 requires grouping and format 1 uses the original schema. Decoding rejects unsupported versions and unregistered codecs. |
| JSON-03 | Two processes try to replace the same stored revision. | At most one replacement succeeds. |

### fx

**Managed Views and desktop controls**

A desktop application can present the same business object in several editors. A user
can work in a form, move an editor to another window and close one view while
continuing in the other. The application owns the data. A managed view connects
controls to that data for as long as the view is open.

A table or grid lets the user select, sort and filter records. A replacement page
becomes visible only after it is ready. A broken saved setup needs a deliberate
recovery choice. Closing a view ends its participation in pending work. Reopening a
document also starts a new decision about access to external images.

Applications can adopt individual controls or combine them with layouts, themes and
background commands. The host chooses how to persist a workspace and when a close
request may proceed.

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| FX-01 | Open the same Model twice in one context and close one View. | Both Views share the ViewModel and the remaining View keeps working. |
| FX-02 | A later binding fails during loading. | The loader detaches earlier bindings and releases the controller. |
| FX-03 | Cancel while a worker is still running. | The command retains its running slot until the worker exits. |
| FX-04 | Restore a nested layout before displaying its new manager. | The restored workspace includes the expected group selection and overlay mode. |
| FX-05 | Attach a grid to an unreadable startup setup. | No query or automatic replacement occurs before an explicit successful reset. |
| FX-06 | Open a saved document with external images, grant access and reopen. | Permission is local to the individual view and the reopened document starts offline. |
| FX-07 | A pending guard resolves after the grid closes. | The late result cannot republish into the closed grid. |
| FX-08 | Float and return an editor with the keyboard on a live desktop. | Typing continues at the original caret. |
| FX-09 | Select a missing theme while multiple scenes use an existing theme. | The selected theme and the managed scene styles survive the failed selection. |
| FX-10 | Preparing new result rows fails before publication. | The old selection survives and the staged rows are released. |
| FX-11 | Click the blank area or remove the selected row. | The Table clears its selected element. |
| FX-12 | Validate a saved docking snapshot with a floating size, remembered group size or root preferred extent. | Sizes must be finite and strictly positive. A root preferred extent additionally accepts -1 to request the default. |

### fx-injection

**Neitzel services in FXML**

A desktop developer needs each copy of an editor or table row to have its own controls
while using the application's shared services. When a view is loaded from FXML, the
bridge uses the registered component types and application context to create and
supply the right objects.

The view owns the objects created for its use. Closing the view releases them and
reports cleanup failures. Other views may still need the same application services.

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| BRIDGE-01 | Load repeated, tabular and standalone Components using one application context. | Each managed Component can be loaded under the same service context. |
| BRIDGE-02 | A View object throws while closing. | The adapter reports checked and unchecked release failures. |
| BRIDGE-03 | Look up a service that is absent or depends on an absent component. | The bridge returns an empty result for a missing requested type. A dependency failure during creation of a registered service propagates with its cause. |

### fx-test

**Isolated JavaFX fixture for JUnit**

A developer exercising a JavaFX form needs to distinguish an update that is still
pending from one that has failed. A test can operate controls, wait for a named
visible condition and inspect the result. A timeout identifies the unmet condition so
the next check can proceed.

The fixture manages view cleanup and exposes errors from callbacks that might
otherwise escape the test. A check that depends on a real window or focus still needs
an appropriate desktop environment.

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| FIXTURE-01 | A named condition returns false while the fixture polls it. | The fixture keeps polling until the condition succeeds or a false result is observed at or after the ten-second elapsed-time threshold. The timeout assertion names the condition and the fixture remains usable. |
| FIXTURE-02 | A test leaves a managed View and an unhandled callback. | Teardown detaches the View and surfaces the callback failure. |

### fx-example

**Person Desk and workspace demonstrations**

An integrator can compare an application with a runnable example before adopting a
control or investigating a problem. In Person Desk the developer edits a sample
record, sees what happens to an invalid age and can correct it. Separate examples
demonstrate grids, themes, remote sessions and docking.

The workspace examples show why moving, closing and saving an editor are distinct
actions. A rejected close preserves the work in progress, while a failed save must
leave a usable previous file. These examples illustrate integration choices for the
consuming application.

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| DESK-01 | Launch the desk with its sample person. | The form displays the supplied person. |
| DESK-02 | Enter an invalid age, then correct the field. | The conversion failure is recorded and then cleared. |
| DESK-03 | Replacement of an existing workspace fails. | The prior file survives and a retry is possible. |
| DESK-04 | Move an editor between windows and veto the close request. | The workspace retains the editor and its content. |
| DESK-05 | Enter an upper price bound in the Product DataGrid example. | A price from 0 to 9,999,999,999.99 that can be represented exactly at scale two becomes the unchanged value of a less-than-or-equal filter. A negative, excessive or inexact price is rejected. |

### net

**Mail, synchronization and Stalwart administration**

A mail client needs to keep a local account view current while users read messages,
edit contacts and monitor folders. It discovers what a JMAP server permits for the
chosen account, retrieves changes in pages and can resume from the last completed
page. An IMAPS observer has a separate lifetime and must stop when the application
closes the monitor.

A lost reply leaves a write uncertain. The client must be able to check the server
before repeating it, especially when creating a draft or changing just one address.
Server administrators can also inspect Stalwart settings and change selected
properties. Those operations depend on the advertised schema, permissions and limits
of the selected server.

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| NETWORK-01 | Submit a dependent chain exceeding the advertised request limits. | An unsplittable chain is rejected before sending a request. |
| NETWORK-02 | Interrupt synchronization while retrieving the second page of changes. | A subsequent attempt can resume from the completed page. |
| NETWORK-03 | Receive a state conflict or lose the result of a write. | The client distinguishes these outcomes without automatically replaying the write. |
| NETWORK-04 | The server advertises a different schema revision. | Schema lookup follows the new revision. |
| NETWORK-05 | Change one managed property. | The request targets the selected property and handles a registry reply without states. |
| NETWORK-06 | Observe unread mail and close the account monitor. | The monitor delivers the observed event and releases resources. |
| NETWORK-07 | An empty result page contradicts the previously reported total. | The reader reports no progress and preserves the partial result. |
| NETWORK-08 | Change the work email of a contact with several addresses. | The patch targets only the work address and preserves the personal entry. |
| NETWORK-09 | Validate a script with invalid content before activation. | Invalid content is distinguished from request rejection and the old active script survives. |
| NETWORK-10 | Reload a notification with an unfamiliar rights property. | The decoded notification preserves the unknown right. |
| NETWORK-11 | Read the visible quota resources for a supported account. | The adapter reports visible quota data without requiring a vendor-specific capability. |
| NETWORK-12 | The server creates a probe draft but the create response is lost. | Recovery identifies the committed draft through its correlation marker. |
| NETWORK-13 | Partition invocations with overlapping dependency ranges. | Each invocation stays in the same contiguous group as its earliest known producer, and the groups preserve their original order. |

### rdp

**Remote desktop sessions**

A remote access client connects an operator to a single remote screen. The application
supplies the destination, user identity and trust policy. After the peer is accepted,
the session delivers display changes and carries keyboard and pointer input in order.
A graphical host can present that stream or a client can process it without JavaFX.

A slow connection must still allow a pressed key or button to be released. When the
active desktop changes, input intended for its predecessor must stay with that earlier
session. The host owns the connection lifetime and decides when to disconnect.

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| RDP-01 | The tested peer presents an untrusted, wrong-name or expired certificate under the default policy. | The handshake fails before opening a desktop. |
| RDP-02 | Ordinary input fills the queue after pressing a key and a mouse button. | Reserved releases remain admissible and preserve ordering. |
| RDP-03 | An activation changes after input has been dequeued. | Pending input for the old activation cannot start a write to the new desktop. |
| RDP-04 | A completed graphics frame contains a partially clipped surface. | The client presents the clipped result and acknowledges the frame. |
| RDP-05 | Ask the graphics desktop to size a bitmap or surface. | Width and height must each be between 1 and 32,766 and their product must be at most 16,777,216 pixels. Valid dimensions yield the exact pixel count. Unsupported dimensions raise the existing graphics error. |

### rdp-h264

**AVC graphics for remote desktops**

When a remote host sends compressed desktop graphics, the client needs to reconstruct
the screen from successive updates. The optional decoder supplies that part of the RDP
session for AVC420 and AVC444. A partial update may depend on picture data retained
from earlier updates.

A change of resolution or damaged input can invalidate the current decoding state. A
fresh sequence must allow the client to resume with the right dimensions. Session
negotiation and user input remain the responsibility of the RDP client.

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| AVC-01 | A malformed parameter block precedes a new sequence. | The decoder rejects the truncated input and can process a fresh sequence. |
| AVC-02 | An IDR picture changes the coded geometry. | Decoding restarts with the new dimensions. |
| AVC-03 | An AVC444 sequence updates only part of the picture. | The renderer reconstructs both layouts while retaining masked main history. |
| AVC-04 | Check the coded dimensions and decoded reference count of a sequence. | Positive dimensions are multiples of 16. The coded picture fits the 16,777,216-pixel budget and its product with the reference count, using at least one reference, fits the 67,108,864-pixel budget. The sequence is rejected when either budget is exceeded. |

### fx-rdp

**An embedded remote desktop**

An operator can work with a remote screen inside a resizable JavaFX window. The view
fits the picture, translates local pointer positions to remote coordinates and
forwards the user's key and button actions. Scaling and margins must be taken into
account when deciding where a click lands.

The host connects the view to the session. If the operator switches desktops, late
image updates from the previous attachment must stay off the new screen. The view also
respects modifiers the user is already holding.

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| DESKTOP-01 | Fit an image with margins and press, drag or release a mouse button. | A regular hit with finite coordinates must be within the fitted image, including the left and top edges and excluding the right and bottom edges. During a drag, positions outside the image clamp to the desktop boundary and button transitions remain ordered. |
| DESKTOP-02 | Send mapped text while a modifier is already held. | The existing modifier remains under its original owner’s control. |
| DESKTOP-03 | Replace a desktop attachment while old updates remain. | The old attachment can no longer repaint the new desktop. |

### chess

**Standard chess rules, game records and analysis**

A chess application needs a consistent answer to three questions. Which moves are
legal, what result follows and what alternatives could a player have chosen? The
application supplies a starting position and the moves leading to the current
decision. A board diagram alone cannot settle a repetition claim. Timed play also
needs the clock balances.

A study can preserve different paths to the same position. An importer can retain
valid games while identifying records that need correction. Search and analysis can
examine alternatives without changing the played line. An unavailable source of exact
endgame results limits what the analysis can establish.

The application selects the game or variation to work on and decides when to apply a
proposed move. The domain library can serve an interactive board, a batch importer or
an analysis tool without a graphical interface.

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| CHESS-01 | An en passant capture would expose the moving side’s king. | The capture is excluded from legal play. |
| CHESS-02 | The same eligible position is encountered repeatedly. | The game distinguishes claimable repetition from automatic termination. |
| CHESS-03 | Restore clock balances and try to move after expiry. | Both balances are restored and the expired side cannot commit the move. |
| CHESS-04 | Import a batch containing malformed games. | Invalid records are reported separately from accepted games. |
| CHESS-05 | Search for a repetition claim with and without its preceding history. | The path distinguishes an available or announced claim from the same board alone. |
| CHESS-06 | An external engine returns an illegal result or stays silent. | The caller reclaims the offending engine process. |
| CHESS-07 | Two move orders lead to the same position. | Their tree nodes keep separate parents and histories. |
| CHESS-08 | Abort a corpus rebuild or supply a malformed game. | The previous output bytes survive both failures. |
| CHESS-09 | Select a move with no usable tablebase source. | The decision can fall back to search. |
| CHESS-10 | Analyze a fork with a legal refutation. | The explanation calls the fork a threat. |
| CHESS-11 | Run a paired engine schedule with swapped colors. | The report records both color assignments and the measured result interval. |
| CHESS-12 | Construct a square from zero-based coordinates or parse non-null lowercase notation. | A file and rank each range from 0 to 7. Parsing maps the file letter a–h and rank digit 1–8 to their respective zero-based coordinates. Other coordinate values or notation cause `IllegalArgumentException`. |

### chessfx

**Interactive chessboard**

A player should be able to indicate the same move by dragging a piece or using the
keyboard. The board maps the gesture to squares in the displayed orientation and asks
for a piece choice when promoting. The application receives the request and decides
whether to advance the game.

A player can mark a candidate line while the program shows a hint. Erasing personal
drawings must leave the hint intact. The host supplies the position and controls when
input is allowed, so the same board can display a read-only review.

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| BOARD-01 | Hit the unused area outside the fitted board. | No square is returned. |
| BOARD-02 | Select the same legal move with mouse and keyboard. | The control delivers the same move request. |
| BOARD-03 | Drag a pawn onto a promotion square. | The move waits for a piece choice. |
| BOARD-04 | Draw personal annotations alongside program hints. | The two annotation layers remain independent. |
| BOARD-05 | Convert a visible cell with column and row in 0–7 to a model square, or convert a model square to visible coordinates. | Each conversion reverses the other for both board orientations. White places a8 in the top-left corner and Black places h1 there. |

### log4j

**Legacy Log4j configuration lookup**

A maintainer of an existing Log4j 1 application needs to know where diagnostic
messages will go after deployment. An installation can provide its own configuration
or use a packaged fallback. If neither source is available, a warning helps the
maintainer locate the missing files. The application owns the configuration and
destinations.

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| LOG-01 | Supply an explicit configuration file. | The chosen appender receives the test marker. |
| LOG-02 | Neither the requested file nor fallback resource exists. | The warning identifies both missing sources. |
| LOG-03 | Initialize logging with several possible configuration sources. | A set `log4j.configuration` property leaves selection to Log4j. Otherwise the supplied path takes precedence, then a relative path beside the library, then the consumer resource. |

### quarkus

**HTTP request logging filters**

An operator investigating a service call needs to see which request entered the
application and which calls it made to other services. The developer can enable
observation at a REST endpoint, an outbound client or a Vert.x route. A request must
continue through its normal handler even when it has no headers.

The filters expose selected metadata while keeping query values and header contents
out of the recorded details. A path can itself contain identifying information. The
application owner must consider what the chosen routes reveal.

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| HTTP-01 | Log a REST request containing a header value and a query token. | Method, path and header name are visible while the tested values stay absent. |
| HTTP-02 | Log an outbound client call with query and header markers. | The outbound metadata excludes the tested query and header values. |
| HTTP-03 | Run the route filter with headers or an empty header set. | The filter publishes the method, path and available header names, then continues to the next handler. The tested query and header values stay absent. |
