# Java RDP session

[Product handbook](../docs/README.md) · [Integration and rules](../docs/modules/rdp.md) · [Code and checks](../docs/modules/rdp.md#verification-by-rule)

The headless `de.neitzel.lib:rdp` artifact opens direct RDP connections using
Java 25. Call `RdpClient.connect(options, listener)` and close the returned
`RdpSession` when you are done. The asynchronous listener receives progress,
desktop activation, ordered pixel and cursor updates, and one terminal result.

Select `NTLM_V2` for a Windows local account and use the Windows computer name
as the domain. Select `KERBEROS` for a domain account with a Java Kerberos realm
and a registered TERMSRV service principal. Both mechanisms use NLA and
check the configured Windows name against the TLS certificate. NTLMv2 also
supports a blank Windows name when the caller provides an explicit TCP
address and fingerprint approval policy. In that mode the policy receives the
fingerprint and certificate subject, with the JVM trust flag set to false.
By default the session uses the JVM trust store. Applications can use
`options.withCertificateApproval(approval)` to decide trust using the JVM
chain validation result and the leaf's SHA-256 fingerprint after TLS and before
CredSSP. Use `options.viaAddress(address)`
to supply a TCP host independently of the Windows identity. The password
source transfers a fresh character array to the authentication worker, which
clears it after use.

The first desktop profile supports one monitor, 16-bit RGB565 or 24-bit
classic bitmap updates, color cursor updates, and slow-path keyboard and mouse
input. It handles Windows' valid-client licensing completion. The session can
receive those bitmap and pointer updates over either RDP output framing.
It negotiates the uncompressed dynamic virtual channel carrier when the server
provides it.

`RdpClient.connectGraphics(options, listener)` requests 32-bit non-AVC RDP
graphics. This profile negotiates RDPGFX 8.0 or 8.1 with the small-cache flag.
The renderer handles ClearCodec, RemoteFX Progressive, Planar, AlphaCodec and
raw surface updates. It publishes the same ordered pixel and pointer events and
acknowledges each complete graphics frame. Use `connect` for the classic
bitmap profile.

`RdpClient.connectAvc420(options, decoder, listener)` offers AVC420 when the
caller supplies a decoder factory. If the server selects the baseline graphics
capabilities, the session uses those codecs. The optional
[`rdp-h264` module](../rdp-h264/README.md) provides the pure Java decoder factory.
`RdpClient.connectAvc444(options, decoder, listener)` additionally offers AVC444
in RDPGFX 10.0 and AVC444v2 in 10.3. The renderer combines the main and
auxiliary YUV420 views with one decoder per surface, retains the latest main
samples for chroma-only updates, and publishes the masked RGB patches.

Run `./mvnw -pl rdp -am clean verify` from the NeitzelLib checkout. For a
JavaFX example, see [Remote Desktop example](../fx-example/README.md#remote-desktop-example).

[Archived authentication qualification](https://github.com/kneitzel/NeitzelLib/blob/f233ee45cbff94f9420cfbef21bff99950f55155/native-tests/fixtures/rdp-auth/README.md)
exercises the same entry point with production TLS, NTLMv2 and the JDK JAAS/GSS
providers against controlled peers. Its Kerberos realm is local to the fixture.

## Ownership

One protocol worker publishes ordered notifications. A listener should return
promptly and can dispatch work to its toolkit's thread. The session queues
input only for an active desktop. Consecutive mouse moves can be coalesced.
The writer combines adjacent committed text and paces small Unicode batches
while preserving the order of keyboard and mouse actions.
An accepted key or button press reserves space for its release. A suspension
or closure clears pending input, and the serializer checks the activation
before each write. A write already in progress can finish on the old share.

Pixel rectangles and pointer masks are copied on construction and on access.
Their coordinates use the current remote desktop. A new activation replaces
the preceding desktop and its geometry.
