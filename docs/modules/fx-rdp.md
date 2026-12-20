# An embedded remote desktop

[Handbook](../README.md) · [Integration paths](../integration.md) · [Packages](../packages.md#fx-rdp) · [Build and diagnosis](../operations.md)

**`de.neitzel.lib:fx-rdp`** · [Module POM](../../fx-rdp/pom.xml)

Use this JavaFX view for keyboard, pointer and image handling on top of a [session](rdp.md). The host owns the connection and the lifetime of the screen.

## Integration
<!-- doc: id=fx-rdp.use kind=task audience=developer -->
<!-- relates: DESKTOP-01 DESKTOP-02 DESKTOP-03 -->

1. On the FX thread create `RdpDesktopView`, select the same layout as in `RdpOptions` and call `view.begin(layout, observer)`.
2. Pass the returned attachment to `RdpClient.connect(options, attachment)` and bind the returned session to it. Click inside the image before typing. The fitted desktop may have unused space at its sides.
3. For a custom keyboard policy, distinguish physical shortcuts from committed text. Check `unicodeSupported()` before sending committed Unicode and handle unmappable characters in the key fallback.
4. When removing the view, call `detach()` and close the connection. Create a fresh attachment on reconnect.

## Functional specification

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| DESKTOP-01 | Fit an image with margins and press and release a mouse button. | The adapter maps desktop coordinates and preserves button transitions. |
| DESKTOP-02 | Send mapped text while a modifier is already held. | The existing modifier remains under its original owner’s control. |
| DESKTOP-03 | Replace a desktop attachment while old updates remain. | The old attachment can no longer repaint the new desktop. |

## Implementation
<!-- doc: id=fx-rdp.structure kind=implementation audience=developer -->
<!-- relates: DESKTOP-01 DESKTOP-02 DESKTOP-03 -->

`RdpDesktopView.Attachment` buffers session events and transfers them to the FX thread. The view relates local pointer coordinates to the current fitted image. `TargetTextMapping` provides German and US physical keyboard mappings. Key ownership and focus changes determine which keys the client must release.

Direct library dependencies · [rdp](rdp.md)

## Operations
<!-- doc: id=fx-rdp.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: DESKTOP-01 DESKTOP-02 DESKTOP-03 -->

If input reaches the wrong keys, compare the selected layout and the server layout with a short local sample before trying a custom policy. For a frozen frame, check whether the attachment is current and whether the FX thread has been blocked. Test real IME and focus transitions on the intended desktop.

Run `./mvnw -pl fx-rdp -am test` from the repository root. Inspect [the run conditions](../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=fx-rdp.check kind=reference audience=developer -->
<!-- relates: DESKTOP-01 DESKTOP-02 DESKTOP-03 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| DESKTOP-01 | [RdpDesktopView](../../fx-rdp/src/main/java/de/neitzel/fx/rdp/RdpDesktopView.java#L516) | [RdpDesktopViewTest](../../fx-rdp/src/test/java/de/neitzel/fx/rdp/RdpDesktopViewTest.java#L131-L154) | The hit area is the image. |
| DESKTOP-02 | [RdpDesktopView](../../fx-rdp/src/main/java/de/neitzel/fx/rdp/RdpDesktopView.java#L393) | [RdpDesktopViewTest](../../fx-rdp/src/test/java/de/neitzel/fx/rdp/RdpDesktopViewTest.java#L222-L252) | Check the actual remote keyboard layout. |
| DESKTOP-03 | [RdpDesktopView](../../fx-rdp/src/main/java/de/neitzel/fx/rdp/RdpDesktopView.java#L170) | [RdpDesktopViewTest](../../fx-rdp/src/test/java/de/neitzel/fx/rdp/RdpDesktopViewTest.java#L103-L123) | Headless rendering exercises attachment ownership. |

## Further reading

[Module guide](../../fx-rdp/README.md) · [Person desk reference application](../../fx-example/README.md)
