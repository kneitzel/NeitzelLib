# AVC graphics for remote desktops

[Handbook](../../README.md) · [Integration paths](../../integration.md) · [Packages](../../packages.md#rdp-h264) · [Build and diagnosis](../../operations.md)

**`de.neitzel.lib:rdp-h264`** · [Module POM](../../../rdp-h264/pom.xml)

This optional classpath adapter supplies the pure Java decoder factory for [RDP](../rdp/README.md). Use it when the remote session can negotiate AVC420 or AVC444.

## Integration
<!-- doc: id=rdp-h264.use kind=task audience=developer -->
<!-- relates: AVC-01 AVC-02 AVC-03 AVC-04 -->

1. Add `de.neitzel.lib:rdp-h264` at the same version as the session library. Keep the adapter and JCodec on the classpath because the integration shares a decoder package.
2. Pass `JcodecAvc420::new` to `RdpClient.connectAvc420` or `connectAvc444`. Each active surface needs its own decoder history.
3. Inspect the selected capabilities before diagnosing a missing AVC update. The server may select the baseline graphics codecs.

## Functional specification

[AVC-01 – AVC-04](../../SPECIFICATION.md#rdp-h264) · [Assessed outcomes](../../VERIFICATION.md#rdp-h264)

## Implementation
<!-- doc: id=rdp-h264.structure kind=implementation audience=developer -->
<!-- relates: AVC-01 AVC-02 AVC-03 AVC-04 -->

The adapter handles progressive 8-bit YUV420 streams through JCodec 0.2.5. The RDP renderer applies region masks and combines main and auxiliary views for AVC444. On coded-size changes the decoder releases previous worker state. Surface and channel disposal close the decoder.

Direct library dependencies · [rdp](../rdp/README.md)

## Operations
<!-- doc: id=rdp-h264.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: AVC-01 AVC-02 AVC-03 AVC-04 -->

When output looks stale, compare the affected region with the complete desktop and capture the negotiated layout name. Reproduce with the included synthetic streams. On an unsupported or malformed update, inspect the decoder error and establish a fresh session if required. Do not retain a decoder across unrelated surfaces.

Run `./mvnw -pl rdp-h264 -am test` from the repository root. Inspect [the run conditions](../../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=rdp-h264.check kind=reference audience=developer -->
<!-- relates: AVC-01 AVC-02 AVC-03 AVC-04 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| AVC-01 | [JcodecAvc420](../../../rdp-h264/src/main/java/de/neitzel/rdp/h264/JcodecAvc420.java#L50) | [Avc420GraphicsTest](../../../rdp-h264/src/test/java/de/neitzel/rdp/Avc420GraphicsTest.java#L39-L51) | Uses controlled AVC input. |
| AVC-02 | [JcodecAvc420](../../../rdp-h264/src/main/java/de/neitzel/rdp/h264/JcodecAvc420.java#L175) | [Avc420GraphicsTest](../../../rdp-h264/src/test/java/de/neitzel/rdp/Avc420GraphicsTest.java#L109-L124) | Compare the rendered region with the frame dimensions. |
| AVC-03 | [rdp/GraphicsDesktop](../../../rdp/src/main/java/de/neitzel/rdp/GraphicsDesktop.java#L459) | [Avc420GraphicsTest](../../../rdp-h264/src/test/java/de/neitzel/rdp/Avc420GraphicsTest.java#L132-L139) | The final composition also depends on the RDP renderer. |
| AVC-04 | [H264Dimensions](../../../rdp-h264/src/main/java/de/neitzel/rdp/h264/H264Dimensions.java#L22) | [H264DimensionsTest](../../../rdp-h264/src/test/java/de/neitzel/rdp/h264/H264DimensionsTest.java) and [OpenJML](../../../scripts/check-h264-openjml.py) | The proof starts with decoded scalar parameters. |

### Verify the picture and reference limits

From the repository root on Linux x86_64, run the source proof and its
reference-budget counterexample with OpenJML 21.0.30.

```bash
python3 scripts/check-h264-openjml.py /path/to/openjml
```

The sequence validator passes decoded dimensions and reference count to
the helper. The check applies the existing budgets to the coded picture
and to its product with the reference count, using at least one
reference. JDK 25 tests cover the scalar boundaries. Bitstream decoding,
reference lists and video output use the existing integration fixtures.

## Further reading

[Module guide](usage.md)
