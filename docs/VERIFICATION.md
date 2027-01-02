# NeitzelLib verification

[Product specification](SPECIFICATION.md) · [Handbooks](README.md)

Each outcome refines a rule. **Complete** means the cited check demonstrated that outcome within the stated scope. **Partial** identifies the missing boundary. **Missing** indicates an absent check. **Unassessed** means no current assessment is available. The final column records scope or the next check. Assessments reflect the reviewed development baseline on 20 December 2026. Reassess affected outcomes whenever behavior, dependencies or evidence change.

Run the module tests from the reactor root. The [operating guide](operations.md) describes native desktop prerequisites. A skipped native test does not refresh its earlier assessment.

## Finding a test

Search this project for the rule ID before the slash. JUnit Jupiter tests
carry a method-level `@Tag` for each requirement they exercise. Select that
tag in the test runner to run the corresponding methods. Check the actual
test counts and skipped cases. A tag identifies a check and says nothing
about whether it passed or whether other parts of the rule are covered.

For example, search for `CORE-01` in the core module or run
`./mvnw -pl core -Dgroups=CORE-01 test` from the reactor root.
The HTTP metadata check exercises three rules and carries three tags.

## Assessments

[core](#core) · [encryption](#encryption) · [injection](#injection) · [data-grid](#data-grid) · [data-grid-jdbc](#data-grid-jdbc) · [gson](#gson) · [fx](#fx) · [fx-injection](#fx-injection) · [fx-test](#fx-test) · [fx-example](#fx-example) · [net](#net) · [rdp](#rdp) · [rdp-h264](#rdp-h264) · [fx-rdp](#fx-rdp) · [chess](#chess) · [chessfx](#chessfx) · [log4j](#log4j) · [quarkus](#quarkus)

### core

[Command lines, resources and images](SPECIFICATION.md#core) · [Code and checks](modules/core/README.md#verification-by-rule)

| Outcome | Status | Observable effect | Evidence | Scope or remaining check |
| --- | --- | --- | --- | --- |
| CORE-01/A | Complete | `next()` throws `NoSuchElementException`. | [ArgumentProviderTest](../core/src/test/java/de/neitzel/core/commandline/ArgumentProviderTest.java#L13) | — |
| CORE-01/B | Complete | Repeated lookahead preserves a null element. Advancing consumes it and exposes the following string. | [ArgumentProviderTest](../core/src/test/java/de/neitzel/core/commandline/ArgumentProviderTest.java#L25) | Null and empty arrays start exhausted. |
| CORE-01/C | Complete | A marked consumer must guard the result of `peek()` even after `hasNext()`. | [Consumer check](../scripts/check-core-nullaway.py#L140) | Linux, JDK 25, [consumer with NullAway](modules/core/README.md#implementation). The parser separately validates all tokens. |
| CORE-02/A | Complete | The previously loaded `source` remains `explicit`. | [ConfigurationLocationTest](../core/src/test/java/de/neitzel/core/config/ConfigurationLocationTest.java#L33) | — |
| CORE-03/A | Complete | The query closes the statement and result set after early return or handler failure. | [QueryContractTest](../core/src/test/java/de/neitzel/core/sql/QueryContractTest.java#L77) | JDBC doubles. |
| CORE-04/A | Complete | The result keeps its dimensions and composites transparent pixels onto the background. | [ImageScalerTest](../core/src/test/java/de/neitzel/core/image/ImageScalerTest.java#L28) | — |
| CORE-05/A | Complete | A system snapshot identifies the foreground application and the inventory contains applications. | [ForegroundDetectorTest.java](../core/src/test/java/de/neitzel/core/desktop/ForegroundDetectorTest.java#L63) | X11 with a controlled WM_CLASS. Requires native desktop tests. |
| CORE-06/A | Complete | Absolute overrides are honored and relative paths cannot redirect storage to the working directory. | [ApplicationDirectoriesTest](../core/src/test/java/de/neitzel/core/config/ApplicationDirectoriesTest.java#L21) | — |
| CORE-07/A | Complete | Alias handling preserves the argument’s case. | [ParserTest](../core/src/test/java/de/neitzel/core/commandline/ParserTest.java#L69) | — |
| CORE-08/A | Complete | The well-formedness check rejects the document. | [XmlAndFileReaderTest](../core/src/test/java/de/neitzel/core/util/XmlAndFileReaderTest.java#L26) | — |
| CORE-09/A | Complete | The reader handles the mark when detecting the encoding. | [FileUtilsEncodingTest](../core/src/test/java/de/neitzel/core/io/FileUtilsEncodingTest.java#L52) | — |
| CORE-10/A | Complete | Null tokens fail with their index before any callback. | [ParserTest](../core/src/test/java/de/neitzel/core/commandline/ParserTest.java#L19) | Flag, required, optional and default arguments. |
| CORE-10/B | Complete | Missing and empty arrays dispatch nothing. An empty string remains a value. | [ParserTest](../core/src/test/java/de/neitzel/core/commandline/ParserTest.java#L40) | — |
| CORE-10/C | Complete | A callback cannot replace a later token in the validated sequence. | [ParserTest](../core/src/test/java/de/neitzel/core/commandline/ParserTest.java#L55) | — |
| CORE-11/A | Complete | All eight packages expose the JSpecify default. | [NullContractTest](../core/src/test/java/de/neitzel/core/util/NullContractTest.java#L20) | Package annotations inspected at runtime. |
| CORE-11/B | Complete | NullAway rejects unchecked window access and accepts guarded access. | [Consumer check](../scripts/check-core-nullaway.py#L140) | Linux, JDK 25, consumer with NullAway. No native desktop required. |
| CORE-11/C | Complete | The regular core compiler rejects an unsafe dereference of `peek()` and accepts the guarded access. | [Isolated build check](../scripts/check-core-nullaway.py#L78) | Linux, JDK 25. Uses the package default and unchanged POMs without a profile. |
| CORE-12/A | Complete | Invalid definitions leave names, aliases and the positional handler intact. | [Rejected replacements](../core/src/test/java/de/neitzel/core/commandline/ParserRegistrationTest.java#L24) | Includes conflicting keys and missing callbacks. |
| CORE-12/B | Complete | Constructor and builder accept omitted aliases and descriptions. | [Optional fields](../core/src/test/java/de/neitzel/core/commandline/ParserRegistrationTest.java#L74) | Both callbacks run in input order. |
| CORE-12/C | Complete | Later edits leave dispatch and help intact. | [Registration snapshot](../core/src/test/java/de/neitzel/core/commandline/ParserRegistrationTest.java#L89) | Includes positional and alias lookup. |
| CORE-13/A | Complete | Absent, empty or whitespace-only SQL is rejected before either execution path touches JDBC. | [SQL preconditions](../core/src/test/java/de/neitzel/core/sql/QueryContractTest.java#L171) | JDBC doubles. |
| CORE-13/B | Complete | Missing factory is reported without SQL values before JDBC or handler invocation. | [Factory precondition](../core/src/test/java/de/neitzel/core/sql/QueryContractTest.java#L197) | Handler would ignore the stream. |
| CORE-13/C | Complete | Substitution requires nonblank SQL. A blank result is rejected during execution. After correction a statement runs without a factory. | [Substitution and execution](../core/src/test/java/de/neitzel/core/sql/QueryContractTest.java#L212) | JDBC doubles. |
| CORE-14/A | Complete | Nullable expansion and truncation preserve null. | [Optional text](../core/src/test/java/de/neitzel/core/util/NullContractTest.java#L37) | The encoder separately maps null to empty text. |
| CORE-14/B | Complete | Configuration distinguishes a missing key with or without a fallback from an explicitly empty value. | [Configuration fallbacks](../core/src/test/java/de/neitzel/core/config/ConfigurationContractTest.java#L22) | Quote removal applies to stored values and fallbacks. |
| CORE-14/C | Complete | Message retrieval uses its fallback for a missing key. Formatting resolves the pattern through the existing lookup and rejects a null pattern. | [Message fallbacks](../core/src/test/java/de/neitzel/core/util/NullContractTest.java#L65) | Synthetic resource bundle, including an override that returns null. |
| CORE-14/D | Complete | A marked consumer can use non-null results directly. NullAway rejects unchecked legacy string transformations and nullable configuration and message lookups. | [Consumer check](../scripts/check-core-nullaway.py#L140) | Linux, JDK 25. The guarded variant compiles. |
| CORE-14/E | Complete | Present text can be used directly through the non-null operations. | [Present text](../core/src/test/java/de/neitzel/core/util/NullContractTest.java#L50) | Truncation includes zero, unchanged text and invalid negative limits. |
| CORE-14/F | Complete | Derived configuration access honors the overridable lookup. | [Overridden lookup](../core/src/test/java/de/neitzel/core/config/ConfigurationContractTest.java#L38) | Quote removal still rejects an absent lookup result. |
| CORE-14/G | Complete | Truncation keeps the leading UTF-16 code units, preserves a fitting string by identity and rejects a negative limit. | [String contract test](../core/src/test/java/de/neitzel/core/util/NullContractTest.java#L100) | JDK 25. Includes an input shortened across a surrogate pair. |
| CORE-14/H | Complete | OpenJML proves the prefix, length, identity and negative-limit exception for non-null text. | [String source proof](../scripts/check-core-openjml.py#L40) | Linux x86_64, OpenJML 21.0.30. Bundled String contracts and feasibility at precondition and exit. |
| CORE-14/I | Complete | Returning the last code unit of `ab` with limit one violates the prefix postcondition even though its length is correct. | [Suffix counterexample](../scripts/check-core-openjml.py#L50) | Temporary mutation with the same OpenJML configuration. |
| CORE-15/A | Complete | Integer search includes the last element, returns false for missing values and preserves the array. | [ArrayUtilsTest](../core/src/test/java/de/neitzel/core/util/ArrayUtilsTest.java#L16) | JDK 25. Includes empty and single-element arrays and integer extrema. |
| CORE-15/B | Complete | OpenJML proves membership equivalence, valid array reads, absence of writes and termination with feasible assumptions. | [Source proof](../scripts/check-core-openjml.py#L87) | [Separate Linux CI](operations.md#run-the-openjml-source-checks) with OpenJML 21.0.30, bundled JDK 21 and Z3 5.1.0. Checks char, int and long individually for non-null inputs. |
| CORE-15/C | Complete | Skipping the last element fails the membership postcondition separately for each primitive overload. | [Counterexample](../scripts/check-core-openjml.py#L89) | Same Linux proof environment. Requires the verification failure and postcondition diagnostic. |
| CORE-15/D | Complete | Character search includes the last element and handles empty arrays. | [Character search](../core/src/test/java/de/neitzel/core/util/ArrayUtilsTest.java#L30) | JDK 25. Also checks that the array contents are preserved. |
| CORE-15/E | Complete | Long search includes the last element and handles empty arrays. | [Long search](../core/src/test/java/de/neitzel/core/util/ArrayUtilsTest.java#L40) | JDK 25. Also checks that the array contents are preserved. |

### encryption

[Format-preserving wrapper](SPECIFICATION.md#encryption) · [Code and checks](modules/encryption/README.md#verification-by-rule)

| Outcome | Status | Observable effect | Evidence | Scope or remaining check |
| --- | --- | --- | --- | --- |
| FORMAT-01/A | Complete | Both methods return the short value unchanged. | [FF1EncryptionTest](../encryption/src/test/java/de/neitzel/encryption/FF1EncryptionTest.java#L34) | — |
| FORMAT-02/A | Complete | Both directions report `IllegalArgumentException` with the invalid position. | [FF1EncryptionTest](../encryption/src/test/java/de/neitzel/encryption/FF1EncryptionTest.java#L50) | JDK 25. Checks the exact exception type. |
| FORMAT-03/A | Complete | Both wrapper calls return null for absent input. | [Absent input test](../encryption/src/test/java/de/neitzel/encryption/FF1EncryptionTest.java#L62) | JDK 25. Both production methods have a null guard before validation and delegation. |

### injection

[Component discovery and lifetimes](SPECIFICATION.md#injection) · [Code and checks](modules/injection/README.md#verification-by-rule)

| Outcome | Status | Observable effect | Evidence | Scope or remaining check |
| --- | --- | --- | --- | --- |
| INJECT-01/A | Complete | Creation injects a distinct instance and preserves the existing singleton. | [ApplicationContextInjectionTest](../injection/src/test/java/de/neitzel/injection/ApplicationContextInjectionTest.java#L79) | — |
| INJECT-02/A | Complete | Startup reports the index problem. | [IndexedApplicationContextTest](../injection/src/test/java/de/neitzel/injection/IndexedApplicationContextTest.java#L84) | — |
| INJECT-03/A | Complete | An empty singleton stays empty after a null input and retains the first non-null reference. A prototype keeps its slot empty. | [ComponentDataTest](../injection/src/test/java/de/neitzel/injection/ComponentDataTest.java#L18) | JDK 25; exercises the getter generated by Lombok. |
| INJECT-03/B | Complete | The existing setter preserves prototype storage, writes only the empty singleton slot and rejects reassignment without writes. | [Source proof](../scripts/check-injection-openjml.py#L53) | Linux x86_64, OpenJML 21.0.30 with bundled JDK 21 and Z3 5.1.0. Lombok 1.18.48 resolves the annotation with processing disabled. |
| INJECT-03/C | Complete | Removing the singleton guard violates the no-write frame or exception contract. | [Overwrite counterexample](../scripts/check-injection-openjml.py#L55) | Isolated source copy under the same proof environment. |

### data-grid

[Queries, snapshots and published pages](SPECIFICATION.md#data-grid) · [Code and checks](modules/data-grid/README.md#verification-by-rule)

| Outcome | Status | Observable effect | Evidence | Scope or remaining check |
| --- | --- | --- | --- | --- |
| GRID-01/A | Complete | The fragment is literal and a missing value differs from empty text. | [GridContractsTest](../data-grid/src/test/java/de/neitzel/grid/GridContractsTest.java#L18) | — |
| GRID-02/A | Complete | The first attempt requests confirmation and the new attempt checks the current data. | [MemoryGridSourceTest](../data-grid/src/test/java/de/neitzel/grid/MemoryGridSourceTest.java#L130) | — |
| GRID-03/A | Complete | Stale results cannot replace the current page. | [GridCoordinatorTest](../data-grid/src/test/java/de/neitzel/grid/GridCoordinatorTest.java#L136) | — |
| GRID-04/A | Complete | The previous page survives and retry targets the latest query. | [GridCoordinatorTest](../data-grid/src/test/java/de/neitzel/grid/GridCoordinatorTest.java#L165) | — |
| GRID-05/A | Complete | The compiled grid module passes the dependency rule for JavaFX, JDBC, Gson and their NeitzelLib adapters. | [Production bytecode](../data-grid/src/test/java/de/neitzel/grid/GridArchitectureTest.java#L25) | ArchUnit imports the location of the compiled grid interface. |
| GRID-05/B | Complete | The same rule reports the JDBC field and its type in a separate counterexample. | [JDBC counterexample](../data-grid/src/test/java/de/neitzel/grid/GridArchitectureTest.java#L35) | A synthetic fixture is imported only for this check. |
| GRID-06/A | Complete | A paged request computes zero and maximal offsets and distinguishes bad fields from overflow. | [Paging contract](../data-grid/src/test/java/de/neitzel/grid/GridContractsTest.java#L129) | Regular JDK 25 tests. |
| GRID-06/B | Complete | The constructor establishes valid paging fields and a representable product, and the offset returns that product without writes. | [Source proof](../scripts/check-grid-openjml.py#L34) | [Separate Linux CI](operations.md#run-the-openjml-source-checks) with OpenJML 21.0.30. Based on its Math.multiplyExact contract. |
| GRID-06/C | Complete | Removing the overflow check causes the constructor invariant proof to fail. | [Overflow counterexample](../scripts/check-grid-openjml.py#L37) | The mutation uses an isolated source copy. |
| GRID-06/D | Complete | Returning zero for every valid page violates the offset equality postcondition. | [Offset counterexample](../scripts/check-grid-openjml.py#L42) | A separate mutation replaces just the offset calculation. |

### data-grid-jdbc

[Consistent H2 pages](SPECIFICATION.md#data-grid-jdbc) · [Code and checks](modules/data-grid-jdbc/README.md#verification-by-rule)

| Outcome | Status | Observable effect | Evidence | Scope or remaining check |
| --- | --- | --- | --- | --- |
| JDBC-01/A | Complete | The adapter returns the literal matches in page order. | [JdbcGridSourceTest](../data-grid-jdbc/src/test/java/de/neitzel/grid/jdbc/JdbcGridSourceTest.java#L37) | — |
| JDBC-02/A | Complete | The adapter releases the connection on failure. | [JdbcGridSourceTest](../data-grid-jdbc/src/test/java/de/neitzel/grid/jdbc/JdbcGridSourceTest.java#L66) | — |
| JDBC-03/A | Complete | An exact last page has no successor and one extra row sets the flag. | [H2 query](../data-grid-jdbc/src/test/java/de/neitzel/grid/jdbc/JdbcGridSourceTest.java#L38) | H2 query path on JDK 25. |
| JDBC-03/B | Complete | The production calculation returns whether rows remain after the page without overflow. | [Source proof](../scripts/check-jdbc-openjml.py#L44) | Linux x86_64, OpenJML 21.0.30 with bundled JDK 21 and Z3 5.1.0; uses a mathematical sum for the specification. |
| JDBC-03/C | Complete | Using an inclusive comparison incorrectly sets the flag for an exact last page. | [Boundary counterexample](../scripts/check-jdbc-openjml.py#L46) | Isolated source copy under the same proof environment. |
| JDBC-03/D | Complete | Extreme nonnegative counts, offsets and positive page sizes preserve the correct successor flag. | [Boundary test](../data-grid-jdbc/src/test/java/de/neitzel/grid/jdbc/JdbcGridSourceTest.java#L116) | Scalar inputs on JDK 25. |

### gson

[JSON adapters and durable grid preferences](SPECIFICATION.md#gson) · [Code and checks](modules/gson/README.md#verification-by-rule)

| Outcome | Status | Observable effect | Evidence | Scope or remaining check |
| --- | --- | --- | --- | --- |
| JSON-01/A | Complete | The adapter omits that field from output and retains other fields. | [AdapterContractTest](../gson/src/test/java/de/neitzel/gson/adapter/AdapterContractTest.java#L31) | — |
| JSON-02/A | Complete | Decoding rejects the unsupported input. | [GridSetupJsonTest](../gson/src/test/java/de/neitzel/gson/grid/GridSetupJsonTest.java#L72) | — |
| JSON-02/B | Complete | The production guard uses the original schema for version 1 and the grouping schema for version 2. Other integer versions raise an exception. | [Source proof](../scripts/check-gson-openjml.py#L44) | Linux x86_64, OpenJML 21.0.30 with bundled JDK 21 and Z3 5.1.0; the input is an already parsed integer. |
| JSON-02/C | Complete | Accepting format 3 as a grouping format violates the exception contract. | [Future-format counterexample](../scripts/check-gson-openjml.py#L46) | Isolated source copy under the same proof environment. |
| JSON-02/D | Complete | The production decoder reads both valid schemas and rejects a version 3 payload at the guard. | [Decoder test](../gson/src/test/java/de/neitzel/gson/grid/GridSetupJsonTest.java#L173) | JDK 25 with the production Gson adapter. |
| JSON-03/A | Complete | At most one replacement succeeds. | [GridFileStoreTest](../gson/src/test/java/de/neitzel/gson/grid/GridFileStoreTest.java#L87) | — |

### fx

[Managed Views and desktop controls](SPECIFICATION.md#fx) · [Code and checks](modules/fx/README.md#verification-by-rule)

| Outcome | Status | Observable effect | Evidence | Scope or remaining check |
| --- | --- | --- | --- | --- |
| FX-01/A | Complete | Both Views share the ViewModel and the remaining View keeps working. | [ManagedViewTest](../fx/src/test/java/de/neitzel/fx/view/ManagedViewTest.java#L45) | — |
| FX-02/A | Complete | The loader detaches earlier bindings and releases the controller. | [ManagedViewTest](../fx/src/test/java/de/neitzel/fx/view/ManagedViewTest.java#L93) | — |
| FX-03/A | Complete | The command retains its running slot until the worker exits. | [AsyncCommandTest](../fx/src/test/java/de/neitzel/fx/view/AsyncCommandTest.java#L153) | — |
| FX-04/A | Complete | The restored workspace includes the expected group selection and overlay mode. | [RestoreDockingLayoutTest](../fx/src/test/java/de/neitzel/fx/view/RestoreDockingLayoutTest.java#L35) | — |
| FX-05/A | Complete | No query or automatic replacement occurs before an explicit successful reset. | [GridPersistenceAttachmentTest](../fx/src/test/java/de/neitzel/fx/view/GridPersistenceAttachmentTest.java#L170) | — |
| FX-06/A | Complete | Permission is local to the individual view and the reopened document starts offline. | [HtmlViewerTest](../fx/src/test/java/de/neitzel/fx/control/HtmlViewerTest.java#L278) | — |
| FX-07/A | Complete | The late result cannot republish into the closed grid. | [DataGridTest](../fx/src/test/java/de/neitzel/fx/view/DataGridTest.java#L269) | — |
| FX-08/A | Complete | Typing continues at the original caret. | [NativeKeyboardDockingTest.java](../fx/src/test/java/de/neitzel/fx/view/NativeKeyboardDockingTest.java#L50) | Three native keyboard transfers on X11 with Openbox. |
| FX-09/A | Complete | The selected theme and the managed scene styles survive the failed selection. | [ThemeManagerTest](../fx/src/test/java/de/neitzel/fx/view/ThemeManagerTest.java#L120) | — |
| FX-10/A | Complete | The old selection survives and the staged rows are released. | [TableResultsTest](../fx/src/test/java/de/neitzel/fx/view/TableResultsTest.java#L130) | — |
| FX-11/A | Complete | The Table clears its selected element. | [SelectARowTest](../fx/src/test/java/de/neitzel/fx/view/SelectARowTest.java#L71) | — |
| FX-12/A | Complete | The snapshot validator accepts the root sentinel and finite positive dimensions and rejects invalid group, root and floating sizes. | [Snapshot validation tests](../fx/src/test/java/de/neitzel/fx/docking/DockSnapshotGeometryTest.java#L23) | JDK 25; exercises both signed zeros, NaN, infinities and the finite positive endpoints. |
| FX-12/B | Complete | The two production predicates implement the finite-positive range and the root's additional sentinel for IEEE 754 doubles. | [Floating-point source proofs](../scripts/check-fx-openjml.py#L45) | Linux x86_64, OpenJML 21.0.30 with bundled JDK 21, Z3 5.1.0 and `--fpreal=false`. |
| FX-12/C | Complete | Accepting zero or positive infinity violates the dimension postcondition. | [Zero and infinity counterexamples](../scripts/check-fx-openjml.py#L48) | Separate mutations in an isolated source copy. |

### fx-injection

[Neitzel services in FXML](SPECIFICATION.md#fx-injection) · [Code and checks](modules/fx-injection/README.md#verification-by-rule)

| Outcome | Status | Observable effect | Evidence | Scope or remaining check |
| --- | --- | --- | --- | --- |
| BRIDGE-01/A | Complete | Each managed Component can be loaded under the same service context. | [NeitzelViewDependenciesTest](../fx-injection/src/test/java/de/neitzel/fx/injection/NeitzelViewDependenciesTest.java#L57) | — |
| BRIDGE-02/A | Complete | The adapter reports checked and unchecked release failures. | [NeitzelViewDependencyFailuresTest](../fx-injection/src/test/java/de/neitzel/fx/injection/NeitzelViewDependencyFailuresTest.java#L39) | — |
| BRIDGE-03/A | Complete | Direct absence gives an empty result, and a registered service's failed lookup during construction propagates with the missing type in its cause chain. | [Container lookup test](../fx-injection/src/test/java/de/neitzel/fx/injection/NeitzelViewDependencyFailuresTest.java#L82) | Real scanned application context and bridge on JDK 25. |

### fx-test

[Isolated JavaFX fixture for JUnit](SPECIFICATION.md#fx-test) · [Code and checks](modules/fx-test/README.md#verification-by-rule)

| Outcome | Status | Observable effect | Evidence | Scope or remaining check |
| --- | --- | --- | --- | --- |
| FIXTURE-01/A | Complete | The assertion names the timed-out condition and the fixture remains usable. | [FxFixtureTest](../fx-test/src/test/java/de/neitzel/fx/test/FxFixtureTest.java#L30) | JDK 25; exercises the observed timeout and follow-up success without asserting a wall-clock duration. |
| FIXTURE-02/A | Complete | Teardown detaches the View and surfaces the callback failure. | [FxFixtureTest](../fx-test/src/test/java/de/neitzel/fx/test/FxFixtureTest.java#L57) | — |

### fx-example

[Person Desk and workspace demonstrations](SPECIFICATION.md#fx-example) · [Code and checks](modules/fx-example/README.md#verification-by-rule)

| Outcome | Status | Observable effect | Evidence | Scope or remaining check |
| --- | --- | --- | --- | --- |
| DESK-01/A | Complete | The form displays the supplied person. | [DeskLoadsTest](../fx-example/src/test/java/de/neitzel/fx/example/DeskLoadsTest.java#L73) | — |
| DESK-02/A | Complete | The conversion failure is recorded and then cleared. | [DeskLoadsTest](../fx-example/src/test/java/de/neitzel/fx/example/DeskLoadsTest.java#L183) | — |
| DESK-03/A | Complete | The prior file survives and a retry is possible. | [WorkspaceStoreTest](../fx-example/src/test/java/de/neitzel/fx/example/docking/workspace/WorkspaceStoreTest.java#L50) | — |
| DESK-04/A | Complete | The workspace retains the editor and its content. | [NativeReferenceWorkspaceTest.java](../fx-example/src/test/java/de/neitzel/fx/example/docking/workspace/NativeReferenceWorkspaceTest.java#L59) | Native close veto followed by a successful save on X11 with Openbox. |
| DESK-05/A | Complete | The FXML price editor accepts the exact limits and preserves the price in the less-than-or-equal operand. Negative, excessive and inexact values are rejected. | [ProductGridDemoTest](../fx-example/src/test/java/de/neitzel/fx/example/grid/ProductGridDemoTest.java#L323) | JDK 25; exercises the production FXML controller. |

### net

[Mail, synchronization and Stalwart administration](SPECIFICATION.md#net) · [Code and checks](modules/net/README.md#verification-by-rule)

| Outcome | Status | Observable effect | Evidence | Scope or remaining check |
| --- | --- | --- | --- | --- |
| NETWORK-01/A | Complete | An unsplittable chain is rejected before sending a request. | [JmapBatchTest](../net/src/test/java/de/neitzel/net/jmap/JmapBatchTest.java#L102) | — |
| NETWORK-02/A | Complete | A subsequent attempt can resume from the completed page. | [JmapDeltaTest](../net/src/test/java/de/neitzel/net/jmap/core/JmapDeltaTest.java#L131) | — |
| NETWORK-03/A | Complete | The client distinguishes these outcomes without automatically replaying the write. | [JmapSetTest](../net/src/test/java/de/neitzel/net/jmap/core/JmapSetTest.java#L136) | — |
| NETWORK-04/A | Complete | Schema lookup follows the new revision. | [StalwartAccessTest](../net/src/test/java/de/neitzel/net/stalwart/http/StalwartAccessTest.java#L80) | — |
| NETWORK-05/A | Complete | The request targets the selected property and handles a registry reply without states. | [RegistryWriterTest](../net/src/test/java/de/neitzel/net/stalwart/http/RegistryWriterTest.java#L154) | — |
| NETWORK-06/A | Complete | The monitor delivers the observed event and releases resources. | [ImapAccountMonitorTest](../net/src/test/java/de/neitzel/net/imap/ImapAccountMonitorTest.java#L31) | — |
| NETWORK-07/A | Complete | The reader reports no progress and preserves the partial result. | [JmapReaderTest](../net/src/test/java/de/neitzel/net/jmap/core/JmapReaderTest.java#L124) | — |
| NETWORK-08/A | Complete | The patch targets only the work address and preserves the personal entry. | [ContactBooksTest](../net/src/test/java/de/neitzel/net/jmap/contacts/ContactBooksTest.java#L21) | — |
| NETWORK-09/A | Complete | Invalid content is distinguished from request rejection and the old active script survives. | [SieveAccountTest](../net/src/test/java/de/neitzel/net/jmap/sieve/SieveAccountTest.java#L52) | — |
| NETWORK-10/A | Complete | The decoded notification preserves the unknown right. | [SharingAccountTest](../net/src/test/java/de/neitzel/net/jmap/sharing/SharingAccountTest.java#L107) | — |
| NETWORK-11/A | Complete | The adapter reports visible quota data without requiring a vendor-specific capability. | [QuotaAccountTest](../net/src/test/java/de/neitzel/net/jmap/quota/QuotaAccountTest.java#L29) | — |
| NETWORK-12/A | Complete | Recovery identifies the committed draft through its correlation marker. | [MailProbeTest](../net/src/test/java/de/neitzel/net/jmap/mail/MailProbeTest.java#L278) | — |
| NETWORK-13/A | Complete | Nested and overlapping references stay within the same contiguous group, independent calls stay ordered, and an undersized limit is rejected. | [Batch partition test](../net/src/test/java/de/neitzel/net/jmap/JmapBatchTest.java#L245) | JDK 25; synthetic invocations on the production partition path. |
| NETWORK-13/B | Complete | Each backward step returns a nonempty range with every included invocation's earliest dependency, leaves the input intact and reduces the remaining prefix. | [Source proof](../scripts/check-net-openjml.py#L44) | Linux x86_64, OpenJML 21.0.30 with bundled JDK 21 and Z3 5.1.0; assumes every input dependency lies in 0 through its own index. |
| NETWORK-13/C | Complete | Discarding the earlier group boundary violates closure under the dependency table. | [Boundary counterexample](../scripts/check-net-openjml.py#L46) | Isolated source copy under the same proof environment. |

### rdp

[Remote desktop sessions](SPECIFICATION.md#rdp) · [Code and checks](modules/rdp/README.md#verification-by-rule)

| Outcome | Status | Observable effect | Evidence | Scope or remaining check |
| --- | --- | --- | --- | --- |
| RDP-01/A | Complete | The handshake fails before opening a desktop. | [SecureTransportTest](../rdp/src/test/java/de/neitzel/rdp/SecureTransportTest.java#L93) | — |
| RDP-02/A | Complete | Reserved releases remain admissible and preserve ordering. | [SessionConnectionTest](../rdp/src/test/java/de/neitzel/rdp/SessionConnectionTest.java#L62) | — |
| RDP-03/A | Complete | Pending input for the old activation cannot start a write to the new desktop. | [SessionConnectionTest](../rdp/src/test/java/de/neitzel/rdp/SessionConnectionTest.java#L191) | — |
| RDP-04/A | Complete | The client presents the clipped result and acknowledges the frame. | [GraphicsDesktopTest](../rdp/src/test/java/de/neitzel/rdp/GraphicsDesktopTest.java#L29) | — |
| RDP-05/A | Complete | The desktop reports exact valid pixel counts and raises the existing graphics error for invalid dimensions or an exceeded pixel budget. | [GraphicsDesktopTest](../rdp/src/test/java/de/neitzel/rdp/GraphicsDesktopTest.java#L151) | JDK 25; synthetic widths and heights, with no buffers allocated. |
| RDP-05/B | Complete | The pixel-count helper returns the exact product within the configured limits and a zero rejection result otherwise. | [Source proof](../scripts/check-rdp-openjml.py#L44) | Linux x86_64, OpenJML 21.0.30 with bundled JDK 21 and Z3 5.1.0; assumes a positive budget. |
| RDP-05/C | Complete | Removing the pixel budget check violates the pixel count postcondition. | [Budget counterexample](../scripts/check-rdp-openjml.py#L46) | Isolated source copy under the same proof environment. |

### rdp-h264

[AVC graphics for remote desktops](SPECIFICATION.md#rdp-h264) · [Code and checks](modules/rdp-h264/README.md#verification-by-rule)

| Outcome | Status | Observable effect | Evidence | Scope or remaining check |
| --- | --- | --- | --- | --- |
| AVC-01/A | Complete | The decoder rejects the truncated input and can process a fresh sequence. | [Avc420GraphicsTest](../rdp-h264/src/test/java/de/neitzel/rdp/Avc420GraphicsTest.java#L37) | — |
| AVC-02/A | Complete | Decoding restarts with the new dimensions. | [Avc420GraphicsTest](../rdp-h264/src/test/java/de/neitzel/rdp/Avc420GraphicsTest.java#L107) | — |
| AVC-03/A | Complete | The renderer reconstructs both layouts while retaining masked main history. | [Avc420GraphicsTest](../rdp-h264/src/test/java/de/neitzel/rdp/Avc420GraphicsTest.java#L130) | — |
| AVC-04/A | Complete | The scalar check distinguishes the exact picture and reference limits, rejects a reference-only excess and rejects unaligned dimensions. | [H264DimensionsTest](../rdp-h264/src/test/java/de/neitzel/rdp/h264/H264DimensionsTest.java#L18) | JDK 25; uses the existing picture budget with synthetic scalars. |
| AVC-04/B | Complete | Accepted dimensions are positive and aligned, and the picture and reference pixel counts fit their budgets without overflow. | [Source proof](../scripts/check-h264-openjml.py#L44) | Linux x86_64, OpenJML 21.0.30 with bundled JDK 21 and Z3 5.1.0; assumes a positive per-picture budget. |
| AVC-04/C | Complete | Removing the reference budget check violates the postcondition. | [Reference counterexample](../scripts/check-h264-openjml.py#L46) | Isolated source copy under the same proof environment. |

### fx-rdp

[An embedded remote desktop](SPECIFICATION.md#fx-rdp) · [Code and checks](modules/fx-rdp/README.md#verification-by-rule)

| Outcome | Status | Observable effect | Evidence | Scope or remaining check |
| --- | --- | --- | --- | --- |
| DESKTOP-01/A | Complete | The adapter rejects margin and excluded edge clicks, maps the last visible pixel and clamps an active drag while preserving button transitions. | [RdpDesktopViewTest](../fx-rdp/src/test/java/de/neitzel/fx/rdp/RdpDesktopViewTest.java#L132) | JDK 25; production mapping also exercises NaN and infinity. |
| DESKTOP-01/B | Complete | The hit predicate checks the half-open interval with Java floating-point comparisons. The integral clamp returns a valid pixel for every positive desktop size. | [Source proofs](../scripts/check-fx-rdp-openjml.py#L45) | Linux x86_64, OpenJML 21.0.30 with bundled JDK 21, Z3 5.1.0 and `--fpreal=false`. Hit edges must be finite and ordered. |
| DESKTOP-01/C | Complete | Removing the upper clamp violates the valid pixel range. | [Upper-edge counterexample](../scripts/check-fx-rdp-openjml.py#L48) | Isolated source copy under the same proof environment. |
| DESKTOP-02/A | Complete | The existing modifier remains under its original owner’s control. | [RdpDesktopViewTest](../fx-rdp/src/test/java/de/neitzel/fx/rdp/RdpDesktopViewTest.java#L230) | — |
| DESKTOP-03/A | Complete | The old attachment can no longer repaint the new desktop. | [RdpDesktopViewTest](../fx-rdp/src/test/java/de/neitzel/fx/rdp/RdpDesktopViewTest.java#L103) | — |

### chess

[Standard chess rules, game records and analysis](SPECIFICATION.md#chess) · [Code and checks](modules/chess/README.md#verification-by-rule)

| Outcome | Status | Observable effect | Evidence | Scope or remaining check |
| --- | --- | --- | --- | --- |
| CHESS-01/A | Complete | The capture is excluded from legal play. | [ChessRulesTest](../chess/src/test/java/de/neitzel/chess/ChessRulesTest.java#L74) | — |
| CHESS-02/A | Complete | The game distinguishes claimable repetition from automatic termination. | [GameTest](../chess/src/test/java/de/neitzel/chess/game/GameTest.java#L57) | — |
| CHESS-03/A | Complete | Both balances are restored and the expired side cannot commit the move. | [GameClockTest](../chess/src/test/java/de/neitzel/chess/game/GameClockTest.java#L61) | — |
| CHESS-04/A | Complete | Invalid records are reported separately from accepted games. | [PgnRecoveryTest](../chess/src/test/java/de/neitzel/chess/study/PgnRecoveryTest.java#L55) | — |
| CHESS-05/A | Complete | The path distinguishes an available or announced claim from the same board alone. | [NegamaxTest](../chess/src/test/java/de/neitzel/chess/search/NegamaxTest.java#L38) | — |
| CHESS-06/A | Complete | The caller reclaims the offending engine process. | [ExternalUciEngineTest](../chess/src/test/java/de/neitzel/chess/uci/ExternalUciEngineTest.java#L102) | — |
| CHESS-07/A | Complete | Their tree nodes keep separate parents and histories. | [VariationTreeTest](../chess/src/test/java/de/neitzel/chess/study/VariationTreeTest.java#L41) | — |
| CHESS-08/A | Complete | The previous output bytes survive both failures. | [PgnCorpusTest](../chess/src/test/java/de/neitzel/chess/study/PgnCorpusTest.java#L63) | — |
| CHESS-09/A | Complete | The decision can fall back to search. | [SyzygyTest](../chess/src/test/java/de/neitzel/chess/endgame/SyzygyTest.java#L46) | — |
| CHESS-10/A | Complete | The explanation calls the fork a threat. | [TacticalMotifsTest](../chess/src/test/java/de/neitzel/chess/analysis/TacticalMotifsTest.java#L26) | — |
| CHESS-11/A | Complete | The report records both color assignments and the measured result interval. | [EngineMatchesTest](../chess/src/test/java/de/neitzel/chess/tools/EngineMatchesTest.java#L63) | — |
| CHESS-12/A | Complete | Construction and lowercase parsing use the same zero-based board convention. Invalid coordinates and notation are rejected. | [SquareTest](../chess/src/test/java/de/neitzel/chess/SquareTest.java#L24) | JDK 25, synthetic square coordinates. |
| CHESS-12/B | Complete | The constructor establishes the board bounds, and parsing maps both characters to the corresponding coordinates. | [Source proof](../scripts/check-chess-openjml.py#L38) | Linux x86_64, OpenJML 21.0.30 with bundled JDK 21, String contracts and Z3 5.1.0. Feasibility at precondition and exit. |
| CHESS-12/C | Complete | Accepting file 8 in the constructor breaks its contract. | [Boundary counterexample](../scripts/check-chess-openjml.py#L41) | Isolated source copy under the same proof environment. |

### chessfx

[Interactive chessboard](SPECIFICATION.md#chessfx) · [Code and checks](modules/chessfx/README.md#verification-by-rule)

| Outcome | Status | Observable effect | Evidence | Scope or remaining check |
| --- | --- | --- | --- | --- |
| BOARD-01/A | Complete | No square is returned. | [BoardGeometryTest](../chessfx/src/test/java/de/neitzel/chessfx/BoardGeometryTest.java#L36) | — |
| BOARD-02/A | Complete | The control delivers the same move request. | [ChessBoardControlTest](../chessfx/src/test/java/de/neitzel/chessfx/ChessBoardControlTest.java#L141) | — |
| BOARD-03/A | Complete | The move waits for a piece choice. | [ChessBoardControlTest](../chessfx/src/test/java/de/neitzel/chessfx/ChessBoardControlTest.java#L304) | — |
| BOARD-04/A | Complete | The two annotation layers remain independent. | [ChessBoardControlTest](../chessfx/src/test/java/de/neitzel/chessfx/ChessBoardControlTest.java#L51) | — |
| BOARD-05/A | Complete | Both top-left anchors and all 64 round trips in each direction and orientation agree with the board convention. | [BoardGeometryTest](../chessfx/src/test/java/de/neitzel/chessfx/BoardGeometryTest.java#L49) | Synthetic coordinates in the JDK 25 module build. |
| BOARD-05/B | Complete | Display and model coordinate mappings are exact and reverse each other for both orientations. | [Source and composition proof](../scripts/check-chess-openjml.py#L55) | Linux x86_64, OpenJML 21.0.30 with bundled JDK 21 and Z3 5.1.0. Uses the production Square source contract. |
| BOARD-05/C | Complete | Using the visible column directly as Black's file violates the orientation postcondition. | [Axis counterexample](../scripts/check-chess-openjml.py#L62) | Isolated source copy under the same proof environment. |

### log4j

[Legacy Log4j configuration lookup](SPECIFICATION.md#log4j) · [Code and checks](modules/log4j/README.md#verification-by-rule)

| Outcome | Status | Observable effect | Evidence | Scope or remaining check |
| --- | --- | --- | --- | --- |
| LOG-01/A | Complete | The chosen appender receives the test marker. | [Log4jLocationTest](../log4j/src/test/java/de/neitzel/log4j/Log4jLocationTest.java#L35) | — |
| LOG-02/A | Complete | The warning identifies both missing sources. | [Log4jConfigurationTest](../log4j/src/test/java/de/neitzel/log4j/Log4jConfigurationTest.java#L81) | — |
| LOG-03/A | Complete | An explicit property preserves the existing setup. The supplied path, artifact neighbor and consumer resource are selected in order. | [Configuration precedence test](../log4j/src/test/java/de/neitzel/log4j/Log4jConfigurationTest.java#L35) | Real Log4j on JDK 25; competing local files and resource have distinct levels. |

### quarkus

[HTTP request logging filters](SPECIFICATION.md#quarkus) · [Code and checks](modules/quarkus/README.md#verification-by-rule)

| Outcome | Status | Observable effect | Evidence | Scope or remaining check |
| --- | --- | --- | --- | --- |
| HTTP-01/A | Complete | Method, raw path and header name are visible while the query key, query value and header value markers stay absent. | [RequestLoggingTest](../quarkus/src/test/java/de/neitzel/quarkus/util/RequestLoggingTest.java#L31) | JDK 25; production filter with synthetic request context and captured log. |
| HTTP-02/A | Complete | The outbound metadata excludes the tested query keys and values and header values. | [RequestLoggingTest](../quarkus/src/test/java/de/neitzel/quarkus/util/RequestLoggingTest.java#L32) | JDK 25; production filter with synthetic client context and captured log. |
| HTTP-03/A | Complete | The route logs selected metadata and continues with or without headers. Query and header value markers stay absent. | [RequestLoggingTest](../quarkus/src/test/java/de/neitzel/quarkus/util/RequestLoggingTest.java#L33) | JDK 25; synthetic Vert.x inputs and captured log. |
