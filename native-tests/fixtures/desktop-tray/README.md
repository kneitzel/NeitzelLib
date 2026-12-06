# Desktop tray qualification

The standalone fixture resolves the packaged `fx` artifact and calls
`TraySupport.attach` with the default AWT backend. It uses a real JavaFX window
and an explicit Quit button. Each invocation starts a fresh process in an empty
working directory and saves its output and artifact checksums under `target/`.

## Linux ARM64

Use the [native FX build environment](../fx-reference-app/README.md) with a Java 25
JDK and GTK 3/X11. Install Python 3, Xvfb, xauth, xdotool, xwininfo (Debian
`x11-utils`) and the `trayer` XEmbed tray manager for the desktop verifier.

From the NeitzelLib root, build and run the JVM fixture with a fresh Maven cache.

```sh
tray_m2=$(mktemp -d)
./mvnw -B -ntp -Dmaven.repo.local="$tray_m2" -pl fx -am -DskipTests install
./mvnw -B -ntp -Dmaven.repo.local="$tray_m2" -f native-tests/pom.xml \
  -Ptray-fixture -pl fixtures/desktop-tray clean package
native-tests/fixtures/desktop-tray/verify-linux.sh jvm
```

To exercise the executable, build it with GraalVM CE 25.6.5.1. This fixture uses
a 3200 MiB image compiler heap. Leave additional memory for the C toolchain
and operating system.

```sh
./mvnw -B -ntp -Dmaven.repo.local="$tray_m2" -f native-tests/pom.xml \
  -Ptray-fixture,native-fx -pl fixtures/desktop-tray clean package
native-tests/fixtures/desktop-tray/verify-linux.sh native headless
```

Both verifiers accept a single optional mode. `headless` launches the actual
AWT headless toolkit and leaves JavaFX on a private X display. `unavailable`
uses ordinary AWT on a private X display without any tray manager. Both verify
that the window stays available on close and that explicit Quit can be refused
after restoring the window, then accepted. `tray` starts a private XEmbed
manager, finds the installed AWT icon, double-clicks it to reopen the hidden
window, and selects Quit twice through the real tray popup menu. The native
verifier uses strict reachability reporting and records dynamic library
resolution and packaged sidecar checksums in `libraries` and `sha256`.
The fixture JAR supplies precise JNI metadata for the JDK integer raster
used by its generated icon and includes the AWT resource bundle from
`java.desktop` for toolkit startup.

## macOS ARM64

Use a graphical login session, a Java 25 JDK with `jpackage`, Swift and Python 3.
Build the packaged JVM fixture using the project’s JavaFX 27.0.1.1 release.

```sh
tray_m2=$(mktemp -d)
./mvnw -B -ntp -Dmaven.repo.local="$tray_m2" -pl fx -am -DskipTests install
./mvnw -B -ntp -Dmaven.repo.local="$tray_m2" -f native-tests/pom.xml \
  -Ptray-fixture -pl fixtures/desktop-tray -Djavafx.version=27.0.1.1 clean package
native-tests/fixtures/desktop-tray/verify-macos.sh
```

The verifier packages an app image with its Java runtime and macOS OpenJFX
jars. Its driver sends two AppKit Quit requests to the packaged process. The
first restores the hidden window and is refused, while the second is accepted
and ends the application. This exercises the integration with the application
Quit path in an actual macOS session.

## Verification matrix

| Capability | Verified platform and runtime | Runtime files and services |
| --- | --- | --- |
| AWT headless and unavailable tray fallbacks | Debian 13 ARM64, Java 25 with OpenJFX 27.0.1 | `fx` and fixture JARs, OpenJFX base, graphics and controls with Linux ARM64 natives, GTK 3 and X11 |
| AWT headless fallback | Debian 13 ARM64, GraalVM CE 25.6.5.1 Native Image with OpenJFX 27.0.1 and StaticFX 1.2 | Executable and its bundled JDK shared libraries, GTK 3 and X11 for JavaFX |
| Open from the installed tray icon, cancel and accept Quit | Debian 13 ARM64, Java 25 with OpenJFX 27.0.1 | Same JVM files and an XEmbed tray manager |
| Cancel and accept the native application Quit event | macOS 27.2.1 ARM64 with OpenJDK 25.0.5.1 and OpenJFX 27.0.1.1 | `jpackage` app image with its bundled Java runtime and macOS ARM64 OpenJFX JARs, running in an AppKit session |

On the Linux ARM64 Native Image, both non-headless modes (`unavailable` and
`tray`) reach the JDK's X11 display initialization and exit with
`MissingJNIRegistrationError` for `sun/awt/SunToolkit`. These modes need
separate XToolkit qualification. Use the JVM checks for the installed icon
and for the graphical desktop without a tray manager.

Windows, Linux x86-64, Wayland-only tray environments, macOS tray icon
actions and the macOS Native Image build remain open. The shared
`native-fx` profile currently targets Linux ARM64.
