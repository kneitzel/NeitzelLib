# Saved HTML and WebP in a native executable

The consumer loads a saved HTML file through `HtmlViewer.load(Path)`, waits
for the visible WebView to render the red image embedded in the page, and
checks the rendered pixel. A separate headless launch discovers the registered
TwelveMonkeys ImageIO WebP reader and decodes that same 40 × 40 bitmap. The
bitmap also appears in the library's original viewer test.

| Consumer | OpenJFX modules in the Linux ARM64 image | Native runtime |
| --- | --- | --- |
| [Person Desk MVVM](../person-desk/README.md) | `base`, `graphics`, `controls`, `fxml` | GTK 3, X11/Xtst, OpenGL and JavaFX's font and graphics dependencies. Keep the GraalVM sidecars below with the executable. |
| Saved HTML | `base`, `graphics`, `controls`, `web`, `media`, plus `jdk-jsobject` | The same GTK/X11 stack and GraalVM sidecars, plus WebKit and Media shared libraries. On Debian 13 install `libasound2t64` for `libasound.so.2`. |

Both distributions contain GraalVM's `libawt.so`, `libawt_headless.so`,
`libawt_xawt.so`, `libfontmanager.so`, `libjavajpeg.so`, `liblcms.so` and
the `libjava.so` and `libjvm.so` shims.

Both builds pair OpenJFX 27.0.1 with StaticFX feature 1.2 and static libraries
27.0.1-1. The minimal JavaFX classpath used by the MVVM fixture has no Web or
Media module. The saved-page consumer uses the classifier-specific Web and
Media libraries that StaticFX copies into its output. Keep the whole
`target/app/` directory when distributing the executable. The verifier checks
the dynamic library resolution of `libjfxwebkit.so`, `libjfxmedia.so` and
`libgstreamer-lite.so`. FFmpeg and media playback have their own runtime
requirements and are outside this saved HTML and image qualification.
[StaticFX 1.2 Web and Media](https://github.com/HebiRobotics/staticfx/blob/50d6ef9c5589c660d2735131f0048216cd261294/README.md#media-and-web)

## Reproduce the Linux ARM64 check

Use the [JavaFX native toolchain](../fx-reference-app/README.md#toolchain),
including GraalVM Community 25.6.5.1 and Xvfb. On Debian 13 install
`libasound2t64` alongside the GTK build and runtime libraries. For the WebP
reader, the packaged `fx` JAR resolves TwelveMonkeys ImageIO WebP 3.15.3.
The same JAR supplies the ImageIO provider lookup resources and JDK desktop
raster JNI members. Both registrations start when ImageIO is reached so they
cover the standalone provider decode and the viewer's WebP-to-PNG path.
The fixture JAR contains the saved page and sample image. The build uses a
3200 MiB compiler heap and was verified in a 7 GiB Linux guest. Run these
commands from the NeitzelLib root.

```bash
native_m2=$(mktemp -d)
./mvnw -B -ntp -Dmaven.repo.local="$native_m2" -pl fx -am -DskipTests clean install
./mvnw -B -ntp -Dmaven.repo.local="$native_m2" -f native-tests/pom.xml \
  -Pnative-fx,html-viewer-fixture -pl fixtures/html-viewer clean package
bash native-tests/fixtures/html-viewer/verify.sh
```

With only `-Phtml-viewer-fixture` the build creates the ordinary application
JAR and writes the resolved classpath. Launch it under Xvfb from a new
directory to make sure it creates and loads its own saved file.

```bash
target="$PWD/native-tests/fixtures/html-viewer/target"
classpath="$target/html-viewer-1.jar:$(cat "$target/runtime-classpath")"
work=$(mktemp -d)
(cd "$work" && env -u DISPLAY -u WAYLAND_DISPLAY java -Djava.awt.headless=true \
  -cp "$classpath" de.neitzel.lib.nativehtml.HtmlViewerContract imageio)
(cd "$work" && xvfb-run -a java -Dprism.order=sw -cp "$classpath" \
  de.neitzel.lib.nativehtml.HtmlViewerContract)
```

The native run uses `--exact-reachability-metadata` at build time and
`-XX:MissingRegistrationReportingMode=Exit` at runtime. It records binary
and shared-library hashes, linkage, stdout and stderr in
`target/html-viewer-run.*/`. Linux ARM64 is the qualified Native Image
target for this check. macOS, Windows, Linux x86-64 and media playback
remain open.

For a linkage control, move `libjfxwebkit.so` out of a disposable copy of
`target/app/`. Run that copy's executable from an empty directory under
Xvfb with `-XX:MissingRegistrationReportingMode=Exit -Dprism.order=sw`.
The viewer should exit unsuccessfully with `UnsatisfiedLinkError` for
`jfxwebkit`.
