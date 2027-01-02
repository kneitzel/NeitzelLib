# NeitzelLib Maven Project

[Product specification](docs/SPECIFICATION.md) · [Verification](docs/VERIFICATION.md) · [Handbooks](docs/README.md)

[Product handbook for all 18 modules](docs/README.md) · [Integration recipes](docs/integration.md) · [Build, verification and recovery](docs/operations.md)

## A Java Utilities Library

This repository is **not** a production-ready library, but rather a personal collection of small helpers, utilities, and
ideas that I find useful or interesting as a Java developer.

It serves primarily as a **knowledge base** and **inspiration pool** for my own development work. You're welcome to
explore, copy, modify, or improve whatever you find helpful.

> ⚠️ Use at your own discretion — no guarantees of stability, backwards compatibility, or completeness.

---

## License

This project is licensed under the [MIT License](LICENSE.md). Earlier versions were published under the Unlicense.

---

## Note on Content

The content of this repository — including source code, documentation, and examples — was partially created with the
assistance of ChatGPT (an AI model by OpenAI). The generated content has been reviewed, edited, and integrated into the
overall context by me.

Responsibility for all content lies entirely with me. Any generated content is subject
to [OpenAI’s Terms of Use](https://openai.com/policies/terms-of-use) and is — where possible — either in the public
domain or usable under a license compatible with this project's license.

## Components

Use the [module index](docs/README.md#module-index) to find the functional rules, implementation entry points, test assertions and operational limits of each artifact.

### core

Core utilities, including [foreground desktop observations](docs/modules/core/foreground-detection.md)
using JNA for optional native desktop integration, and [native application configuration folders](docs/modules/core/application-directories.md). Use [ImageScaler.fitOpaque](docs/modules/core/image-fitting.md) to fit images within bounds and composite transparent pixels onto a background.
See the configuration guide for path precedence, charset detection, typed
properties and consumer-owned SQL and translation resources. [Configuration files
and application resources](docs/modules/core/configuration.md)

`ArgumentProvider.next()` throws `NoSuchElementException` when exhausted.
Callers that previously used a null return as an end marker should use
`hasNext()` before advancing. A null array element is a value.
`peek()` leaves the cursor in place and returns null at the end.

```java
while (provider.hasNext()) {
    String argument = provider.next();
    // Process the argument.
}
```

For debug file names, use `FileUtils.formatDebugFileTimestamp(instant)` for UTC
or `FileUtils.formatDebugFileTimestamp(instant, zone)` for a specific zone.
Both methods are thread-safe and return timestamps in
`yyyy-MM-dd_HH_mm_ss_SSS` format with locale-independent digits.
`DEBUG_FILE_TIMESTAMP_FORMAT` is deprecated.

### encryption

Some encryption classes that use format-preserving-encryption.

`FF1Encryption.encrypt` and `decrypt` throw `IllegalArgumentException`
when the input contains a character outside the configured alphabet. Both
return `null` for null input. With `ignoreToShortStrings` enabled, inputs
shorter than the configured minimum pass through unchanged before alphabet
validation.

**Important** This is not for production use! Please use secure encryption in production!

### data-grid

Toolkit-independent filter, query/result and setup contracts for DataGrid. See [data-grid/README.md](docs/modules/data-grid/usage.md).

### data-grid-jdbc

Optional mapped JDBC DataGrid source, initially qualified with H2. See [data-grid-jdbc/README.md](docs/modules/data-grid-jdbc/usage.md).

### fx

JavaFX docking, saved HTML/SingleFile viewing, standalone bars and optional MVVM bindings from FXML views to ordinary Java models. Docking works with plain JavaFX and standard FXMLLoader without initializing MVVM. See [fx/README.md](docs/modules/fx/usage.md) and the [docking guide](docs/modules/fx/docking.md).

### chess and chessfx

[MIT notice for chess and chessfx (1.0.11 release and affected snapshots)](chess/NOTICE-1.0.11.md)

The [chess module](chess/README.md) provides the Java domain types for standard
chess. The [chessfx module](chessfx/README.md) provides the JavaFX integration.

### rdp and fx-rdp

[RDP sessions](docs/modules/rdp/usage.md) provide NLA authentication, bitmap output and
keyboard and mouse input in Java. The opt-in [FX desktop view](docs/modules/fx-rdp/usage.md)
displays and controls a session. The [desktop example](docs/modules/fx-example/usage.md#remote-desktop-example)
ships a separate launcher in the application image.

The optional [`rdp-h264` adapter](docs/modules/rdp-h264/usage.md) adds pure Java H.264 decoding
for AVC420, AVC444 and AVC444v2 graphics.

### fx-test

JavaFX fixtures for JUnit Jupiter. Add `de.neitzel.lib:fx-test` at the same version as `fx` with Maven scope `test`. Annotate the class with `@FxTest` and accept an `FxFixture` parameter in each test. Use `fx.run` for actions, `fx.call` for values and `fx.await("dialog closed", () -> !dialog.isShowing())` to wait from the test thread. `fx.loadWithDependencies(fxml, model, dependencies)` uses the production ViewLoader and a fresh ViewModelContext per test.

The extension keeps JavaFX running between tests, isolates the class with JUnit's `@Isolated`, hides windows opened by each test, closes its view context and reports unhandled FX callbacks at teardown. Complete background work before the test ends. Select the backend in the test JVM before toolkit startup, for example `-Dglass.platform=Headless`.

### fx-injection

Optional adapter since FX 1.0.7 for applications using Neitzel's `ApplicationContext`.
It brings in `fx` and `injection`. See [adapter setup and migration](docs/modules/fx-injection/usage.md).

### injection

Standalone package scanner and type-based container. See [injection/README.md](docs/modules/injection/usage.md).

### fx-example

Person Desk shows how to use FX with `fx-injection`. Build the PersonDesk app image with its bundled JVM in `fx-example/target/app/` with `./mvnw -pl fx-example -am package`. See [the PersonDesk build instructions](docs/modules/fx-example/usage.md).

### gson

Gson configuration and type adapters, plus JSON storage for versioned DataGrid setups. See the [Gson guide](docs/modules/gson/usage.md).

### log4j

[Configuration helpers](docs/modules/log4j/usage.md) for legacy Log4j 1 applications.

### net

JMAP clients for Core, Mail, Submission, Sieve, Contacts, Quota and sharing. Stalwart-specific adapters expose directory administration, queue and telemetry. IMAP account monitoring and new-message events use JavaMail. [Network module guide](docs/modules/net/usage.md) · [Stalwart administration guide](docs/modules/net/stalwart.md)

### quarkus

[Request filters and route logging](docs/modules/quarkus/usage.md) for Quarkus applications.

## Start a JavaFX project

The [complete quick start](docs/modules/fx/quick-start.md) includes local installation, a standalone Maven POM, Java classes, FXML and launch commands. Continue with [MVVM and runtime architecture](docs/modules/fx/architecture.md), the [FXML reference](docs/modules/fx/usage.md), and the [person desk walkthrough](docs/modules/fx-example/usage.md). The [injection guide](docs/modules/injection/usage.md) also covers use without JavaFX.

Build with Java 25. Maven wrapper version is 3.9.11; the project requires Maven 3.9.11 or later. Surefire fails the build if tests fail.

## Archived Native Image tests

GraalVM Native Image qualification ended on 2026-12-10. The
[test suites and support matrix](https://github.com/kneitzel/NeitzelLib/blob/f233ee45cbff94f9420cfbef21bff99950f55155/native-tests/support-matrix.md)
are recorded at the `native-image-test` tag.

## CI and publishing

The [development workflow](.github/workflows/maven.yml) verifies pull
requests and main with JDK 25. For the current snapshot on main it stages
the entire Maven reactor in a temporary file repository. It checks all
coordinates, POMs, attachments, metadata, checksum files and the chess
license texts. The staging build skips installation into the Maven
dependency cache. CI uses a disposable Maven repository for staging and
discards it with the output after inspection. For a private
local review, run `bash .github/scripts/stage-reactor.sh NEW_DIRECTORY`
outside CI with a clean Maven configuration and no publishing credentials.
Choose a new private directory outside the checkout. Use Python 3.11 or
newer for the checks and JDK 25 with matching JMODs for PersonDesk.
Preserve the staged files for the reviewed inventory. A rebuild produces
a separate candidate.
The staging check uses no Maven deployment token. Publishing is a separate, owner-approved step
subject to the [rights and transfer checks](RIGHTS.md).

The [OpenJML workflow](.github/workflows/openjml.yml) runs the primitive array
and paging source proofs on Linux. See [running and reading the separate
check](docs/operations.md#run-the-openjml-source-checks).

Existing [Gitea packages](https://gitea.neitzel.de/konrad/-/packages?type=maven)
remain unchanged. To consume a previously published snapshot, enable
`<snapshots>` and select the corresponding `-SNAPSHOT` version.

### Tagged builds

The [tag workflow](.github/workflows/release.yml) validates the approved
annotated tag, main ancestry and Maven versions. It builds PersonDesk for
macOS ARM64, Linux x64 and Windows x64. Manual previews and tag builds compute
archive hashes on the runner. They do not upload workflow artifacts.
The tag job and the standalone release script perform no direct uploads. Public tags
also expose source archives, so withhold tags until explicitly cleared.
Before publication, check existing coordinates and upload only the exact
approved bytes. Verify all checksums after transfer.

For source repositories hosted on Gitea, see the [Gitea Actions example](docs/gitea-actions.md).

## Changes in 1.0.7

- Use `fx` and `fx-test` with an application-supplied `ViewDependencies` adapter.
- Add `fx-injection` to keep using Neitzel's `ApplicationContext` from the new loaders. See [migration](docs/modules/fx-injection/usage.md#migrate-an-existing-fx-application).

## Changes in 1.0.6

- Load managed FXML Components independently and bind read-only observables, HTML and replaceable suggestion lists toward the view.
- Use the new `fx-test` module for JavaFX and managed FXML tests with JUnit Jupiter.
- Use literal DataGrid group-label keys in FXML, including file types and paths with spaces.

## Changes in 1.0.5

- Show or hide DataGrid columns from the header checklist or context menu while retaining column order and widths.
- Observe column visibility changes from applications that store their own view preferences.
- Use reusable action icons with tooltips and accessible names in JavaFX controls.

## Changes in 1.0.2

- Display saved HTML and SingleFile archives offline with [HtmlViewer](docs/modules/fx/html-viewer.md). Each viewer can grant external image access for its current document.
- Configure single, multiple or disabled [DataGrid row selection](docs/modules/fx/data-grid.md). Applications can track selected keys across pages and access the selected rows on the current page.
- Offer prefix suggestions with `AutoCompleteTextField`, removable tags with `TagChip`, and dismissible toolbars with `ToolBarPane`. See the [FXML control reference](docs/modules/fx/fxml-controls.md).
- Give each window a [platform menu bar](docs/modules/fx/bars.md#window-menus), including floating docking windows. Use [message catalogs](docs/modules/fx/i18n.md) to translate FXML and Java controls and offer a language menu.

## Use a release from Maven

To use release `1.0.13`, add the Gitea Maven package registry to the consuming project's POM and use the release
version for the module you need:

```xml
<repositories>
    <repository>
        <id>gitea-neitzellib</id>
        <url>https://gitea.neitzel.de/api/packages/konrad/maven</url>
        <snapshots><enabled>false</enabled></snapshots>
    </repository>
</repositories>
<dependencies>
    <dependency>
        <groupId>de.neitzel.lib</groupId>
        <artifactId>fx</artifactId>
        <version>1.0.13</version>
    </dependency>
</dependencies>
```

The POM and transitive NeitzelLib modules resolve from the same registry.
See the [GitHub releases](https://github.com/kneitzel/NeitzelLib/releases)
for the source tags and release notes.

## Java source conventions

Use focused Lombok annotations for mechanical accessors, constructors and logging;
see [the contributor instructions](AGENTS.md). The parent already configures
Lombok 1.18.48 as a provided dependency and an explicit annotation processor.
It is not required at runtime. Each checkout has a `lombok.config` boundary so
workstation-level settings cannot silently change generated APIs.

Keep behavior-bearing methods and JavaFX property operations explicit. Records
remain records, and identity-based Models do not acquire generated equality.
The [Person desk example](docs/modules/fx-example/usage.md) demonstrates Lombok JavaBeans
and constructor injection while retaining ordinary JavaBean APIs.

API documentation runs Lombok's [delombok](https://projectlombok.org/features/delombok)
step at `process-classes` and reads `target/delombok`, including generated methods.
The plugin uses the same `${lombok.version}` as compilation; its output is not
added to the compiler source roots. Run `verify` (or at least `process-classes`)
before invoking standalone Javadoc/site reporting.

### Source archive tools

The startup scripts and wrapper JAR match [Apache Maven Wrapper 3.2.0](https://github.com/apache/maven-wrapper/tree/maven-wrapper-3.2.0).
The project selects Maven 3.9.11. Keep the [Apache 2.0 license](.mvn/wrapper/LICENSE.txt),
[notices](.mvn/wrapper/NOTICE.txt), original script headers and the JAR's
own notices with them. Maven and local build caches are separate.
