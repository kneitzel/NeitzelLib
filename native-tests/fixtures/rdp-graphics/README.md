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
observes the cancellation and checks the peer's EOF. The baseline uses
`RdpClient.connect` and the optional build uses `RdpClient.connectAvc420`.
The renderer uses the fixture's local graphics command stream. See [RDP authentication](../../../rdp/README.md) for the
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

## Qualification

| Target and runtime | Codec | Result |
| --- | --- | --- |
| Debian 13.8 ARM64, Temurin 25.0.5.1 and strict GraalVM CE 25.6.5.1 under Xvfb | Baseline raw surface | Scene pixels, frame acknowledgement, FX detach and socket cancellation. The packaged classpath has no H.264 adapter or JCodec. |
| Debian 13.8 ARM64, the same toolchains under Xvfb | AVC420, JCodec 0.2.5 | The predictive frames update the specified scene regions. After the last frame the renderer closes the decoder. The public AVC420 connection cancels and closes the socket before graphics setup. |
| macOS ARM64, OpenJDK 25.0.5.1 and OpenJFX 27.0.1 | Baseline and AVC420 on the JVM | The same packaged window, codec and cancellation probes. |

The Linux comparisons used OpenJFX 27.0.1 with the matched StaticFX versions
above. The visible pixel and cancellation tests use Xvfb and a loopback socket.
AVC444 and AVC444v2 have renderer coverage in the JVM adapter tests. Their
packaged Native Image display path and live Windows activation remain open.
Refer to the [authentication fixture](../rdp-auth/README.md) for the independent
TLS, NTLMv2 and Kerberos results.
