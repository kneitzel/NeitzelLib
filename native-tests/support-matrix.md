# Native Image support matrix

The qualified combinations below use NeitzelLib **1.0.10 development JARs**
built from this checkout, using Maven Wrapper **3.9.11**. Build and install
the application dependencies into an isolated repository before building
a consumer. A shipped library version requires its own qualification.

The development work starts from [NeitzelLib `15cff6d`](https://github.com/kneitzel/NeitzelLib/commit/15cff6d905f2b2ba3dffd471ba605f86a8b43129)
and [Designer `22b175d`](https://github.com/kneitzel/NeitzelFXDesigner/commit/22b175de9597985568f893790e1ac4a0a2fbbb93).
The rows refer to the development builds used for each linked qualification.
Their recipes and fixture reports identify the specific inputs and checks.

## Toolchains

| Environment | Java and Native Image | JavaFX and StaticFX |
| --- | --- | --- |
| Linux ARM64 JVM | JDK 25.0.5.1, with Temurin for the independent JVM comparisons | OpenJFX 27.0.1.1 for the ordinary PersonDesk JAR and `jpackage` app image. OpenJFX 27.0.1 for the native fixtures' JVM comparisons. |
| Linux ARM64 AOT | Debian 13 ARM64, GraalVM CE 25.6.5.1 (JDK 25.0.5.1), GCC, Native Build Tools 1.1.20 | OpenJFX 27.0.1 with StaticFX feature 1.2 and `jfx-static-libs` 27.0.1-1 for FX rows. GTK 3 and X11 with Xvfb for window tests. |
| macOS ARM64 JVM | OpenJDK 25.0.5.1 | OpenJFX 27.0.1.1 for the bundled-JVM AppKit Quit test. OpenJFX 27.0.1 for the RDP graphics JVM comparison. |

Headless rows omit JavaFX and StaticFX. Only the JDBC rows use a database
driver, **H2 2.5.252**. Designer-assisted builds use Maven tools or the Model
processor from the [NeitzelFXDesigner repository](https://github.com/kneitzel/NeitzelFXDesigner)
at **0.1.2-SNAPSHOT**. The Designer build itself compiles its target tools
against the published NeitzelLib 1.0.8 baseline.

## Packaged application paths

**Strict AOT** denotes exact reachability checks and
`-XX:MissingRegistrationReportingMode=Exit` at runtime. The Quarkus row
states its narrower scope. Each linked recipe gives the build and runnable
command from the repository root or identifies the needed working directory.

| Function | Qualified runs | Check and observable result |
| --- | --- | --- |
| Generated ViewModels and FXML metadata | Linux ARM64 JVM and strict AOT, Designer 0.1.2-SNAPSHOT | The [FXML binding consumer](fixtures/fxml-bindings-app/README.md) runs `verify.sh` against generated Model, ViewModel and FXML contributions in packed JARs. It loads a separate Bean and Record JAR, changes a field through the UI and invokes a private FXML handler. The companion Designer's `native-tests/generated-viewmodels/check.sh` checks configured and explicit defaults, overload and inheritance in independent classpath and named-module processes. |
| Person Desk with Neitzel DI | Linux ARM64 JVM fixture and strict AOT, Designer 0.1.2-SNAPSHOT for FXML metadata | The [Person Desk DI consumer](fixtures/person-desk/README.md) runs `verify.sh` against the original packaged Desk. It uses the generated index and original FXML, then checks Model write-back, the Computed greeting, the injected age and street converters, and invalid input recovery. |
| Product DataGrid over JDBC | Linux ARM64 JVM and strict AOT, H2 2.5.252 | The [Product DataGrid consumer](fixtures/product-grid/README.md) passes the original `fx-example` JAR to `verify.sh`. Two independent starts save and restore state. The visible filter, sorting and rows agree with the memory source on page transitions and after stale results. |
| Minimal FX and ordinary PersonDesk launcher | Linux ARM64 JVM JAR, bundled JVM via `jpackage`, strict AOT reference app | [Reference app commands](fixtures/fx-reference-app/README.md#build-and-verify) drive a real X11 keyboard submission and capture an FX event failure in separate processes. The ordinary JAR and app image each open PersonDesk. |
| Local DataGrid | Linux ARM64 JVM and strict AOT, Designer 0.1.2-SNAPSHOT for FXML metadata | The [local DataGrid consumer](fixtures/local-grid/README.md) runs `verify.sh` with Bean and Record rows and no JDBC driver. Selection survives filtering and paging by stable key. Separate processes save then restore the setup. |
| FX resources, themes and docking | Linux ARM64 strict AOT, supported resource and UI cases also exercised by JVM tests on Linux and macOS ARM64 | The [FX resources consumer](fixtures/fx-resources/README.md) runs `verify.sh` for the packaged filter-editor FXML, CSS/themes, locale fallback and opening and restoring a floating dockable. |
| Headless JDBC catalog | Linux ARM64 JVM and strict AOT, H2 2.5.252 | The [H2 catalog consumer](fixtures/jdbc-catalog/README.md) runs `verify.sh` against the actual pool. Separate Jupiter contracts check result parity, timeout, cancellation and closure. |
| Saved HTML and WebP | Linux ARM64 strict AOT with JavaFX Web and Media | The [WebView and WebP consumer](fixtures/html-viewer/README.md) runs `verify.sh` on a local HTML page and an embedded image. It uses the packaged Web/Media shared libraries and the TwelveMonkeys reader. |
| Tray and Quit | Linux ARM64 JVM with real XEmbed tray, Linux ARM64 strict AOT with AWT headless, macOS ARM64 bundled JVM | The [desktop tray consumers](fixtures/desktop-tray/README.md) check window opening and cancel/accept Quit. The macOS run receives real AppKit Quit events. |

## Other library modules

| Function | Qualified runs | Check and observable result |
| --- | --- | --- |
| Portable Grid contracts and reference CLI | Linux ARM64 JVM, native Jupiter and strict AOT external process | The [native test guide](README.md#run-locally) uses `-Pnative-tests clean verify`. Failsafe checks an external consumer, and native Jupiter verifies the same query contracts as Surefire. |
| Configuration and Log4j | Linux ARM64 JVM and strict AOT | The [configuration consumer](fixtures/configuration-app/README.md) runs `check.py` from fresh working directories, reads working-directory and artifact-neighbor files and consumer-owned SQL and localized text, and confirms a real file appender and a diagnostic for a missing default. |
| Core desktop, ImageIO, JavaSound and JAXP | Linux ARM64 JVM and strict AOT for X11, headless PNG, WAV and default JAXP; macOS ARM64 JVM provider and AppKit/AX smoke | The [core desktop consumers](fixtures/core-desktop/README.md) run `check-foreground.py` and `check-providers.py`. The real X11 window and error callback are exercised alongside no-display and invalid-input cases. JavaSound verifies PCM decoding and the Linux no-mixer path. |
| Gson configuration and Grid Setup | Linux ARM64 JVM and strict AOT | The [Gson persistence consumer](fixtures/gson-persistence/README.md) runs `check.py` to cross-read output of both runtimes, retain the established JSON format, handle stale revisions and confirm real concurrent lock waits. Model metadata lives in the application JAR. |
| IMAPS and MIME | Linux ARM64 JVM and strict AOT, JavaMail 1.6.2 and Activation 1.1 | The [IMAPS consumer](fixtures/imap-mail/README.md) runs `check.py` against the local TLS server, checks certificate rejection and delivery, reads MIME text and attachment bytes, and verifies acknowledged logout. |
| JMAP and Stalwart | Linux ARM64 JVM and strict AOT | The [JMAP consumer](fixtures/jmap-http/README.md) runs `check.py` across local HTTP and HTTPS. It checks redirect and credential scope, TLS trust and hostname rejection, errors, blob bytes and an exchanged Stalwart Schema. |
| RDP authentication | Linux ARM64 JVM and strict AOT | The [RDP authentication consumer](fixtures/rdp-auth/README.md) runs `check.py` for TLS, NTLMv2 HYBRID/HYBRID_EX and real Kerberos tickets against an isolated MIT KDC. It verifies CredSSP through the first MCS byte. |
| RDP graphics | Linux ARM64 JVM and strict AOT, macOS ARM64 JVM | The [FX-RDP graphics consumer](fixtures/rdp-graphics/README.md) checks visible pixels, detach and socket closure in separate baseline and AVC420 builds. The optional profile uses JCodec 0.2.5. |
| Quarkus filters | Linux ARM64 JVM fast-JAR and native ELF with exact scope `de.neitzel` and Exit, Quarkus 3.40.1.2 | The [Quarkus consumer](fixtures/quarkus-filters/README.md) runs `check.py` to confirm discovered inbound and route filters, explicit outbound registration, and exclusion of sensitive log values. Global exact metadata fails in framework startup lookups. |
| FF1 and JCA | Linux ARM64 JVM and strict AOT | The [FF1 consumer](fixtures/ff1-provider/README.md) checks two NIST vectors in both directions and exercises AES key generation in each process. It compares tweak fingerprints across processes. The JDK providers supply the runtime randomness. |

## Metadata and reproduction

Build the application JAR and inspect `META-INF/native-image/` inside it
before requesting the executable. That directory keeps each contributor
separate.

| Contributor | Packaged location and a focused regression |
| --- | --- |
| Designer ViewModel processor | `neitzel-viewmodels/<generated-package>/reachability-metadata.json`, with the registry under `META-INF/services/`. Missing lookup metadata in the classpath or module-path contract fails when selecting the generated or explicitly configured constructor. |
| Designer Maven `native-bindings` goal | App-specific entries such as `de.neitzel.lib/person-desk-bindings/reachability-metadata.json`. The [FXML omission control](fixtures/fxml-bindings-app/README.md#isolate-the-metadata-contribution) leaves HEBI and ViewModel metadata present and diagnoses the missing controller or binding lookup. |
| HEBI reachability processor | `reachability-generated/<artifact>/reachability-metadata.json`. The [Product DataGrid omission control](fixtures/product-grid/README.md#negative-control) reaches the page renderer and reports the missing FXML row type. |
| Neitzel DI components | `de.neitzel.lib/fx-example-injection/reachability-metadata.json` alongside `META-INF/neitzel-injection/components`. The [Person Desk check](fixtures/person-desk/verify.sh) compares all index and reflection entries against the packed original. |
| App resources and H2 | Consumer-specific entries, including the versioned `fx-example-h2-2.5.252` contribution in the example JAR. The [H2 omission control](fixtures/jdbc-catalog/README.md#metadata-and-negative-control) exercises the missing optional JTS lookup without adding its implementation dependency. |

The [Native tests workflow](../.github/workflows/native-tests.yml) uses Linux
ARM64 (`ubuntu-24.04-arm`) and an isolated Maven repository. The local
qualifications above used Debian 13 ARM64. The workflow installs production JARs, drives
headless and JavaFX executables in separate processes, and runs the Product
DataGrid against H2. It also opens the ordinary PersonDesk JAR and bundled JVM
app image under Xvfb. Failsafe records named results and distinct stdout and
stderr for the successful FX submission and the intentional event failure.
Download the workflow's `native-tests-linux-arm64` artifact for test XML,
compiler logs, process output, checksums and runtime linkage. The other
fixture recipes above are separate qualification runs.

## Open combinations

- Linux ARM64 graphical AWT and the native X11 tray stop at the missing
  `sun/awt/SunToolkit` JNI registration. macOS Native Image tray and the
  controlled macOS focus-switch test are open. Hardware audio playback needs
  a separate run with a usable mixer.
- Live Windows RDP activation and domain authentication remain open.
  The native RDP graphics tests cover baseline and AVC420.
  AVC444 and AVC444v2 have JVM renderer evidence.
- Linux x86-64, other architectures, native Wayland UI and Windows/macOS
  AOT distribution require separate qualification. The Linux foreground
  detector's tested Wayland path is its Manual-mode fallback.
- JDBC drivers and H2 versions other than 2.5.252, other ImageIO/JavaSound/JAXP
  providers and Quarkus's globally exact build require their own checks.
  The [NeitzelFXDesigner repository](https://github.com/kneitzel/NeitzelFXDesigner)
  documents the distinct standalone host AOT prototype in its native support
  matrix.
