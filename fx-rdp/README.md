# JavaFX RDP view

[Product handbook](../docs/README.md) · [Integration and rules](../docs/modules/fx-rdp.md) · [Code and checks](../docs/modules/fx-rdp.md#verification-by-rule)

Depend on `de.neitzel.lib:fx-rdp` for an embeddable desktop. On the FX
Application Thread, create a `RdpDesktopView`, call `begin(layout, observer)`,
pass the returned attachment to `RdpClient.connect`, then bind the session
handle to that attachment. Call `detach` and close the session when the view
is removed. Use a fresh attachment when reconnecting.

The view fits the remote desktop within its bounds. Click inside the image
to give it focus. The adapter sends shortcuts and navigation as scan codes
and uses negotiated Unicode input for committed text and IME. When Unicode
is unavailable, ordinary mapped keys still use that remote layout, and
committed IME text requires Unicode support. JavaFX virtual keys map
ambiguous left/right modifiers and Enter to the ordinary left or main key
unless JavaFX identifies an extended key separately. An explicit AltGraph
event preserves the Unicode text path. Ordinary Alt and Ctrl+Alt shortcuts
use scan codes.

Applications with their own keyboard policy can pass a `RdpDesktopView.Keyboard` to
`begin(layout, keyboard, observer)`. This policy handles key and input-method
events while the desktop accepts input and clears its state on focus loss or
activation changes. Use `unicodeSupported()` with `sendText` for committed
Unicode, `sendKey` for virtual target keys, or `sendTextAsKeys` for direct
strokes on the selected German or US Windows layout. The text-to-keys method
reports unavailable characters and respects keys already held by the policy.
Set the same layout in `RdpOptions` and the view.

See [the runnable example](../fx-example/README.md#remote-desktop-example).

The [archived graphics and lifecycle probe](https://github.com/kneitzel/NeitzelLib/blob/f233ee45cbff94f9420cfbef21bff99950f55155/native-tests/fixtures/rdp-graphics/README.md)
describes the Linux ARM64 Native Image configuration and separate baseline
and AVC420 test inputs.
