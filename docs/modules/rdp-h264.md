# AVC graphics for remote desktops

[Handbook](../README.md) · [Integration paths](../integration.md) · [Packages](../packages.md#rdp-h264) · [Build and diagnosis](../operations.md)

**`de.neitzel.lib:rdp-h264`** · [Module POM](../../rdp-h264/pom.xml)

This optional classpath adapter supplies the pure Java decoder factory for [RDP](rdp.md). Use it when the remote session can negotiate AVC420 or AVC444.

## Integration
<!-- doc: id=rdp-h264.use kind=task audience=developer -->
<!-- relates: AVC-01 AVC-02 AVC-03 -->

1. Add `de.neitzel.lib:rdp-h264` at the same version as the session library. Keep the adapter and JCodec on the classpath because the integration shares a decoder package.
2. Pass `JcodecAvc420::new` to `RdpClient.connectAvc420` or `connectAvc444`. Each active surface needs its own decoder history.
3. Inspect the selected capabilities before diagnosing a missing AVC update. The server may select the baseline graphics codecs.

## Functional specification

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| AVC-01 | A malformed parameter block precedes a new sequence. | The decoder rejects the truncated input and can process a fresh sequence. |
| AVC-02 | An IDR picture changes the coded geometry. | Decoding restarts with the new dimensions. |
| AVC-03 | An AVC444 sequence updates only part of the picture. | The renderer reconstructs both layouts while retaining masked main history. |

## Implementation
<!-- doc: id=rdp-h264.structure kind=implementation audience=developer -->
<!-- relates: AVC-01 AVC-02 AVC-03 -->

The adapter handles progressive 8-bit YUV420 streams through JCodec 0.2.5. The RDP renderer applies region masks and combines main and auxiliary views for AVC444. On coded-size changes the decoder releases previous worker state. Surface and channel disposal close the decoder.

Direct library dependencies · [rdp](rdp.md)

## Operations
<!-- doc: id=rdp-h264.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: AVC-01 AVC-02 AVC-03 -->

When output looks stale, compare the affected region with the complete desktop and capture the negotiated layout name. Reproduce with the included synthetic streams. On an unsupported or malformed update, inspect the decoder error and establish a fresh session if required. Do not retain a decoder across unrelated surfaces.

Run `./mvnw -pl rdp-h264 -am test` from the repository root. Inspect [the run conditions](../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=rdp-h264.check kind=reference audience=developer -->
<!-- relates: AVC-01 AVC-02 AVC-03 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| AVC-01 | [JcodecAvc420](../../rdp-h264/src/main/java/de/neitzel/rdp/h264/JcodecAvc420.java#L50) | [Avc420GraphicsTest](../../rdp-h264/src/test/java/de/neitzel/rdp/Avc420GraphicsTest.java#L37-L49) | Uses controlled AVC input. |
| AVC-02 | [JcodecAvc420](../../rdp-h264/src/main/java/de/neitzel/rdp/h264/JcodecAvc420.java#L175) | [Avc420GraphicsTest](../../rdp-h264/src/test/java/de/neitzel/rdp/Avc420GraphicsTest.java#L106-L121) | Compare the rendered region with the frame dimensions. |
| AVC-03 | [rdp/GraphicsDesktop](../../rdp/src/main/java/de/neitzel/rdp/GraphicsDesktop.java#L459) | [Avc420GraphicsTest](../../rdp-h264/src/test/java/de/neitzel/rdp/Avc420GraphicsTest.java#L128-L135) | The final composition also depends on the RDP renderer. |

## Further reading

[Module guide](../../rdp-h264/README.md)
