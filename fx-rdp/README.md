# JavaFX RDP view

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

See [the runnable example](../fx-example/README.md#remote-desktop-example).

The [packaged graphics and lifecycle probe](../native-tests/fixtures/rdp-graphics/README.md)
describes the Linux ARM64 Native Image configuration and separate baseline
and AVC420 test inputs.
