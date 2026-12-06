# Native test infrastructure

The [native support matrix](support-matrix.md) lists the tested application
and library paths, their toolchains and open targets.

The [native FXML bindings fixture](fixtures/fxml-bindings-app/README.md) qualifies
Designer-generated metadata together with HEBI FXML metadata and a separately
built Model JAR.

The [native Person Desk fixture](fixtures/person-desk/README.md) qualifies the
packaged application's component index and the injected FXML configuration.

The [native FX resources fixture](fixtures/fx-resources/README.md) qualifies
the packaged filter editor, localization and theme switching, and floating
dockable restoration.

The [native local DataGrid fixture](fixtures/local-grid/README.md) qualifies
JavaBean and Record bindings, interactive filtering and grouping, selection
by key, and restoring JSON setup state after a process restart.

The [native H2 product catalog](fixtures/jdbc-catalog/README.md) qualifies
the headless JDBC adapter, a separately packaged catalog with the ordinary
H2 pool, and seven JVM and native JUnit contracts.

The separate [`native-fx` profile](fixtures/fx-reference-app/README.md) builds a
JavaFX executable and verifies a keyboard submission on a private X11 display.

The opt-in reactor checks two independent entry points on Linux ARM64. Surefire
and GraalVM Native Build Tools run the same Jupiter DataGrid contract, then
Failsafe starts a separately packaged consumer from an empty working directory.
That consumer resolves the product DataGrid JAR as a normal Maven dependency.
JUnit and its reachability metadata belong to the contract module's test
classpath.

The [native Product DataGrid fixture](fixtures/product-grid/README.md) runs
the original product demo on H2 under Xvfb. It compares visible FXML rows
with the memory result and reloads a saved setup in a second process.

The [native saved HTML fixture](fixtures/html-viewer/README.md) checks WebView
rendering and ImageIO WebP discovery and decoding. Its matrix compares the
JavaFX modules and shared libraries with the minimal Person Desk build.

The [desktop tray fixture](fixtures/desktop-tray/README.md) checks the AWT
fallback, the X11 tray interaction, and macOS application Quit.

## Run locally

Use Linux ARM64, Python 3, a C toolchain with zlib headers, and GraalVM CE
25.6.5.1 (JDK 25.0.5.1). Set `JAVA_HOME` to GraalVM and put its `bin` on
`PATH`. The Maven wrapper uses Maven 3.9.11. The
[Native tests workflow](../.github/workflows/native-tests.yml) pins the download
and its SHA-256 and records the installed toolchain. On macOS, use an ARM64 Linux
container or VM for this qualification. The Maven profile defaults to two
native compiler threads and a 2200 MiB compiler heap. Override
`native.tests.parallelism` or `native.tests.heap` when needed.

From the NeitzelLib root, use a fresh Maven repository to package the product JAR
before running its consumers. The tests use the current 1.0.10 artifact by
default. When qualifying a different checkout version, pass
`-Dneitzellib.version=<version>` to the consumer build. CI reads that version
from the product POM.

```sh
native_m2=$(mktemp -d)
./mvnw -B -ntp -Dmaven.repo.local="$native_m2" -pl data-grid -am clean install

# JVM reference and ordinary fixture JARs
./mvnw -B -ntp -Dmaven.repo.local="$native_m2" -f native-tests/pom.xml clean verify

# One named JUnit class or method, then the whole native reactor
./mvnw -B -ntp -Dmaven.repo.local="$native_m2" -f native-tests/pom.xml \
  -Pnative-tests -pl contracts '-Dtest=GroupingContractTest#groupsRowsByCategory' clean verify
./mvnw -B -ntp -Dmaven.repo.local="$native_m2" -f native-tests/pom.xml \
  -Pnative-tests clean verify
```

For just the executable and Failsafe checks, pass `-pl distribution-it -am`
to the last invocation. This builds the application before the driver. To
select one Failsafe case, also pass
`'-Dit.test=PackagedAppIT#readsValueFromPackagedApp'`.

The distribution fixture has a normal command-line entry point. In a new
directory, run it again with the same strict runtime setting:

```sh
binary="$PWD/native-tests/fixtures/reference-app/target/app/reference-app"
sha256sum "$binary" "data-grid/target/data-grid-1.0.10.jar"
ldd "$binary"
work=$(mktemp -d)
(cd "$work" && "$binary" -XX:MissingRegistrationReportingMode=Exit)
rmdir "$work"
```

Expected stdout is `group=reference-app depth=1` and the exit status is zero.
`ldd` lists the host system libraries required by the specific build.

## Reports and controls

Download the `native-tests-linux-arm64` artifact from the workflow run. The job
captures Maven, toolchain and linkage logs, case XML and the application stdout
and stderr even when verification fails. A successful build also contributes the
binaries and the Jupiter selection IDs. Restore the executable permission
(`chmod +x`) before launching a program extracted from the workflow artifact.
Local outputs are under each module's
`target/` directory.

| Runtime | Report directory |
| --- | --- |
| JVM reference | `contracts/target/surefire-reports/` |
| Native Jupiter | `contracts/target/native-test-reports/` |
| Packaged application | `distribution-it/target/failsafe-reports/` |

The verifier checks named cases, file freshness and the XML run ID for each
requested runtime. It emits one `[native-test] PASS` record per required case.
A Surefire failure stops before native compilation. A native JUnit assertion
causes a failure in the GraalVM Maven goal. A compiler failure or early native
exit can occur before any native XML is written; use the build log to see which
phase failed. Failsafe preserves process failures and assertion diagnostics in
its own reports and `distribution-it/target/process-logs/`.

Run each negative control as a fresh build. The following shell helper uses the
same Maven entry point and local Maven repository:

```sh
native_verify() {
  ./mvnw -B -ntp -Dmaven.repo.local="$native_m2" -f native-tests/pom.xml \
    -Pnative-tests "$@" clean verify
}

native_verify -pl contracts '-Dtest=GroupingContractTest#preservesExpectedRuntimeValue' \
  -Dnative.tests.mode=native-assertion
native_verify -pl contracts -Dnative.test.resource.exclude=contract-mode.txt
native_verify -pl contracts -Dtest=NoSuchCase
native_verify -pl contracts -Dnative.tests.mode=skipped
native_verify -pl contracts -DskipNativeTests=true
native_verify -pl distribution-it -am -Dnative.app.resource.exclude=fixture-value.txt
```

Each command above must exit unsuccessfully. The first runs one green JVM case,
then produces a named assertion in the Native Image. The second reports the
missing test-only resource. The third rejects an empty selection. The fourth
rejects skipped required cases despite JUnit's successful exit. The fifth
rejects missing native XML. The final control rebuilds the executable without
its resource so Failsafe observes exit 2 and
`Missing packaged resource fixture-value.txt`. A normal distribution run also
checks timeout handling and termination of a shell and its child process.

After a complete green run, the following control simulates a previous green
native XML still on disk, without changing your reports:

```sh
report_copy=$(mktemp -d)
report_source=native-tests/contracts/target
cp -pR "$report_source/surefire-reports" "$report_source/native-test-reports" \
  "$report_source/native-test-run.txt" "$report_copy/"
old_run=$(cat "$report_copy/native-test-run.txt")
printf '%s\n' next-run > "$report_copy/native-test-run.txt"
touch "$report_copy"/surefire-reports/TEST-*.xml
sed -i "s/$old_run/next-run/g" "$report_copy"/surefire-reports/TEST-*.xml
python3 native-tests/check-reports.py verify "$report_copy" contracts next-run '*'
```

The check reports stale native XML and exits unsuccessfully. Refreshing its
timestamp still leaves a mismatched XML run ID.

## Add a native contract

Start with the public behavior and a named assertion. Put suite sources and
test-only metadata under `src/native-test/`. App resources and metadata belong
to the fixture or its runtime dependencies. Add required cases to
`check-reports.py` so Maven can distinguish a passing run from a filtered-out
or skipped case.

For a native regression, record the expected output, the selected case, the
command and the first native failure, including whether the JVM passes. Change
the responsible artifact, rebuild its JAR and rerun the same case in a fresh
image. Then run its full suite. For an already-working path, record the passing
baseline and exercise a negative fixture to establish what the check detects.

## Qualification record

The controls ran on Linux ARM64 with the toolchain above on 5 December 2026.
The packaged DataGrid build ran 33 JVM tests
without failures, errors or skips.

- `GroupingContractTest#preservesExpectedRuntimeValue` reads the typed
  category key through `GroupPath.segments()`. Both runners expect
  `Text[value=reference]`. Run 20261205T210841.829Z passed on the JVM and
  failed the named native assertion with `Text[value=broken]`. Omitting
  `-Dnative.tests.mode=native-assertion` restored the fixture input. The
  same selected case passed in both runtimes after a fresh image build in
  run 20261205T211200.949Z.
- `PackagedAppIT#readsValueFromPackagedApp` expects the reference result
  and exit zero. The build with `fixture-value.txt` excluded exited 2 with
  the missing resource on stderr. A clean rebuild with the resource in
  place passed both Failsafe cases in run 20261205T211002.910Z. An independent
  start of its binary from an empty directory reported the same result.
  The binary SHA-256 was
  `57b2aaf95e339cfaffbac68f4f00ff3a9e5d4cab88c5fcb1130540daf7bc381b`.
  It linked `libz.so.1`, `libc.so.6` and `ld-linux-aarch64.so.1`.
- The Failsafe-only selection passed as the sole required case in run
  20261205T211413.088Z. A no-clean build with `-DskipNativeBuild=true`
  rejected the prior application binary. A native replay that skipped
  the required Jupiter case had no JUnit failures and was rejected by
  the report check. Retaining an earlier green report was rejected for
  its age, and refreshing its timestamp still failed the run ID check.
- The unfiltered run 20261205T211601.061Z passed two Surefire tests, two
  native Jupiter tests and both Failsafe tests. Maven started the packaged
  consumer only after the native contract suite passed.

## Configuration and Log4j

The [configuration fixture](fixtures/configuration-app/README.md) runs
packaged `core` and `log4j` from new working directories. It covers the
JVM and Linux ARM64 Native Image, including artifact neighbors, consumer
resources, a real file appender, and a build without the consumer's default
Log4j resource.

## Core desktop providers

The [core desktop fixture](fixtures/core-desktop/README.md) runs the public
foreground detector on a disposable X11 screen and checks ImageIO,
JavaSound and JAXP in separate processes. The fixture records which
libraries the detector loads and keeps real audio output opt-in.

## Gson persistence

The [Gson persistence fixture](fixtures/gson-persistence/README.md) compares
actual configuration and Grid Setup files from fresh JVM and Native Image
processes. It also checks legacy data, codec registration, damaged input,
and competing writers. Its missing-metadata build isolates the application
settings model from the explicit Grid Setup codec.

## IMAPS and MIME

The [IMAPS fixture](fixtures/imap-mail/README.md) runs `ImapAccountMonitor`
against a loopback GreenMail server from separate JVM and Native Image
processes. It checks explicit TLS trust and rejection, delivery to an open
inbox, MIME decoding and acknowledged logout.

## JMAP and Stalwart HTTP

The [JMAP HTTP fixture](fixtures/jmap-http/README.md) runs separate JVM and
Native Image consumers against loopback HTTP and HTTPS. It checks redirect
credentials, JMAP errors, blob transfers, certificate validation and registry
projections driven by an exchanged Stalwart schema.

## RDP authentication and graphics

The [loopback authentication probe](fixtures/rdp-auth/README.md) compares TLS,
NTLMv2 and local MIT Kerberos CredSSP on Java 25 and in a strict Native Image.
The separate [RDP graphics probe](fixtures/rdp-graphics/README.md) verifies
visible JavaFX pixels and public session cancellation with baseline graphics
and the opt-in AVC420 decoder. The two configurations have separate builds.

## Quarkus filters

The [Quarkus consumer](fixtures/quarkus-filters/README.md) runs separate JVM
and native packages against real loopback requests. It verifies automatic
Jandex discovery for REST and Vert.x filters, named REST Client registration
and exclusion of HTTP query strings and header values from the filter logs.

## FF1 encryption

The [FF1 provider fixture](fixtures/ff1-provider/README.md) runs published NIST
vectors in both directions and checks fresh AES keys and tweaks in independent
JVM and strict native processes. Its consumer has no JavaFX or JDBC dependency.
