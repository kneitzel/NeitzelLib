# Pure Java H.264 decoder for RDP

[Product handbook](../docs/README.md) · [Integration and rules](../docs/modules/rdp-h264.md) · [Code and checks](../docs/modules/rdp-h264.md#verification-by-rule)

Add `de.neitzel.lib:rdp-h264` at the same version as `rdp` to offer H.264
graphics. Use `RdpClient.connectAvc420(options, JcodecAvc420::new, listener)`
or `RdpClient.connectAvc444(options, JcodecAvc420::new, listener)`.
The session opens a decoder for each surface receiving AVC updates and closes
it when the surface or graphics channel closes. The JavaFX example includes
this adapter. Classic and baseline graphics consumers can use `rdp` or
`fx-rdp` alone.

The adapter uses JCodec 0.2.5 for progressive-scan, 8-bit H.264 Baseline, Main
and High streams with YUV420 planes. The Java integration adds constrained
intra prediction and long-term reference list reordering for the Windows
encoder. It owns its slice workers and releases them on a coded-size change
or disposal. Its sources share JCodec's slice-decoder package for access to
the prediction hook. Use the adapter and JCodec on the classpath. Review
this integration when changing the pinned JCodec version.
The `rdp` module owns AVC444 chroma reconstruction, region masking and
full-range BT.709 conversion.
[JCodec source](https://github.com/jcodec/jcodec) · [Bundled JCodec license](src/main/resources/META-INF/LICENSE-jcodec.txt)

The [archived AVC420 probe](https://github.com/kneitzel/NeitzelLib/blob/f233ee45cbff94f9420cfbef21bff99950f55155/native-tests/fixtures/rdp-graphics/README.md)
verifies decoded regions and release of the decoder in the JavaFX consumer.
The module's JVM tests separately exercise AVC444 and AVC444v2 reconstruction.
