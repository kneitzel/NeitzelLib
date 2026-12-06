# Packaged core desktop checks

The [foreground contract](../../../core/docs/foreground-detection.md) uses JNA
5.19.1 from the packaged `core` artifact. The tests launch the public
`ForegroundDetector` in a separate process. They also build each JDK-provider
probe separately so a playback failure leaves the image and XML results intact.

## Build and run

Use JDK 25, Maven Wrapper 3.9.11 and Python 3. Install `core` into an isolated
Maven repository and build the fixture from the repository root:

```sh
repo=$(mktemp -d)
fixture=native-tests/fixtures/core-desktop
./mvnw -B -ntp -Dmaven.repo.local="$repo" -pl core -am install
./mvnw -B -ntp -Dmaven.repo.local="$repo" -f native-tests/pom.xml \
  -Pcore-desktop-fixture -pl fixtures/core-desktop package
```

For the Linux foreground check, use a C compiler, X11 development headers and
library, Xvfb and xauth. Run the tests on a disposable Xvfb screen:

```sh
xvfb-run -a python3 "$fixture/check-foreground.py" --java-home "$JAVA_HOME"
```

A small C client maps two actual windows, sets X input focus, and publishes
the relevant EWMH properties. This exercises the detector's X11 protocol calls
without installing a full window manager. One run keeps a destroyed window's
ID in the client list, so an Xlib request raises BadWindow and invokes the
detector's error callback. Other cases omit DISPLAY, advertise Wayland, or
make a process-local libX11 stub without usable X11 symbols. No system libraries
are replaced. The process mapping checks require libX11 and the JNA bridge
in the real X11 cases and verify that unsupported sessions load neither.

On macOS, use a graphical session that permits app activation and the Swift
compiler from Xcode. The command builds and starts a disposable AppKit bundle
through LaunchServices:

```sh
python3 "$fixture/check-foreground.py" --java-home "$JAVA_HOME"
```

It waits for the test window to become key and its app to become frontmost.
The detector checks the bundle and inventory. The test records the fallback
when Accessibility is unavailable and checks the test title if window access
is already granted. It never prompts for or changes Accessibility settings.

For Linux ARM64 Native Image, run Maven with GraalVM CE 25.6.5.1 as
`JAVA_HOME` and `GRAALVM_HOME`. Append the native profile and run the moved binary:

```sh
./mvnw -B -ntp -Dmaven.repo.local="$repo" -f native-tests/pom.xml \
  -Pcore-desktop-fixture,native-tests -pl fixtures/core-desktop package
xvfb-run -a python3 "$fixture/check-foreground.py" --native
```

The foreground check saves JNA's extracted-resource and library-loading
diagnostics and the matching Linux process mappings. The native driver
copies the full output directory, including any runtime sidecar libraries,
and uses `-XX:MissingRegistrationReportingMode=Exit`.

## JDK provider cases

```sh
for check in image xml wave; do
  python3 "$fixture/check-providers.py" --java-home "$JAVA_HOME" "$check" || exit
done
```

The driver generates the external PNG, PCM WAV and XML inputs independently
of Java. It checks PNG decode and re-encode, alpha padding, opaque compositing
and unrecognized image input through `ImageScaler`. Through `XmlUtils` it
checks parsing, formatting with escaped text, and malformed input. JavaSound
is checked against the exact three WAV samples and unsupported input.
The public sound helper, `ToneGenerator`, generates and plays audio
rather than opening WAV files.

Use `missing-mixer` on a system where the JavaSound mixer cannot open the tone
format. The case verifies that no mixer supports the tone format, then
requires the public playback call to fail with `IllegalArgumentException`.
The separate `play` case actually plays a 20 ms tone and requires hardware
or an explicitly configured output device. Run it only when audio playback
is intended.

For a separate native provider binary, add one of
`-Ddesktop.probe=ImageProbe`, `-Ddesktop.probe=XmlProbe` or
`-Ddesktop.probe=SoundProbe` to the native Maven command above and call
`check-providers.py --native image`, `--native xml` or `--native wave`.
The sound executable also accepts `missing-mixer` and the hardware case.
Each provider check runs without a display and uses a fresh evidence directory.

## Foreground qualification on 6 December 2026

On Debian 13.8 ARM64, the original JVM backend reported no EWMH foreground
for an active X11 window. Xlib's wire Bool uses 1 for true. JNA's Java Boolean
binding passed -1 to `XInternAtom`. Changing the private Xlib binding to
explicit 0/1 values made the same test pass. The original strict GraalVM
run stopped at the missing X11 proxy. The next run exposed JNA's optional
options-field lookup on the error callback lambda.

The core metadata contribution selects the exact X11 mapping and
error-handler proxies and callback lookups when the X11 backend is reached.
JNI and the `com/sun/jna/linux-aarch64/libjnidispatch.so` resource came from
the JNA dependency and the Native Build Tools metadata repository. Its
extracted resource is traced to the 5.19.1 input JAR. The helper used
Debian's `libX11.so.6.4.0` from `libx11-6 2:1.8.12-1`. The shipped
foreground executable loads Xlib and the JNI bridge on demand, so neither
appears in its `ldd` dependencies. Both Linux runtime paths passed five
foreground cases, including no-display paths with no corresponding mappings.

On macOS 27.2.1 ARM64 with Homebrew JDK 25.0.5.1 the public JVM smoke
observed `macos.bundleId`, 16 apps, 19 windows and a title. The load
trace selected JNA's `darwin-aarch64/libjnidispatch.jnilib` and the
system Objective-C, AppKit, CoreFoundation and ApplicationServices
libraries. The console was locked with the login window frontmost, so
the separate AppKit test could not bring its disposable window to the
foreground. Its focus transition and the Accessibility-denied case remain
unqualified in this run. No permissions were changed.

Local evidence is in `/tmp/ticket13-foreground-linux-{jvm,native-red}.log`,
`/tmp/ticket13-linux-validation.log`, `/tmp/ticket13-native-provenance.log`,
`/tmp/ticket13-macos-core-smoke.log` and
`/tmp/ticket13-macos-jvm-launchservices.log`.

## Provider qualification on 6 December 2026

The Linux and macOS ARM64 JVM probes decoded the PNG and WAV samples
and verified XML parsing and formatting. The Linux JVM also reported the
missing mixer through `ToneGenerator`.

The initial strict ImageIO run stopped on the missing `sun.awt.resources.awt`
bundle. The next observed requirement was a Java2D JNI lookup for
`GraphicsEnvironment`. The shipped core metadata covers the AWT bundle,
ImageIO provider lookups and the Java2D JNI members traced with the
headless PNG case. It applies when `ImageScaler` is reached. The corrected
image decoded and re-encoded the PNG with the default JDK ImageIO providers.
The loader trace shows `libawt.so` and `libawt_headless.so` from the built
distribution.

The initial strict XML run stopped at the JAXP service lookup. The two
registered JAXP service resource names apply when `XmlUtils` is reached.
The rebuilt binary used the default JDK JAXP providers to format valid XML
and reject malformed input.

The initial strict JavaSound run decoded the reference WAV. The playback
request without a mixer reached the JDK's sound configuration lookup and
failed because the standalone executable had no `java.home`. The public
tone helper now reports the missing mixer directly when running as a
Native Image without `java.home` and with zero mixers. Standard JVM
playback and Native Image playback with an available mixer use JavaSound's
line selection. The rebuilt Linux ARM64 image passed the WAV tests and
reported the missing mixer with `IllegalArgumentException`, as the JVM
did. Its distribution included the GraalVM JDK's `libjsound.so`.
Device-backed playback remains open.

See `/tmp/ticket13-linux-validation.log`, `/tmp/ticket13-linux-recheck.log`,
`/tmp/ticket13-image-runtime-libraries.log`, `/tmp/ticket13-sound-final.log`, and
`/tmp/ticket13-macos-providers-final.log`.

[EWMH spec](https://specifications.freedesktop.org/wm/latest-single/) ·
[JNA source](https://github.com/java-native-access/jna)
