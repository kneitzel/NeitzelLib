# Packaged RDP graphics and JavaFX view

This fixture uses the packaged `rdp` and `fx-rdp` JARs on the classpath.
Synthetic RDPGFX commands enter the production renderer, and its activation and
pixel events flow through the public `RdpDesktopView.Attachment` to a visible
JavaFX window. The probe samples the rendered scene and checks frame replies.
The baseline fixture sends an uncompressed surface update and has no H.264
dependency. The optional profile brings in `rdp-h264` and JCodec, passes the
real decoder to the renderer, and checks changed and unchanged regions across
three predictive AVC420 updates. It compares the packaged stream against the
[existing synthetic test data](../../../rdp-h264/src/test/resources/avc420/README.md)
and verifies that closing the graphics renderer releases the decoder.

A separate phase binds a real `RdpClient` session to the view and exchanges
the initial RDP negotiation request with an isolated TCP listener. The peer
stalls before TLS. The application detaches its view, closes its session,
observes the cancellation and checks the peer's EOF. Rendering uses the
fixture's local graphics command stream. That phase requires no authenticated
remote desktop. See [RDP authentication](../../../rdp/README.md) for the
session and certificate contracts.

## Reproduce

Run from the NeitzelLib checkout with JDK 25. Use a disposable Maven repository
so the library versions in the fixture are built from this checkout.

```sh
repo=$(mktemp -d)
fixture=native-tests/fixtures/rdp-graphics
./mvnw -B -ntp -Dmaven.repo.local="$repo" -pl rdp,rdp-h264,fx-rdp -am install

./mvnw -B -ntp -Dmaven.repo.local="$repo" -f "$fixture/pom.xml" clean package
python3 "$fixture/check.py" baseline --jvm-only --java "$JAVA_HOME/bin/java"

./mvnw -B -ntp -Dmaven.repo.local="$repo" -f "$fixture/pom.xml" \
    -Prdp-avc-fixture clean package
python3 "$fixture/check.py" avc420 --jvm-only --java "$JAVA_HOME/bin/java"
```

For the native comparison use Linux ARM64, GraalVM CE 25.6.5.1, the matched
OpenJFX 27.0.1 and StaticFX 27.0.1-1 archives/feature 1.2, and the Linux
dependencies from the [JavaFX fixture guide](../../README.md). Run each build
with GraalVM as `JAVA_HOME` and add `-Pnative-fx` to the baseline or
`-Pnative-fx,rdp-avc-fixture` to the optional fixture's build. Omit
`--jvm-only` and choose the separate JDK with `--java`. On Linux the verifier
starts Xvfb for each process. It copies the complete image into a moved path
with spaces and enables strict missing-registration handling. Clean each
configuration before packaging so baseline artifacts contain no AVC classes
or resources.
