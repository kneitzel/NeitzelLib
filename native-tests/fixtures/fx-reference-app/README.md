# JavaFX Native Image reference

This Maven example consumes a packaged NeitzelLib `fx` JAR. Its FXML window
accepts a tag and echoes the value through `TagChip` when Enter is pressed.
The native profile targets Linux ARM64 with the GTK X11 backend and software
Prism. The [PersonDesk application image](../../../fx-example/README.md#build-and-run)
uses its own normal Maven build and bundled JVM.

## Toolchain

| Component | Configuration |
| --- | --- |
| Platform | Linux ARM64 (`aarch64`), GTK 3, X11 |
| Compiler | GraalVM Community 25.6.5.1 (JDK 25.0.5.1), GCC |
| Maven | Wrapper 3.9.11 and Native Build Tools 1.1.20 |
| OpenJFX | 27.0.1, Linux AArch64 `base`, `graphics`, `controls` and `fxml` |
| StaticFX | Feature 1.2 and `jfx-static-libs:27.0.1-1` |
| NeitzelLib | Built JAR from the current checkout, default 1.0.10 |

Install the matching GraalVM, set `JAVA_HOME` to it and add its `bin` to
`PATH`. Maven selects that JDK as the Native Image toolchain. The
[CI workflow](../../../.github/workflows/native-tests.yml) pins
the GraalVM download and verifies its checksum. On Debian or Ubuntu, install
the compiler, GTK/OpenGL headers, a font and the test display tools:

```sh
sudo apt-get install --no-install-recommends \
  build-essential zlib1g-dev libgl1-mesa-dev libgtk-3-dev libxtst-dev \
  file fonts-dejavu-core python3 xauth xdotool xvfb
```

The executable dynamically links the host's Linux loader and C/C++ runtime,
zlib, X11/Xtst, OpenGL, GTK/GDK, GLib/GIO, Cairo, FreeType, Pango and
GDK-Pixbuf. Check the concrete dependency list on the target with `ldd`.
Xvfb, xauth and xdotool are used by the automated check. The real application
can start in an existing X11 session.

## Build and verify

Run from the NeitzelLib root. The isolated native reactor receives separately
installed production JARs. The focused ordinary build runs `DeskLoadsTest`,
produces the desktop JAR and packages PersonDesk with `jpackage`.

```sh
native_m2=$(mktemp -d)
xvfb-run -a ./mvnw -B -ntp -Dmaven.repo.local="$native_m2" \
  -pl fx-example -am -Dtest=DeskLoadsTest -Dsurefire.failIfNoSpecifiedTests=false clean install
./mvnw -B -ntp -Dmaven.repo.local="$native_m2" -f native-tests/pom.xml \
  -Pnative-fx -pl distribution-it -am clean verify
```

Run `-Pnative-tests` and `-Pnative-fx` in separate Maven invocations. Each
invocation selects its own required Failsafe cases and report directory.

For a different checkout version, add `-Dneitzellib.version=<version>` to
the native reactor command. The normal desktop build resolves OpenJFX 27.0.1.1
through the library parent. The native consumer excludes those transitive
OpenJFX artifacts and selects the 27.0.1 Linux artifacts explicitly. Maven
passes a separate dependency classpath to `native-image`, and the fixture
JAR has no desktop manifest `Class-Path`. StaticFX requires the archive
release prefix to match the exact OpenJFX version.

This deliberate mismatch fails in the Maven `validate` phase with a message
naming both versions. CI checks the message and then runs the matching build.

```sh
./mvnw -B -ntp -Dmaven.repo.local="$native_m2" -f native-tests/pom.xml \
  -Pnative-fx -pl fixtures/fx-reference-app -Djavafx.version=27.0.1.1 validate
```

The image is built with `--exact-reachability-metadata`. Failsafe runs it from
a clean directory with `-XX:MissingRegistrationReportingMode=Exit`, opens a
private Xvfb display, finds the visible window, types `North Star` in the input
and presses Enter. It requires exit 0 and the exact output `Submitted: North
Star`. `-Dit.test=PackagedFxAppIT#submitsTextInPackagedFxWindow` selects this
case. The same executable opens a second window with `--fail-submission`.
A real Enter action throws on the JavaFX Application Thread. The fixture
reports the error on stderr and exits with status 2. Failsafe requires both
the diagnostic and the exit, with an empty stdout. Select this control with
`-Dit.test=PackagedFxAppIT#reportsJavaFxEventFailure`.
The XML, execution marker and the separate subprocess logs are in
`native-tests/distribution-it/target/fx/`. CI uploads these with the executable,
its SHA-256 and linkage, the version-control log, and both ordinary launcher
smoke tests in the `native-tests-linux-arm64` artifact.

For an independent run in an empty directory on the same platform:

```sh
root=$PWD
binary="$root/native-tests/fixtures/fx-reference-app/target/app/fx-reference-app"
sha256sum "$binary"
ldd "$binary"
(
  set -e
  work=$(mktemp -d)
  trap 'rmdir "$work"' EXIT
  cd "$work"
  response=$(sh "$root/native-tests/run-with-xvfb.sh" python3 "$root/native-tests/drive-fx-window.py" \
    --title 'NeitzelLib Native FX' --submit 'North Star' -- \
    "$binary" -XX:MissingRegistrationReportingMode=Exit -Dprism.order=sw)
  test "$response" = 'Submitted: North Star'
  printf '%s\n' "$response"
)
```

## Use the example as a template

Use the [fixture POM](pom.xml) for the application dependencies and main
class. The [native-test parent](../../pom.xml) supplies the exact version
check, compiler toolchain and Native Build Tools execution. The fixture's
[reachability metadata](src/main/resources/META-INF/native-image/de.neitzel.lib/fx-reference-app/reachability-metadata.json)
covers the application's JavaFX launcher, FXML types and packaged resources.
The packaged FX JAR registers `tag-chip.css` and JavaFX’s optional
`tag-chip.bss` lookup.
Place your own metadata beside your app's resources and adapt it to the
actual types and resource paths. Run a focused external check against your
new executable after changing dependencies, metadata or FXML. This example
qualifies the described GTK/X11 path on Linux ARM64. WebView, JDBC, other
backends and other target systems require their own qualification. Keep any
libraries emitted under `target/app/` alongside the executable when copying
the distribution.

## Qualification

Debian 13 ARM64 ran `PackagedFxAppIT#submitsTextInPackagedFxWindow` with
execution ID `20261205T213329.976Z`. Failsafe recorded one passing test.
The packaged process opened the X11 window and reported `Submitted: North
Star` after typing and pressing Enter. Before registration of the optional
`tag-chip.bss` lookup, the same interaction stopped in the strict image at
`MissingResourceRegistrationError` before the window appeared.

A second Debian 13 ARM64 environment ran a copy of the complete application
directory and reproduced the same submission. The executable's SHA-256 was
`febe900e6a2e84018112723a7e470ae083f4d8e768fb549d8f02cfbc0742f466`.

The normal PersonDesk build ran nine `DeskLoadsTest` cases. The desktop JAR
and the bundled JVM launcher each opened the PersonDesk window in a separate
Xvfb session. These checks used JDK 25.0.5.1 and the desktop OpenJFX 27.0.1.1.

Debian 13 ARM64 reran both Failsafe cases in `20261206T032818.216Z`.
The original JVM fixture let the deliberate event exception print while the
window stayed alive until the driver timed out. With the handler installed,
the native Failsafe run and an independent Temurin 25.0.5.1 JVM run both
captured the FX-thread diagnostic and exit 2. A normal window independently
returned `Submitted: North Star` in each runtime. The rebuilt native
executable SHA-256 was
`9db3d21e082e175da5fe9f2e97fca00af2eb12bb7444ce957dae2f5d7e6470d7`.
