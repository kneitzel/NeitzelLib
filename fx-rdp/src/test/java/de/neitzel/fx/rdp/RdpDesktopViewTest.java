package de.neitzel.fx.rdp;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import de.neitzel.fx.test.FxFixture;
import de.neitzel.fx.test.FxTest;
import de.neitzel.rdp.RdpEvent;
import de.neitzel.rdp.RdpInput;
import de.neitzel.rdp.RdpOptions;
import de.neitzel.rdp.RdpSession;
import javafx.geometry.Point2D;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Checks the actual FX node's paint, input and attachment seams. */
@FxTest
class RdpDesktopViewTest {

    /** Creates a test instance for the desktop view. */
    RdpDesktopViewTest() {
    }

    /**
     * Delivers termination after queued events when shutdown interrupts the reader.
     * @param fx JavaFX fixture
     * @throws Exception if a fixture thread fails
     */
    @Test
    void deliversTerminationWhenTheReaderIsInterruptedAndTheQueueIsFull(FxFixture fx) throws Exception {
        var view = fx.call(RdpDesktopView::new);
        var received = new ArrayList<RdpEvent>();
        var attachment = fx.call(() -> view.begin(RdpOptions.Layout.US, received::add));
        var progress = new RdpEvent.Progress(RdpEvent.Stage.ACTIVATING);
        var ended = new RdpEvent.Ended(RdpEvent.Stage.ACTIVE, RdpEvent.Reason.CLOSED, OptionalLong.empty());
        fx.run(() -> {
            for (int i = 0; i < 256; i++) {
                attachment.accept(progress);
            }
            var reader = Thread.startVirtualThread(() -> {
                Thread.currentThread().interrupt();
                attachment.accept(ended);
            });
            assertTrue(reader.join(Duration.ofSeconds(2)));
        });
        fx.run(() -> {
            assertEquals(257, received.size());
            assertEquals(progress, received.getFirst());
            assertEquals(ended, received.getLast());
            assertNull(image(view).getImage());
        });
    }

    /**
     * Applies byte backpressure even if only one pixel notification is queued.
     * @param fx JavaFX fixture
     * @throws Exception if a fixture thread fails
     */
    @Test
    void boundsQueuedPixelPayloadByBytes(FxFixture fx) throws Exception {
        var view = fx.call(RdpDesktopView::new);
        var attachment = fx.call(() -> view.begin(RdpOptions.Layout.US, ignored -> { }));
        var fullPatch = new RdpEvent.Pixels(0, 0, 2048, 2048, new int[2048 * 2048]);
        var smallPatch = new RdpEvent.Pixels(0, 0, 1, 1, new int[] {0xff123456});
        var next = new CountDownLatch(1);
        var reader = Thread.ofVirtual().unstarted(() -> {
            attachment.accept(fullPatch);
            next.countDown();
            attachment.accept(smallPatch);
        });
        try {
            fx.run(() -> {
                reader.start();
                assertTrue(next.await(2, TimeUnit.SECONDS));
                assertFalse(reader.join(Duration.ofMillis(200)), "The pixel byte limit should pause the reader");
            });
            assertTrue(reader.join(Duration.ofSeconds(2)), "The FX drain should release byte capacity");
        } finally {
            reader.interrupt();
        }
    }

    /**
     * Verifies ordered updates with a cursor mask and discarded stale attachment.
     * @param fx JavaFX fixture
     * @throws Exception when a run on the FX thread fails
     */
    @Tag("DESKTOP-03")
    @Test
    void paintsAndRetiresOldUpdates(FxFixture fx) throws Exception {
        var view = fx.call(RdpDesktopView::new);
        var attachment = fx.call(() -> view.begin(RdpOptions.Layout.US, event -> { }));
        attachment.accept(new RdpEvent.Activated(new RdpEvent.Desktop(2, 1), false));
        attachment.accept(new RdpEvent.Pixels(0, 0, 2, 1, new int[] {0xff123456, 0xff654321}));
        attachment.accept(new RdpEvent.Pixels(1, 0, 1, 1, new int[] {0xff234567}));
        attachment.accept(new RdpEvent.Pointer.Shape(1, 1, 0, 0, new int[] {0xffffff}, new int[] {0xffffff}));
        attachment.accept(new RdpEvent.Pointer.Position(0, 0));
        fx.run(() -> {
            assertEquals(0xffedcba9, image(view).getImage().getPixelReader().getArgb(0, 0));
            assertEquals(0xff234567, image(view).getImage().getPixelReader().getArgb(1, 0));
        });
        attachment.accept(new RdpEvent.Pointer.SystemPointer(false));
        fx.run(() -> {
            assertEquals(0xff123456, image(view).getImage().getPixelReader().getArgb(0, 0));
            var next = view.begin(RdpOptions.Layout.US, ignored -> { });
            attachment.accept(new RdpEvent.Activated(new RdpEvent.Desktop(2, 1), false));
            next.accept(new RdpEvent.Activated(new RdpEvent.Desktop(1, 1), false));
        });
        fx.run(() -> assertEquals(1, image(view).getImage().getWidth()));
    }

    /**
     * Exercises remote coordinates and an out-of-image drag release.
     * @param fx JavaFX fixture
     * @throws Exception when a run on the FX thread fails
     */
    @Tag("DESKTOP-01")
    @Test
    void mapsLetterboxingAndPreservesButtonTransitions(FxFixture fx) throws Exception {
        var view = fx.call(RdpDesktopView::new);
        var session = new FakeSession();
        var attachment = fx.call(() -> {
            var next = view.begin(RdpOptions.Layout.US, ignored -> { });
            next.bind(session);
            return next;
        });
        attachment.accept(new RdpEvent.Activated(new RdpEvent.Desktop(1600, 900), false));
        fx.run(() -> {
            view.resize(1000, 1000);
            view.layout();
            assertEquals(new Point2D(800, 450), view.remotePoint(500, 500, false));
            assertEquals(new Point2D(0, 0), view.remotePoint(0, 218.75, false));
            assertNull(view.remotePoint(500, 200, false));
            assertNull(view.remotePoint(1000, 500, false));
            assertNull(view.remotePoint(500, 781.25, false));
            assertEquals(new Point2D(1599, 899),
                    view.remotePoint(Math.nextDown(1000.0), Math.nextDown(781.25), false));
            assertEquals(new Point2D(0, 450), view.remotePoint(Double.NaN, 500, false));
            assertEquals(new Point2D(1599, 450), view.remotePoint(Double.POSITIVE_INFINITY, 500, true));
            view.fireEvent(mouse(MouseEvent.MOUSE_PRESSED, 500, 200));
            view.fireEvent(mouse(MouseEvent.MOUSE_PRESSED, 500, 500));
            view.fireEvent(mouse(MouseEvent.MOUSE_DRAGGED, 1001, 900));
            view.fireEvent(mouse(MouseEvent.MOUSE_RELEASED, 1001, 900));
        });
        assertEquals(List.of(new RdpInput.Click(800, 450, RdpInput.Button.PRIMARY, true),
                new RdpInput.Move(1599, 899), new RdpInput.Click(1599, 899, RdpInput.Button.PRIMARY, false)),
                session.sent);
    }

    /**
     * Exercises German layout, Unicode single delivery and held key release when detached.
     * @param fx JavaFX fixture
     * @throws Exception when a run on the FX thread fails
     */
    @Test
    void sendsTextOnceAndReleasesModifier(FxFixture fx) throws Exception {
        var view = fx.call(RdpDesktopView::new);
        var session = new FakeSession();
        var attachment = fx.call(() -> {
            var next = view.begin(RdpOptions.Layout.GERMAN, ignored -> { });
            next.bind(session);
            return next;
        });
        attachment.accept(new RdpEvent.Activated(new RdpEvent.Desktop(10, 10), true));
        fx.run(() -> {
            view.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "a", KeyCode.A, false, false, false, false));
            view.fireEvent(new KeyEvent(KeyEvent.KEY_TYPED, "ä", "", KeyCode.UNDEFINED, false, false, false, false));
            view.fireEvent(new KeyEvent(KeyEvent.KEY_RELEASED, "", "a", KeyCode.A, false, false, false, false));
            view.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.CONTROL, false, true, false, false));
            view.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "a", KeyCode.A, false, true, false, false));
            view.fireEvent(new KeyEvent(KeyEvent.KEY_RELEASED, "", "a", KeyCode.A, false, true, false, false));
            view.detach();
        });
        assertEquals(List.of(new RdpInput.Text("ä"), new RdpInput.Key(0x1d, RdpInput.KeyPrefix.NONE, true),
                new RdpInput.Key(0x1e, RdpInput.KeyPrefix.NONE, true),
                new RdpInput.Key(0x1e, RdpInput.KeyPrefix.NONE, false),
                new RdpInput.Key(0x1d, RdpInput.KeyPrefix.NONE, false)), session.sent);
        assertEquals(0x2c, KeyMapping.press(KeyCode.Y, RdpOptions.Layout.GERMAN).code());
        assertEquals(0x15, KeyMapping.press(KeyCode.Z, RdpOptions.Layout.GERMAN).code());
        assertEquals(RdpInput.KeyPrefix.E0, KeyMapping.press(KeyCode.LEFT, RdpOptions.Layout.US).prefix());
    }

    /**
     * Uses Unicode and explicit key output independently on a Unicode-enabled desktop.
     * @param fx JavaFX fixture
     * @throws Exception when a run on the FX thread fails
     */
    @Test
    void keepsUnicodeAndExplicitKeysSeparate(FxFixture fx) throws Exception {
        var view = fx.call(RdpDesktopView::new);
        var session = new FakeSession();
        var attachment = fx.call(() -> {
            var next = view.begin(RdpOptions.Layout.GERMAN, ignored -> { });
            next.bind(session);
            return next;
        });
        attachment.accept(new RdpEvent.Activated(new RdpEvent.Desktop(10, 10), true));
        fx.run(() -> {
            assertTrue(view.unicodeSupported());
            assertTrue(view.sendText("@ä"));
            assertTrue(view.sendKey(KeyCode.SHIFT, true));
            assertTrue(view.sendKey(KeyCode.DIGIT2, true));
            assertTrue(view.sendKey(KeyCode.DIGIT2, false));
            assertTrue(view.sendKey(KeyCode.SHIFT, false));
        });
        assertEquals(List.of(new RdpInput.Text("@ä"),
                key(0x2a, true), key(0x03, true), key(0x03, false), key(0x2a, false)), session.sent);
    }

    /**
     * Sends right Alt for German @ without releasing an already-held right Alt and rejects unsupported US text.
     * @param fx JavaFX fixture
     * @throws Exception when a run on the FX thread fails
     */
    @Tag("DESKTOP-02")
    @Test
    void mapsTargetTextWithoutLosingHeldModifierOwnership(FxFixture fx) throws Exception {
        var view = fx.call(RdpDesktopView::new);
        var session = new FakeSession();
        var german = fx.call(() -> {
            var next = view.begin(RdpOptions.Layout.GERMAN, ignored -> { });
            next.bind(session);
            return next;
        });
        german.accept(new RdpEvent.Activated(new RdpEvent.Desktop(10, 10), false));
        var us = fx.call(() -> {
            assertFalse(view.unicodeSupported());
            assertFalse(view.sendText("@"));
            assertEquals(RdpDesktopView.TargetText.SENT, view.sendTextAsKeys("@"));
            assertTrue(view.sendKey(KeyCode.ALT_GRAPH, true));
            assertEquals(RdpDesktopView.TargetText.SENT, view.sendTextAsKeys("@"));
            assertTrue(view.sendKey(KeyCode.ALT_GRAPH, false));
            var next = view.begin(RdpOptions.Layout.US, ignored -> { });
            next.bind(session);
            return next;
        });
        us.accept(new RdpEvent.Activated(new RdpEvent.Desktop(10, 10), false));
        fx.run(() -> {
            assertEquals(RdpDesktopView.TargetText.UNREPRESENTABLE, view.sendTextAsKeys("@ä"));
            assertEquals(RdpDesktopView.TargetText.SENT, view.sendTextAsKeys("@"));
        });
        var rightAltDown = new RdpInput.Key(0x38, RdpInput.KeyPrefix.E0, true);
        var rightAltUp = new RdpInput.Key(0x38, RdpInput.KeyPrefix.E0, false);
        assertEquals(List.of(rightAltDown, key(0x10, true), key(0x10, false), rightAltUp,
                rightAltDown, key(0x10, true), key(0x10, false), rightAltUp,
                key(0x2a, true), key(0x03, true), key(0x03, false), key(0x2a, false)), session.sent);
    }

    /**
     * Creates an ordinary Scan 1 transition for fixture comparisons.
     * @param scan code sent to the server
     * @param down whether this is a press
     * @return Scan 1 transition with no extension
     */
    private static RdpInput.Key key(int scan, boolean down) {
        return new RdpInput.Key(scan, RdpInput.KeyPrefix.NONE, down);
    }

    /**
     * Preserves ordinary Alt shortcuts and lets an explicit AltGraph key produce committed text.
     * @param fx JavaFX fixture
     * @throws Exception if a fixture thread fails
     */
    @Test
    void routesAltShortcutsAndAltGraphTextSeparately(FxFixture fx) throws Exception {
        var view = fx.call(RdpDesktopView::new);
        var session = new FakeSession();
        var attachment = fx.call(() -> {
            var next = view.begin(RdpOptions.Layout.GERMAN, ignored -> { });
            next.bind(session);
            return next;
        });
        attachment.accept(new RdpEvent.Activated(new RdpEvent.Desktop(10, 10), true));
        fx.run(() -> {
            view.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ALT, false, false, true, false));
            view.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "f", KeyCode.F, false, false, true, false));
            view.fireEvent(new KeyEvent(KeyEvent.KEY_TYPED, "f", "", KeyCode.UNDEFINED, false, false, true, false));
            view.fireEvent(new KeyEvent(KeyEvent.KEY_RELEASED, "", "f", KeyCode.F, false, false, true, false));
            view.fireEvent(new KeyEvent(KeyEvent.KEY_RELEASED, "", "", KeyCode.ALT, false, false, false, false));
            view.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ALT_GRAPH, false, true, true, false));
            view.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "q", KeyCode.Q, false, true, true, false));
            view.fireEvent(new KeyEvent(KeyEvent.KEY_TYPED, "@", "", KeyCode.UNDEFINED, false, true, true, false));
            view.fireEvent(new KeyEvent(KeyEvent.KEY_RELEASED, "", "q", KeyCode.Q, false, true, true, false));
            view.fireEvent(new KeyEvent(KeyEvent.KEY_RELEASED, "", "", KeyCode.ALT_GRAPH, false, false, false, false));
        });
        assertEquals(List.of(new RdpInput.Key(0x38, RdpInput.KeyPrefix.NONE, true),
                new RdpInput.Key(0x21, RdpInput.KeyPrefix.NONE, true),
                new RdpInput.Key(0x21, RdpInput.KeyPrefix.NONE, false),
                new RdpInput.Key(0x38, RdpInput.KeyPrefix.NONE, false),
                new RdpInput.Key(0x38, RdpInput.KeyPrefix.E0, true), new RdpInput.Text("@"),
                new RdpInput.Key(0x38, RdpInput.KeyPrefix.E0, false)), session.sent);
    }

    /**
     * Uses scene focus to release a held modifier and verifies partial wheel rotation.
     * @param fx JavaFX fixture
     * @throws Exception when a run on the FX thread fails
     */
    @Test
    void releasesOnFocusLossAndAccumulatesWheel(FxFixture fx) throws Exception {
        var session = new FakeSession();
        var view = fx.call(RdpDesktopView::new);
        var outside = fx.call(javafx.scene.control.TextField::new);
        var attachment = fx.call(() -> {
            var next = view.begin(RdpOptions.Layout.US, ignored -> { });
            next.bind(session);
            var stage = new javafx.stage.Stage();
            var root = new javafx.scene.layout.VBox(view, outside);
            javafx.scene.layout.VBox.setVgrow(view, javafx.scene.layout.Priority.ALWAYS);
            stage.setScene(new javafx.scene.Scene(root, 400, 400));
            stage.show();
            stage.requestFocus();
            return next;
        });
        attachment.accept(new RdpEvent.Activated(new RdpEvent.Desktop(400, 300), false));
        fx.run(view::requestFocus);
        fx.await("desktop focus", view::isFocused);
        fx.run(() -> {
            var root = view.getScene().getRoot();
            root.applyCss();
            root.layout();
            session.sent.clear();
            view.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.CONTROL, false, true, false, false));
            view.fireEvent(scroll(0.2));
            view.fireEvent(scroll(0.2));
            view.fireEvent(scroll(-40));
            outside.requestFocus();
        });
        assertEquals(List.of(new RdpInput.Key(0x1d, RdpInput.KeyPrefix.NONE, true), new RdpInput.Wheel(1),
                new RdpInput.Wheel(-119), new RdpInput.Key(0x1d, RdpInput.KeyPrefix.NONE, false)), session.sent);
    }

    /**
     * Creates a vertical scroll event for the desktop view.
     * @param deltaY fractional scrolling delta in local pixels
     * @return JavaFX wheel fixture over the remote image
     */
    private static javafx.scene.input.ScrollEvent scroll(double deltaY) {
        return new javafx.scene.input.ScrollEvent(javafx.scene.input.ScrollEvent.SCROLL,
                150, 150, 150, 150, false, false, false, false, false, false,
                0, deltaY, 0, deltaY, javafx.scene.input.ScrollEvent.HorizontalTextScrollUnits.NONE, 0,
                javafx.scene.input.ScrollEvent.VerticalTextScrollUnits.NONE, 0, 0, null);
    }

    /**
     * Finds the view's image node for coordinate-based assertions.
     * @param view display under test
     * @return embedded FX image node
     */
    private static ImageView image(RdpDesktopView view) {
        return (ImageView) view.getChildrenUnmodifiable().getFirst();
    }

    /**
     * Creates a primary-button mouse event at the specified view coordinates.
     * @param type event type
     * @param x local x
     * @param y local y
     * @return primary mouse fixture event
     */
    private static MouseEvent mouse(javafx.event.EventType<MouseEvent> type, double x, double y) {
        return new MouseEvent(type, x, y, x, y, MouseButton.PRIMARY, 1, false, false, false, false,
                type != MouseEvent.MOUSE_RELEASED, false, false, false, false, false, null);
    }

    /**
     * Releases a held modifier on the retiring session and routes only accepted text to the replacement.
     * @param fx JavaFX fixture
     * @throws Exception if a fixture action fails
     */
    @Test
    void releasesOldKeysAndRoutesCommittedTextToTheReplacement(FxFixture fx) throws Exception {
        var view = fx.call(RdpDesktopView::new);
        var oldSession = new FakeSession();
        var newSession = new FakeSession();
        var oldAttachment = fx.call(() -> {
            var attached = view.begin(RdpOptions.Layout.US, ignored -> {});
            attached.bind(oldSession);
            return attached;
        });
        var active = new RdpEvent.Activated(new RdpEvent.Desktop(8, 6), true);
        oldAttachment.accept(active);
        var next = fx.call(() -> {
            assertTrue(view.sendKey(KeyCode.CONTROL, true));
            var attached = view.begin(RdpOptions.Layout.GERMAN, ignored -> {});
            attached.bind(newSession);
            assertFalse(view.sendText("before activation"));
            return attached;
        });
        next.accept(active);
        fx.run(() -> {
            view.fireEvent(new javafx.scene.input.InputMethodEvent(
                    javafx.scene.input.InputMethodEvent.INPUT_METHOD_TEXT_CHANGED, List.of(), "漢", 1));
            view.fireEvent(new KeyEvent(KeyEvent.KEY_TYPED, "漢", "", KeyCode.UNDEFINED,
                    false, true, false, false));
            assertFalse(view.sendText("\u0001"));
            view.detach();
            assertFalse(view.sendText("after detach"));
        });
        assertEquals(List.of(new RdpInput.Key(0x1d, RdpInput.KeyPrefix.NONE, true),
                new RdpInput.Key(0x1d, RdpInput.KeyPrefix.NONE, false)), oldSession.sent);
        assertEquals(List.of(new RdpInput.Text("漢")), newSession.sent);
    }

    /** Session doubles admit and record all events. */
    private static final class FakeSession implements RdpSession {

        /** Creates a session that records input without opening a network connection. */
        private FakeSession() {
        }

        /** Input observed on the FX thread. */
        private final List<RdpInput> sent = new ArrayList<>();

        /** {@inheritDoc} */
        @Override
        public Submission send(RdpInput input) {
            sent.add(input);
            return Submission.QUEUED;
        }

        /** {@inheritDoc} */
        @Override
        public void close() {
        }
    }
}
