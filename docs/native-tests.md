# Native Image tests for NeitzelLib applications

If you ship a JavaFX application as a GraalVM Native Image, run at least one
representative workflow against the packaged executable on each operating
system, architecture and JavaFX backend you support. Keep the ordinary JVM
suite for detailed behavior checks. Use the native run to verify that the
application can still resolve its FXML, bindings, services and resources when
compiled ahead of time.

- [Why native tests are required](#why-native-tests-are-required)
- [Prepare an MVVM application for Native Image](#prepare-an-mvvm-application-for-native-image)
- [Choose what to test](#choose-what-to-test)
- [Write and run the tests](#write-and-run-the-tests)
- [Diagnose failures](#diagnose-failures)

## Why native tests are required

On the JVM, FXMLLoader can read a document, resolve a class named by a
string, construct it, inject an `@FXML` field and invoke an event handler.
NeitzelLib then resolves binding paths against JavaBean accessors, ViewModel
properties and JavaFX controls. The JVM can look up those members and load
resources on demand. AOT compilation determines what to include by analyzing
the program before it runs. Dynamic operations that the compiler cannot
resolve need reachability metadata that describes the types, members and
resources they may use. [GraalVM reachability metadata](https://www.graalvm.org/jdk25/reference-manual/native-image/metadata/)

An image can compile, start and display its first window while a later
action still fails. For example, an edit can reach a Bean setter for the
first time, loading a grid page can instantiate an FXML row, and changing
the language can look up an application catalog for the first time. Missing
registrations can appear as an exception, a failed lookup or a visible
fallback. The packaged FXML fixture demonstrates this with a build that
retains HEBI and ViewModel metadata but omits Designer binding metadata.
Its JVM path works and its strict native launch fails. [FXML fixture and omission control](../native-tests/fixtures/fxml-bindings-app/README.md#isolate-the-metadata-contribution)

A native Jupiter executable establishes that the selected tests and their
dependencies work in that test image. Its test classes, resources and
registrations can make additional code reachable. A separate process built
from the production application inputs establishes that the application
entry point works with the production classpath and packaged metadata. For
desktop delivery, that run also exercises the platform backend and shared
libraries. An ordinary `jpackage` app image bundles a JVM and has its own
packaging smoke test. [Native test infrastructure](../native-tests/README.md) · [JavaFX reference and ordinary launcher checks](../native-tests/fixtures/fx-reference-app/README.md#qualification)

## Prepare an MVVM application for Native Image

### 1. Select the target and pin the build inputs

Start with the JavaFX reference app's Maven configuration. In your
application's native profile, use a GraalVM JDK with `native-image`, a
supported C toolchain, and JavaFX and StaticFX artifacts for the target.
The qualified reference combines Linux ARM64, GraalVM CE 25.6.5.1
(JDK 25.0.5.1), Native Build Tools 1.1.20, OpenJFX 27.0.1
(`linux-aarch64`), StaticFX feature 1.2 and `jfx-static-libs:27.0.1-1`.
Use an exact match between the OpenJFX version and the StaticFX archive's
release prefix. The reference replaces the desktop build's transitive
OpenJFX artifacts with this matching set. Check the effective dependency
tree for a single JavaFX version and the intended platform artifacts.
[Reference POM](../native-tests/fixtures/fx-reference-app/pom.xml) · [Toolchain and host packages](../native-tests/fixtures/fx-reference-app/README.md#toolchain)

Configure Native Build Tools with the application main class and bind
`compile-no-fork` to `package` in the native profile. Use
`--exact-reachability-metadata` in `buildArgs`. Build from the application
output and normal packaged dependencies with production metadata. The
reference sends a separate runtime classpath to the builder and keeps the
desktop launcher's manifest `Class-Path` out of its native input JAR. Keep
any libraries emitted alongside the executable when staging the
distribution. Inspect its host dependencies with `ldd` on Linux.
[Native profile and compiler configuration](../native-tests/pom.xml) · [Native Build Tools Maven configuration](https://graalvm.github.io/native-build-tools/latest/maven-plugin.html)

The reference uses GTK 3, X11 and software Prism. Treat WebView, graphical
AWT and tray support, JDBC drivers, other backends and other target systems
as separate combinations. Select their actual modules and providers and run
their workflows on the target. The support matrix records which combinations
have passed and which are still open. [Native Image support matrix](../native-tests/support-matrix.md)

### 2. Generate metadata for both FXML and NeitzelLib bindings

Keep using the production `ViewLoader.loadWithDependencies(...)` and the
application's `ViewDependencies` for managed Views. The loader applies
NeitzelLib bindings after the standard FXML load. A plain JavaFX view that
uses only `FXMLLoader` needs the standard FXML registrations. A managed view
needs registrations for the additional runtime binding operations.
[MVVM architecture and loading order](../fx/docs/architecture.md#loading-order)

1. **Cover standard FXMLLoader operations.** Put
   `us.hebi.graalvm:reachability-annotations` on the compile classpath
   with provided scope and `us.hebi.graalvm:reachability-processor` on the
   annotation processor path. Keep the application's existing processors,
   including Lombok where used. Declare the application's FXML scopes with
   `@ReachableFxResources`, for example
   `@ReachableFxResources(value = "/example/views/*.fxml", condition = Object.class)`.
   With the reference processor version, `1.0.0-RC5`, pass
   `-Aproject=<artifactId>` and `-Areachability.outputFormat=1.2.0`.
   Inspect the generated `reachability-generated/<artifactId>` contribution
   under `META-INF/native-image/` for the FXML resource and the operations
   it uses, including private controller fields and handlers. A dependency
   with its own standard FXML operations should package its own
   contribution. [Fixture compiler configuration](../native-tests/fixtures/fxml-bindings-app/pom.xml) · [HEBI Reachability Annotations](https://github.com/HebiRobotics/reachability-annotations)
2. **Cover NeitzelLib's string-based bindings.** Bind the
   `de.neitzel.fxdesigner:designer-maven-plugin` goal `native-bindings` in
   the application module. It runs in `process-classes` and inspects
   compiled signatures, FXML and the effective runtime dependencies before
   writing `META-INF/native-image/<groupId>/<artifactId>-bindings/reachability-metadata.json`.
   Declare each View's Model in its FXML, immediately after the XML
   declaration, for example `<?neitzel-model example.Person?>`. Include
   the actual FXML documents and dependency JARs in the build. The goal can
   follow Component and Row FXML, includes, inherited Bean properties and
   typed collection getters. It derives registrations for declared
   binding targets, paths, commands and Computed methods and their
   observable dependencies where the types are visible to the generator.
   [Designer goal configuration](https://github.com/kneitzel/NeitzelFXDesigner/blob/f2da73b/docs/binding-discovery.md#build-time-metadata-for-a-native-image)

For erased or application-selected types, supply concrete types through the
goal's `resourceTypes` option. Use a classpath-relative FXML path and a JVM
binary class name. For example, if the application configures a DataGrid
named `peopleGrid` at runtime, identify the row type for its declared key
and columns:

```xml
<configuration>
    <resourceTypes>
        <resourceType>example/views/People.fxml#row.peopleGrid=external.PersonRow</resourceType>
    </resourceTypes>
</configuration>
```

Other selectors include `#model`, `#viewModel`, `#controller` for a
factory-supplied controller and `#control.<fx:id>` for an erased control
factory result. DataGrid supports declared Record accessors. NeitzelLib's
legacy Table uses Bean attributes. If an application factory inserts controls
that the FXML build cannot see, register the actual runtime endpoints,
including any properties inspected for Computed invalidation. An ordinary
typed Java call to a property accessor is visible to the compiler, but
looking up that same accessor by name still needs reflection metadata
where the lookup cannot be inferred. [Concrete type mappings](https://github.com/kneitzel/NeitzelFXDesigner/blob/f2da73b/docs/binding-discovery.md#build-time-metadata-for-a-native-image) · [External Bean and Record fixture](../native-tests/fixtures/fxml-bindings-app/README.md)

Use a clean native build in CI. If you also support incremental
`package`, use the fixture's refresh execution or equivalent build
wiring. An FXML-only edit must rerun the HEBI processor, which otherwise
can retain stale output when Maven sees no Java source changes.
[FXML-only rebuild configuration](../native-tests/fixtures/fxml-bindings-app/pom.xml)

### 3. Preserve ViewModel selection and dependency injection

- **Generated ViewModels.** If the application uses typed generated
  ViewModels, configure the Designer Model processor with
  `designer.models`, `designer.viewModels=true`,
  `designer.generatedPackage` and any `designer.viewModelDefaults`.
  Package the generated classes, registry, service declaration and
  `META-INF/native-image/neitzel-viewmodels/<generated-package>/reachability-metadata.json`.
  The generated accessors use the existing ViewModel properties. Runtime
  creation still selects a constructor and uses Bean accessors, including
  inherited ones. Supply metadata for additional runtime-selected
  ViewModels and custom reflective endpoints that the generators do not
  cover. Verify that a configured custom default is actually selected.
  [Generated ViewModel configuration and metadata](https://github.com/kneitzel/NeitzelFXDesigner/blob/f2da73b/docs/generated-viewmodels.md#native-image-metadata)
- **Named modules.** Keep the package access required by the actual
  reflective caller, such as opening controller packages to `javafx.fxml`
  and opening generated ViewModel packages to `fx` as shown in the
  Designer guide. Declare the generated `ViewModelRegistry` provider with
  `provides` on the module path. Classpath builds use
  `META-INF/services/de.neitzel.fx.view.ViewModelRegistry`. JPMS access
  declarations and Native Image registrations address distinct checks.
  [Registry and module setup](https://github.com/kneitzel/NeitzelFXDesigner/blob/f2da73b/docs/generated-viewmodels.md#runtime-registry-and-selection)
- **Neitzel DI.** Run `de.neitzel.injection.ComponentIndexGenerator` at
  `process-classes` in every contributing module. Pass the compiled output
  directory, component base package, group ID and artifact ID. Mark
  components explicitly with `@Singleton` or `@Named`. Package
  `META-INF/neitzel-injection/components` and the generated
  `<artifactId>-injection` metadata contribution. Bootstrap with
  `ApplicationContext.fromIndex(MyApplication.class.getClassLoader())`
  and pass it to `NeitzelViewDependencies` with the exact FXML Component
  classes, including row types. Check that the actual injected service,
  converter or Component is used. Apps with their own adapter keep their
  own construction and service registration. Direct constructor calls can
  make construction visible to the compiler. If you shade the application,
  preserve all component index entries, service providers and separate
  metadata contributions. [Indexed application configuration](../injection/README.md#use-a-component-index) · [Packaged Person Desk](../native-tests/fixtures/person-desk/README.md)

### 4. Register application resources and verify the assembled input

NeitzelLib JARs supply metadata for library-owned paths they qualify.
Register application-owned reflective access and resource lookups in
`src/main/resources/META-INF/native-image/<groupId>/<artifactId>/reachability-metadata.json`
or with an application processor. Use precise names and resource globs.
For example, the following registers the application's stylesheet and
the companion BSS lookup JavaFX may attempt, plus the locale variants
and fallback probes for a message family:

```json
{
  "resources": [
    { "glob": "example/views/application.css" },
    { "glob": "example/views/application.bss" },
    { "glob": "example/views/Messages*.properties" }
  ]
}
```

Ship the actual CSS, catalogs, icons and other content with their expected
classpath paths. Include supported JDK formatting locales, for example
`-H:IncludeLocales=en,de,de-CH`, where the application uses them. Check
services, optional providers and their transitive resources for features
such as JDBC, WebView and image decoding. A registration for an optional
lookup allows the application to observe the expected absence. Any
implementation you rely on must also be present in the native build inputs.
[FX localization and CSS](../fx/docs/i18n.md#localizing-a-native-image) · [JDBC metadata example](../native-tests/fixtures/jdbc-catalog/README.md#metadata-and-negative-control)

Use `jar tf target/<application>.jar` on the actual native build input.
Check the metadata contributions, service descriptors or DI index,
FXML, stylesheets and catalogs. Inspect the JSON for the actual declaring
classes, method signatures and resource paths. Include dependency JARs in
this inspection when they own an FXML include or a service provider.
Finish with a strict native run that exercises the registered paths.
[Example packaged JAR checks](../native-tests/fixtures/fxml-bindings-app/verify.sh)

## Choose what to test

Add a native test when a change introduces a runtime-selected type or
member, a resource family, provider, backend or native library, or when it
changes how the distribution reaches one. Fix native regressions with a
check that reaches the failing operation. Rerun the affected native
scenarios after changing FXML, generator configuration, packaging or the
GraalVM, OpenJFX, StaticFX and dependency versions. Extend an existing
workflow when it can exercise the new path with one more action.

| Application change | Test that earns its place in the native suite |
| --- | --- |
| First application window or a distinct lazy-loaded View | Start the packaged app, open the real View, invoke an FXML action, assert a visible result and close normally. Include a later dialog or Component when it introduces distinct types or resources. |
| New binding mechanism or concrete runtime type | Edit a value and assert the resulting Model value or persisted state. Change an observable value and assert the visible update for a two-way or view-directed binding. Cover the specific mechanism introduced, such as an inherited setter, nested read-only property, Computed callback, command, converter or a custom ViewModel default. |
| Repeat, Table or DataGrid configuration | Trigger row creation with representative data. Check visible row content and the declared key or column value. Add filtering, paging, grouping or restore to the scenario when it reaches additional application resources, a codec or a provider. |
| DI index, service or resource wiring | Open the screen or perform the action that calls the selected service, converter or provider. Check an observable effect. For catalogs and themes, switch to a shipped locale or theme and verify the applied text or style and any supported fallback. |
| Persistence or a target-specific integration | Exercise one workflow using the real selected provider and a temporary database, files or local service. For settings that survive restart, write them in one process and read them in a fresh process. For focus, keyboard, drag, tray or rendering behavior, exercise the relevant platform event and check its outcome. |

Keep the full matrix of business rules, validation inputs, converter cases
and pure Java algorithms in ordinary JVM unit tests. Use JVM JavaFX tests
such as [`@FxTest`](../README.md#fx-test) for detailed binding, lifecycle and
layout behavior. Strongly typed code such as a formatting calculation or an
ordinary getter needs no dedicated native case when it adds no native
boundary. Exercise mechanical accessors through the behavior that uses them.
Reuse an existing native workflow for repeated uses of the same
qualified path. A new View, row type or resource may still need coverage
when it adds a distinct dynamically resolved target. Library fixtures cover
the library's known combinations. Application tests cover the app's own
FXML, Models, services, resources and distribution. [Examples by feature](../native-tests/support-matrix.md)

## Write and run the tests

### Test the packaged JavaFX application from a separate process

Use Failsafe on the JVM or a script as the driver. Build the production
executable first and pass its absolute path to the driver. Launch the
staged distribution from an empty temporary working directory with
`-XX:MissingRegistrationReportingMode=Exit`, the runtime counterpart of
the exact metadata build. Use fresh application data, such as a temporary
config directory and seed data. Keep the normal production loader, DI,
resources and providers on that path. The external driver can carry test
dependencies without adding them to the compiled application.

On Linux X11, give each run a private display with `xvfb-run -a`.
Wait for the actual window or a readiness signal. Send input through
the window when focus, keys or gestures are part of the behavior. An
in-process fixture can use `Button.fire()` on the FX thread for an
FXML handler and binding contract. To test native input delivery, send
actual platform events as the reference keyboard driver does.
Apply UI changes on the JavaFX Application Thread and await asynchronous
query or state results with a deadline. Use a process timeout and clean up
windows, the display, test services and subprocesses. Propagate FX-thread
exceptions to the driver with the failing cause and a nonzero process exit.
[External keyboard test](../native-tests/distribution-it/src/test/java/de/neitzel/lib/nativecheck/PackagedFxAppIT.java) · [In-process binding fixture](../native-tests/fixtures/fxml-bindings-app/src/main/java/de/neitzel/lib/nativebindings/BindingContract.java)

For a Person Desk-style screen, seed the Model with `Ada`, open the
actual FXML and check that the editor shows that value. Trigger the FXML
action that changes it to `Bea`. Require both `Person.name == "Bea"` and
the computed label `Hello Bea`. If this screen introduces the age
converter, make one rejected edit that preserves the previous age and
one accepted edit that writes through. If it introduces a row factory,
add a row and wait for its text to appear. Finish by closing the View.
Use observable output, saved state or a success marker produced after
the assertions. Require the expected exit status and keep stdout and
stderr even on failure. [FXML binding contract and expected output](../native-tests/fixtures/fxml-bindings-app/README.md)

To run the reference keyboard test from the NeitzelLib root on the
qualified target with GraalVM selected and the host packages installed:

```sh
native_m2=$(mktemp -d)
xvfb-run -a ./mvnw -B -ntp -Dmaven.repo.local="$native_m2" \
  -pl fx-example -am -Dtest=DeskLoadsTest -Dsurefire.failIfNoSpecifiedTests=false clean install
./mvnw -B -ntp -Dmaven.repo.local="$native_m2" -f native-tests/pom.xml \
  -Pnative-fx -pl distribution-it -am clean verify
```

The second command drives a visible window, checks the exact response
`Submitted: North Star` and also verifies that a deliberate event
exception reaches Failsafe as a failed process. See the fixture guide for
the single-case selector, report paths and an independent executable
invocation. [JavaFX reference build and verification](../native-tests/fixtures/fx-reference-app/README.md#build-and-verify)

### Use native JUnit for focused contracts

Use native Jupiter when the behavior can be checked directly through a
public API and comparing the same assertions across JVM and Native Image
helps diagnose it. A headless contract using the actual JDBC driver,
persisted format or reflective API is a good candidate. The NeitzelLib
contract module enables the Native Build Tools Maven extension, aligns
the JUnit Jupiter engine, Platform launcher and reporting versions, and
uses `src/native-test/java` and
`src/native-test/resources`, runs the selected cases with Surefire,
then binds the Native Build Tools `test` goal to `integration-test` in
`-Pnative-tests`. The plugin builds and executes a native Jupiter runner
for the selected tests. Pass exact metadata in its `buildArgs` and Exit
mode in its `runtimeArgs`. Keep JUnit and test-runner metadata in the
contract module's test inputs. Apply any registration required by
production code to the corresponding production artifact.
[Contract POM](../native-tests/contracts/pom.xml) · [Native Build Tools testing support](https://graalvm.github.io/native-build-tools/latest/maven-plugin.html#testing-support)

Run the relevant packaged smoke tests in CI when a change can affect
native execution. Verify the staged release build on each supported
target before shipping. Keep the JVM and native reports distinct. Require
the expected named cases to execute and pass, including the native
subprocess exit. Publish
fresh XML and diagnostics for the revision being tested. Native Image
compilation and early startup failures can occur before any test XML
exists. The NeitzelLib `native-tests` and `native-fx` profiles run in
separate Maven invocations. Use the build log, native Jupiter XML,
Failsafe XML and captured process logs to identify which run failed.
[Native test reports and controls](../native-tests/README.md#reports-and-controls) · [CI implementation](../.github/workflows/native-tests.yml)

## Diagnose failures

| Symptom | First check |
| --- | --- |
| Compilation or linking fails | Verify the selected GraalVM, target architecture, exact JavaFX and StaticFX versions, platform classifiers and host development libraries. |
| The runtime reports a missing reflection registration | Follow the first missing type or member to its owner. Check the declaring class and signature, including inherited accessors, nonpublic FXML members and the actual constructor chosen from the Model type. |
| A resource is missing or fallback text appears | Compare the lookup path to the packaged JAR and its resource globs. Check locale variants, JDK locale data, relative includes, CSS and companion BSS paths. |
| A converter, controller or generated default is absent | Inspect the packed component index and service declaration, factory wiring, module access and generated metadata. Exercise the path that requests the concrete instance. |
| The process times out or has no result | Read child stderr and the FX-thread diagnostic first. Check the display/backend, readiness condition and awaited async result. When testing OS input, verify that the target window received it. |

Start from the failing scenario and compare its JVM behavior using the
same packaged application inputs where possible. Fix the owning FXML,
type mapping, processor configuration or narrow metadata contribution.
The GraalVM tracing agent can help identify lookups in a separate
diagnostic JVM run. Its output reflects the paths exercised in that run.
Validate the fix in a fresh strict build with the intended production
metadata and rerun the original action. If the test's sensitivity is
unclear, remove the suspect contribution in an isolated build and
verify that the expected action fails, then restore it and verify it
passes. [GraalVM tracing agent](https://www.graalvm.org/jdk25/reference-manual/native-image/metadata/AutomaticMetadataCollection/) · [FXML omission control](../native-tests/fixtures/fxml-bindings-app/README.md#isolate-the-metadata-contribution)
