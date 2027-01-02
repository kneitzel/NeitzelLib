package de.neitzel.fx.rdp;

import java.nio.IntBuffer;
import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

import de.neitzel.rdp.RdpEvent;
import de.neitzel.rdp.RdpInput;
import de.neitzel.rdp.RdpOptions;
import de.neitzel.rdp.RdpSession;
import javafx.application.Platform;
import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.Cursor;
import javafx.scene.Scene;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelBuffer;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.input.InputMethodEvent;
import javafx.scene.input.InputMethodRequests;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.Region;
import javafx.stage.Window;

/** Embeddable single-monitor RDP view. Create and attach it on the FX Application Thread. */
public final class RdpDesktopView extends Region {
    /** Natural mouse wheel detent in RDP units. */
    private static final int DETENT = 120;

    /** Display node with layout controlled by this view. */
    private final ImageView image = new ImageView();
    /** Locally held keys with their original make codes. */
    private final LinkedHashMap<KeyCode, RdpInput.Key> keys = new LinkedHashMap<>();
    /** Locally held buttons with their last remote positions. */
    private final EnumMap<MouseButton, Point2D> buttons = new EnumMap<>(MouseButton.class);
    /** Current connection attachment, read only on the FX thread. */
    private Attachment activeAttachment;
    /** Geometry and local keyboard layout for the active desktop. */
    private RdpEvent.Desktop size;
    /** Snapshot of the uncomposited desktop, owned by JavaFX. */
    private int[] desktop;
    /** Pixels from the desktop and current cursor. */
    private PixelBuffer<IntBuffer> display;
    /** Combined area changed since the previous local paint. */
    private Rectangle2D dirty;
    /** Actual image bounds after aspect-fit layout. */
    private Rectangle2D viewport = Rectangle2D.EMPTY;
    /** Current shape and masks of the software cursor, if any. */
    private RdpEvent.Pointer.Shape shape;
    /** Cached AND mask for shape. */
    private int[] andMask;
    /** Cached XOR mask for shape. */
    private int[] xorMask;
    /** Most recent remote pointer position. */
    private Point2D pointer;
    /** Unicode input support from the last activation. */
    private boolean unicode;
    /** Whether the session currently accepts a view event. */
    private boolean active;
    /** Fractional wheel rotation awaiting the next event. */
    private double wheel;
    /** Local Caps Lock state where observed through actual key transitions. */
    private boolean capsLock;
    /** Local Num Lock state where observed through actual key transitions. */
    private boolean numLock;
    /** Local Scroll Lock state where observed through actual key transitions. */
    private boolean scrollLock;

    /** Creates a blank view with focused keyboard and mouse controls. */
    public RdpDesktopView() {
        setStyle("-fx-background-color: #111;");
        setFocusTraversable(true);
        image.setSmooth(false);
        getChildren().add(image);
        setOnKeyPressed(this::keyPressed);
        setOnKeyReleased(this::keyReleased);
        setOnKeyTyped(this::keyTyped);
        setOnInputMethodTextChanged(this::inputMethod);
        setOnMouseMoved(this::movePointer);
        setOnMouseDragged(this::movePointer);
        setOnMousePressed(this::pressButton);
        setOnMouseReleased(this::releaseButton);
        setOnScroll(this::scroll);
        focusedProperty().addListener((property, previous, focused) -> {
            if (focused && active) {
                syncToggles();
            } else if (!focused) {
                releaseHeld();
            }
        });
        sceneProperty().flatMap(Scene::windowProperty).flatMap(Window::focusedProperty)
                .addListener((property, previous, focused) -> {
                    if (!Boolean.TRUE.equals(focused)) releaseHeld();
                });
    }

    /**
     * Anchors native composition near the remote surface, whose caret position is unavailable.
     * @return requests used by JavaFX to enable input-method events for the focused surface
     */
    private InputMethodRequests remoteInputMethodRequests() {
        return new InputMethodRequests() {
            /** {@inheritDoc} */
            @Override
            public Point2D getTextLocation(int offset) {
                Point2D anchor = localToScreen(0, 0);
                return anchor == null ? Point2D.ZERO : anchor;
            }

            /** {@inheritDoc} */
            @Override
            public int getLocationOffset(int x, int y) {
                return -1;
            }

            /** {@inheritDoc} */
            @Override
            public void cancelLatestCommittedText() {}

            /** {@inheritDoc} */
            @Override
            public String getSelectedText() {
                return "";
            }
        };
    }

    /**
     * Prepares for a new session and returns its event listener.
     * Each connection uses a separate attachment. The view drops queued messages from retired attachments.
     * @param layout locally selected layout, also passed to the Java RDP session
     * @param observer receives connection events on the FX thread
     * @return the new attachment to pass to the connection and bind to the session handle
     */
    public Attachment begin(RdpOptions.Layout layout, Consumer<RdpEvent> observer) {
        return begin(layout, null, observer);
    }

    /**
     * Prepares for a new session with an application-supplied keyboard policy.
     * @param layout Windows layout also passed to the Java RDP session
     * @param keyboard policy for the new session, or null for the built-in policy
     * @param observer receives connection events on the FX thread
     * @return the new attachment to pass to the connection and bind to the session handle
     */
    public Attachment begin(RdpOptions.Layout layout, Keyboard keyboard, Consumer<RdpEvent> observer) {
        Objects.requireNonNull(layout);
        Objects.requireNonNull(observer);
        releaseHeld();
        if (activeAttachment != null) {
            activeAttachment.retire();
            activeAttachment = null;
        }
        reset();
        activeAttachment = new Attachment(layout, keyboard, observer);
        setInputMethodRequests(keyboard == null ? null : remoteInputMethodRequests());
        return activeAttachment;
    }

    /** Releases local input and removes the current attachment and image. The caller owns the session. */
    public void detach() {
        releaseHeld();
        if (activeAttachment != null) {
            activeAttachment.retire();
            activeAttachment = null;
        }
        setInputMethodRequests(null);
        reset();
    }

    /** {@inheritDoc} */
    @Override
    protected void layoutChildren() {
        if (size == null) {
            viewport = Rectangle2D.EMPTY;
            return;
        }
        double scale = Math.min(getWidth() / size.width(), getHeight() / size.height());
        double width = size.width() * scale;
        double height = size.height() * scale;
        double x = (getWidth() - width) / 2;
        double y = (getHeight() - height) / 2;
        viewport = new Rectangle2D(x, y, width, height);
        image.setFitWidth(width);
        image.setFitHeight(height);
        image.relocate(x, y);
    }

    /**
     * Maps a point in view coordinates through the actual image bounds.
     * @param x local x
     * @param y local y
     * @param clamp whether an in-progress drag can finish at the boundary
     * @return remote pixel coordinates, or null outside the image
     */
    Point2D remotePoint(double x, double y, boolean clamp) {
        if (size == null || viewport.getWidth() <= 0 || viewport.getHeight() <= 0) {
            return null;
        }
        if (!clamp && (DesktopCoordinates.outside(x, viewport.getMinX(), viewport.getMaxX())
                || DesktopCoordinates.outside(y, viewport.getMinY(), viewport.getMaxY()))) {
            return null;
        }
        int rx = (int) Math.floor((x - viewport.getMinX()) * size.width() / viewport.getWidth());
        int ry = (int) Math.floor((y - viewport.getMinY()) * size.height() / viewport.getHeight());
        return new Point2D(DesktopCoordinates.clampPixel(rx, size.width()),
                DesktopCoordinates.clampPixel(ry, size.height()));
    }

    /**
     * Forwards a physical transition, or leaves a printable action for the Unicode handler.
     * @param event local key event
     */
    private void keyPressed(KeyEvent event) {
        if (!acceptsInput()) {
            return;
        }
        if (activeAttachment.keyboard != null) {
            if (activeAttachment.keyboard.press(event)) {
                event.consume();
            }
            return;
        }
        var code = event.getCode();
        boolean printable = code.isLetterKey() || code.isDigitKey() || code == KeyCode.SPACE
                || switch (code) {
                    case COMMA, PERIOD, SLASH, SEMICOLON, QUOTE, OPEN_BRACKET, CLOSE_BRACKET, BACK_QUOTE,
                         BACK_SLASH, EQUALS, MINUS, PLUS, UNDEFINED, DEAD_ACUTE, DEAD_GRAVE, DEAD_CIRCUMFLEX,
                         DEAD_DIAERESIS, DEAD_TILDE -> true;
                    default -> false;
                };
        if (printable && !keys.containsKey(code) && usesUnicode(event)) {
            event.consume();
            return;
        }
        if (sendKey(code, true)) {
            event.consume();
        }
    }

    /**
     * Queues a target key transition using the layout of the current attachment.
     * An accepted press is tracked until its release or the end of the activation.
     * @param code virtual key in the selected Windows layout
     * @param pressed whether to press or repeat the key
     * @return whether the transition entered the queue
     */
    public boolean sendKey(KeyCode code, boolean pressed) {
        if (!acceptsInput()) {
            return false;
        }
        RdpInput.Key mapped = keys.get(code);
        if (!pressed) {
            if (mapped != null && submit(release(mapped))) {
                keys.remove(code);
                return true;
            }
            return false;
        }
        if (mapped == null) {
            mapped = KeyMapping.press(code, activeAttachment.layout);
        }
        if (mapped != null && submit(mapped)) {
            if (keys.put(code, mapped) == null) {
                switch (code) {
                    case CAPS -> capsLock = !capsLock;
                    case NUM_LOCK -> numLock = !numLock;
                    case SCROLL_LOCK -> scrollLock = !scrollLock;
                    default -> { }
                }
            }
            return true;
        }
        return false;
    }

    /**
     * Checks whether a virtual target key has a Windows scan code for the selected layout.
     * @param code virtual target key
     * @param layout selected Windows layout
     * @return whether the key has a scan-code mapping
     */
    public static boolean supportsTargetKey(KeyCode code, RdpOptions.Layout layout) {
        return KeyMapping.press(code, layout) != null;
    }

    /**
     * Describes the direct strokes that produce committed text with Caps Lock off.
     * @param text committed text
     * @param layout selected Windows layout
     * @return the target strokes in order, or empty when a character has no direct stroke
     */
    public static Optional<String> describeTargetKeys(String text, RdpOptions.Layout layout) {
        return TargetTextMapping.describe(text, layout);
    }

    /**
     * Keeps ordinary modifier shortcuts on the scan-code path. JavaFX reports
     * AltGraph as a separate key when the local platform distinguishes it.
     * @param event local pressed or typed event
     * @return whether the event's printable input belongs to the Unicode path
     */
    private boolean usesUnicode(KeyEvent event) {
        return unicode && !event.isMetaDown() && (keys.containsKey(KeyCode.ALT_GRAPH)
                || (!event.isControlDown() && !event.isAltDown()));
    }

    /**
     * Releases the exact make code sent for a JavaFX key.
     * @param event local release
     */
    private void keyReleased(KeyEvent event) {
        if (!acceptsInput()) {
            return;
        }
        var keyboard = activeAttachment.keyboard;
        if (keyboard == null ? sendKey(event.getCode(), false) : keyboard.release(event)) {
            event.consume();
        }
    }

    /**
     * Forwards typed text through the selected keyboard policy.
     * @param event local typed event
     */
    private void keyTyped(KeyEvent event) {
        if (!acceptsInput()) {
            return;
        }
        var keyboard = activeAttachment.keyboard;
        if (keyboard == null ? usesUnicode(event) && sendText(event.getCharacter()) : keyboard.typed(event)) {
            event.consume();
        }
    }

    /**
     * Forwards committed input-method text.
     * @param event local IME event
     */
    private void inputMethod(InputMethodEvent event) {
        if (!acceptsInput()) {
            return;
        }
        var keyboard = activeAttachment.keyboard;
        if (keyboard == null ? sendText(event.getCommitted()) : keyboard.composed(event)) {
            event.consume();
        }
    }

    /**
     * Reports whether the bound active desktop negotiated Unicode input.
     * @return whether Unicode events can currently be queued
     */
    public boolean unicodeSupported() {
        return acceptsInput() && unicode;
    }

    /**
     * Sends committed Unicode text in bounded batches.
     * @param text committed input, potentially with supplementary UTF-16 characters
     * @return whether the first batch was queued
     */
    public boolean sendText(String text) {
        if (!unicodeSupported() || text.isEmpty() || text.codePoints().anyMatch(Character::isISOControl)) {
            return false;
        }
        for (int offset = 0; offset < text.length(); ) {
            int end = Math.min(offset + 512, text.length());
            if (end < text.length() && Character.isHighSurrogate(text.charAt(end - 1))) {
                end--;
            }
            if (!submit(new RdpInput.Text(text.substring(offset, end)))) {
                return offset > 0;
            }
            offset = end;
        }
        return true;
    }

    /**
     * Queues committed text as Scan 1 keystrokes under the active Windows layout.
     * @param text committed input
     * @return the outcome of converting and queuing the text
     */
    public TargetText sendTextAsKeys(String text) {
        if (!acceptsInput()) {
            return TargetText.NOT_QUEUED;
        }
        var strokes = text.codePoints()
                .mapToObj(codePoint -> TargetTextMapping.stroke(codePoint, activeAttachment.layout, capsLock))
                .toList();
        if (strokes.stream().anyMatch(Objects::isNull)) {
            return TargetText.UNREPRESENTABLE;
        }
        if (strokes.stream().anyMatch(stroke -> !compatibleWithHeld(stroke))) {
            return TargetText.NOT_QUEUED;
        }
        for (var stroke : strokes) {
            if (!tap(stroke)) {
                return TargetText.NOT_QUEUED;
            }
        }
        return TargetText.SENT;
    }

    /**
     * Checks that an input stroke does not change any key shared with a held shortcut.
     * @param stroke text stroke for the selected layout
     * @return whether the current held keys allow the text stroke
     */
    private boolean compatibleWithHeld(TargetTextMapping.Stroke stroke) {
        return keys.entrySet().stream().noneMatch(entry ->
                (entry.getKey().isModifierKey() && entry.getKey() != stroke.modifier())
                        || entry.getValue().equals(stroke.key()));
    }

    /**
     * Queues a target-layout tap using a temporary modifier when needed.
     * @param stroke text stroke with the required modifier
     * @return whether the press and release of its main key entered the queue
     */
    private boolean tap(TargetTextMapping.Stroke stroke) {
        var modifier = stroke.modifier();
        boolean temporary = modifier != null && !keys.containsKey(modifier);
        if (temporary && !sendKey(modifier, true)) {
            return false;
        }
        try {
            return submit(stroke.key()) && submit(release(stroke.key()));
        } finally {
            if (temporary) {
                sendKey(modifier, false);
            }
        }
    }

    /**
     * Updates the remote location without changing held buttons.
     * @param event local move or drag
     */
    private void movePointer(MouseEvent event) {
        var point = mousePoint(event, !buttons.isEmpty());
        if (point != null && submit(new RdpInput.Move(x(point), y(point)))) {
            buttons.replaceAll((button, previous) -> point);
            moveSoftwarePointer(point);
            repaint();
            event.consume();
        }
    }

    /**
     * Focuses the view and forwards a new button press inside the image.
     * @param event local mouse press
     */
    private void pressButton(MouseEvent event) {
        var point = mousePoint(event, false);
        var button = button(event.getButton());
        if (point != null && button != null) {
            requestFocus();
            if (submit(new RdpInput.Click(x(point), y(point), button, true))) {
                buttons.put(event.getButton(), point);
                event.consume();
            }
        }
    }

    /**
     * Releases a tracked button, clamping an active drag to desktop coordinates.
     * @param event local release
     */
    private void releaseButton(MouseEvent event) {
        var previous = buttons.get(event.getButton());
        if (previous != null) {
            var point = mousePoint(event, true);
            if (point == null) {
                point = previous;
            }
            if (submit(new RdpInput.Click(x(point), y(point), button(event.getButton()), false))) {
                buttons.remove(event.getButton());
                event.consume();
            }
        }
    }

    /**
     * Accumulates vertical wheel deltas over the desktop.
     * @param event local scroll
     */
    private void scroll(ScrollEvent event) {
        var position = sceneToLocal(event.getSceneX(), event.getSceneY());
        if (!active || remotePoint(position.getX(), position.getY(), false) == null || event.getDeltaY() == 0) {
            return;
        }
        wheel += event.getDeltaY() * (DETENT / 40.0);
        int delta = (int) Math.clamp(wheel, -14400, 14400);
        if (delta != 0 && submit(new RdpInput.Wheel(delta))) {
            wheel -= delta;
        }
        event.consume();
    }

    /**
     * Converts a JavaFX mouse event to remote desktop coordinates.
     * @param event local mouse event
     * @param clamp whether an active mouse gesture may extend beyond the desktop
     * @return corresponding pixel, or null outside
     */
    private Point2D mousePoint(MouseEvent event, boolean clamp) {
        var local = sceneToLocal(event.getSceneX(), event.getSceneY());
        return remotePoint(local.getX(), local.getY(), clamp);
    }

    /** Releases held input while the session is still eligible to send. */
    private void releaseHeld() {
        clearKeyboard();
        keys.values().forEach(key -> submit(release(key)));
        buttons.forEach((button, point) ->
                submit(new RdpInput.Click(x(point), y(point), button(button), false)));
        keys.clear();
        buttons.clear();
        wheel = 0;
    }

    /** Clears the application keyboard's pending events, if installed. */
    private void clearKeyboard() {
        if (activeAttachment != null && activeAttachment.keyboard != null) {
            activeAttachment.keyboard.clear();
        }
    }

    /**
     * Builds the release that matches an exact queued Scan 1 key.
     * @param key held Scan 1 key
     * @return its release transition
     */
    private static RdpInput.Key release(RdpInput.Key key) {
        return new RdpInput.Key(key.code(), key.prefix(), false);
    }

    /** Synchronizes the locally observed toggle state. */
    private void syncToggles() {
        submit(new RdpInput.Toggles(scrollLock, numLock, capsLock, false));
    }

    /**
     * Queues an input event on the currently attached session.
     * @param event input event from a focused or pointer interaction
     * @return whether it entered the session queue
     */
    private boolean submit(RdpInput event) {
        return acceptsInput()
                && activeAttachment.session.send(event) == RdpSession.Submission.QUEUED;
    }

    /**
     * @return whether input can be submitted to a bound active session
     */
    private boolean acceptsInput() {
        return active && activeAttachment != null && activeAttachment.session != null;
    }

    /**
     * Applies an ordered protocol event on the FX thread.
     * @param event ordered session event
     */
    private void apply(RdpEvent event) {
        switch (event) {
            case RdpEvent.Activated activated -> {
                reset();
                size = activated.desktop();
                int count = Math.multiplyExact(size.width(), size.height());
                desktop = new int[count];
                java.util.Arrays.fill(desktop, 0xff000000);
                display = new PixelBuffer<>(size.width(), size.height(),
                        IntBuffer.wrap(desktop.clone()), PixelFormat.getIntArgbPreInstance());
                image.setImage(new WritableImage(display));
                requestLayout();
                unicode = activated.unicodeInput();
                active = true;
                if (isFocused()) {
                    syncToggles();
                }
            }
            case RdpEvent.Pixels pixels -> {
                if (desktop != null) {
                    int[] data = pixels.argb();
                    for (int row = 0; row < pixels.height(); row++) {
                        System.arraycopy(data, row * pixels.width(), desktop,
                                (pixels.y() + row) * size.width() + pixels.x(), pixels.width());
                    }
                    mark(pixels.x(), pixels.y(), pixels.width(), pixels.height());
                }
            }
            case RdpEvent.Pointer.Position position -> moveSoftwarePointer(new Point2D(position.x(), position.y()));
            case RdpEvent.Pointer.SystemPointer system -> {
                markCursor();
                shape = null;
                andMask = null;
                xorMask = null;
                image.setCursor(system.visible() ? Cursor.DEFAULT : Cursor.NONE);
            }
            case RdpEvent.Pointer.Shape next -> {
                markCursor();
                shape = next;
                andMask = next.andMask();
                xorMask = next.xorRgb();
                image.setCursor(Cursor.NONE);
                markCursor();
            }
            case RdpEvent.Progress progress -> {
                if (progress.stage() == RdpEvent.Stage.SUSPENDED || progress.stage() == RdpEvent.Stage.ACTIVATING) {
                    reset();
                }
            }
            case RdpEvent.Ended ignored -> reset();
        }
    }

    /** Drops the display and all input state associated with the previous activation. */
    private void reset() {
        active = false;
        clearKeyboard();
        keys.clear();
        buttons.clear();
        wheel = 0;
        unicode = false;
        size = null;
        desktop = null;
        display = null;
        viewport = Rectangle2D.EMPTY;
        dirty = null;
        shape = null;
        andMask = null;
        xorMask = null;
        pointer = null;
        image.setImage(null);
        image.setCursor(Cursor.DEFAULT);
    }

    /**
     * Moves the software cursor and invalidates its old and new regions.
     * @param point new origin of the cursor hotspot
     */
    private void moveSoftwarePointer(Point2D point) {
        markCursor();
        pointer = point;
        markCursor();
    }

    /** Marks the current software cursor's visible footprint. */
    private void markCursor() {
        if (shape != null && pointer != null) {
            mark(x(pointer) - shape.hotX(), y(pointer) - shape.hotY(), shape.width(), shape.height());
        }
    }

    /**
     * Adds a clipped rectangle to the pending paint.
     * @param x left coordinate
     * @param y top coordinate
     * @param width rectangle width
     * @param height rectangle height
     */
    private void mark(int x, int y, int width, int height) {
        if (size == null) {
            return;
        }
        int left = Math.max(0, x);
        int top = Math.max(0, y);
        int right = Math.min(size.width(), x + width);
        int bottom = Math.min(size.height(), y + height);
        if (left < right && top < bottom) {
            if (dirty != null) {
                left = Math.min(left, (int) dirty.getMinX());
                top = Math.min(top, (int) dirty.getMinY());
                right = Math.max(right, (int) dirty.getMaxX());
                bottom = Math.max(bottom, (int) dirty.getMaxY());
            }
            dirty = new Rectangle2D(left, top, right - left, bottom - top);
        }
    }

    /** Publishes one combined desktop and cursor paint on the FX thread. */
    private void repaint() {
        if (dirty == null || display == null) {
            return;
        }
        Rectangle2D bounds = dirty;
        dirty = null;
        display.updateBuffer(buffer -> {
            int left = (int) bounds.getMinX();
            int right = (int) bounds.getMaxX();
            int top = (int) bounds.getMinY();
            int bottom = (int) bounds.getMaxY();
            int width = size.width();
            for (int row = top; row < bottom; row++) {
                int offset = row * width + left;
                buffer.getBuffer().put(offset, desktop, offset, right - left);
            }
            if (shape != null && pointer != null) {
                int cursorX = x(pointer) - shape.hotX();
                int cursorY = y(pointer) - shape.hotY();
                for (int row = Math.max(top, cursorY); row < Math.min(bottom, cursorY + shape.height()); row++) {
                    for (int col = Math.max(left, cursorX); col < Math.min(right, cursorX + shape.width()); col++) {
                        int offset = row * width + col;
                        int mask = (row - cursorY) * shape.width() + col - cursorX;
                        int rgb = (desktop[offset] & andMask[mask]) ^ xorMask[mask];
                        buffer.getBuffer().put(offset, 0xff000000 | rgb);
                    }
                }
            }
            return bounds;
        });
    }

    /**
     * Maps a JavaFX mouse button to its RDP equivalent.
     * @param mouse JavaFX button
     * @return corresponding remote button, if supported
     */
    private static RdpInput.Button button(MouseButton mouse) {
        return switch (mouse) {
            case PRIMARY -> RdpInput.Button.PRIMARY;
            case SECONDARY -> RdpInput.Button.SECONDARY;
            case MIDDLE -> RdpInput.Button.MIDDLE;
            default -> null;
        };
    }

    /**
     * Converts the horizontal coordinate to a pixel index.
     * @param point integral remote coordinates
     * @return x coordinate
     */
    private static int x(Point2D point) {
        return (int) point.getX();
    }

    /**
     * Converts the vertical coordinate to a pixel index.
     * @param point integral remote coordinates
     * @return y coordinate
     */
    private static int y(Point2D point) {
        return (int) point.getY();
    }

    /** Receives focused input on the FX thread for an attachment that opts into application mapping. */
    public interface Keyboard {
        /**
         * Handles a key press.
         * @param event local key event
         * @return whether the event was handled
         */
        boolean press(KeyEvent event);

        /**
         * Handles a key release.
         * @param event local key event
         * @return whether the event was handled
         */
        boolean release(KeyEvent event);

        /**
         * Handles typed text.
         * @param event local typed event
         * @return whether the event was handled
         */
        boolean typed(KeyEvent event);

        /**
         * Handles input-method composition and commits.
         * @param event local input-method event
         * @return whether the event was handled
         */
        boolean composed(InputMethodEvent event);

        /** Clears pending input and releases held keys when the activation is still active. */
        void clear();
    }

    /** Result of converting and queuing target-layout text. */
    public enum TargetText {
        /** All requested strokes entered the active session queue. */
        SENT,
        /** At least one character has no direct keystroke on the selected Windows layout. */
        UNREPRESENTABLE,
        /** A held key, input capacity or session lifecycle prevented queuing the complete text. */
        NOT_QUEUED
    }

    /** Sends events from one connection to this view without crossing its FX-thread ownership. */
    public final class Attachment implements Consumer<RdpEvent> {
        /** Maximum pending notifications before back-pressure applies to the reader. */
        private static final int CAPACITY = 256;
        /** Pixel budget shared by the pending queue and the batch being applied on FX. */
        private static final long PIXEL_BYTE_LIMIT = 16L * 1024 * 1024;
        /** Windows keyboard layout carried alongside the session. */
        private final RdpOptions.Layout layout;
        /** Application keyboard policy, or null to retain the built-in policy. */
        private final Keyboard keyboard;
        /** Optional app-level progress handling on the FX thread. */
        private final Consumer<RdpEvent> observer;
        /** Pending desktop and state changes guarded by this attachment. */
        private final ArrayDeque<RdpEvent> pending = new ArrayDeque<>();
        /** Pixel bytes retained in the pending queue, guarded by this attachment. */
        private long pendingPixelBytes;
        /** Pixel bytes charged for the batch currently being applied, guarded by this attachment. */
        private long drainingPixelBytes;
        /** Session owned by the application, read only on FX. */
        private RdpSession session;
        /** Whether a pending drain is scheduled, guarded by this attachment. */
        private boolean scheduled;
        /** Whether this attachment has been retired, guarded by this attachment. */
        private boolean retired;

        /**
         * Creates an event sink for one attempt.
         * @param layout Windows keyboard layout
         * @param keyboard application input policy, or null for the built-in policy
         * @param observer app-level progress consumer
         */
        private Attachment(RdpOptions.Layout layout, Keyboard keyboard, Consumer<RdpEvent> observer) {
            this.layout = layout;
            this.keyboard = keyboard;
            this.observer = observer;
        }

        /**
         * Connects the handle returned by the library to this view on the FX thread.
         * @param connected session handle returned by the client
         */
        public void bind(RdpSession connected) {
            if (activeAttachment != this || session != null) {
                throw new IllegalStateException("RDP attachment is retired or already bound");
            }
            session = Objects.requireNonNull(connected);
        }

        /**
         * Accepts a protocol update on the connection worker. At most one FX drain is scheduled.
         * A terminal update always takes its place after the pending events.
         * @param event stable ordered session event
         * @throws IllegalStateException if called on FX when normal queue capacity is exhausted
         */
        @Override
        public synchronized void accept(RdpEvent event) {
            long bytes = event instanceof RdpEvent.Pixels pixels
                    ? (long) pixels.width() * pixels.height() * Integer.BYTES : 0;
            try {
                while (!retired && !(event instanceof RdpEvent.Ended) && full(bytes)) {
                    if (Platform.isFxApplicationThread()) {
                        throw new IllegalStateException("RDP event backpressure requires a connection worker");
                    }
                    wait();
                }
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return;
            }
            if (retired) {
                return;
            }
            pending.addLast(event);
            pendingPixelBytes += bytes;
            if (!scheduled) {
                scheduled = true;
                Platform.runLater(this::drain);
            }
        }

        /**
         * Allows one large rectangle when no other pixel payload is buffered.
         * @param bytes pixel bytes in the incoming event, or zero for other events
         * @return whether the notification or pixel budget must drain first
         */
        private boolean full(long bytes) {
            long buffered = pendingPixelBytes + drainingPixelBytes;
            return pending.size() >= CAPACITY || (bytes > 0 && buffered > 0 && bytes > PIXEL_BYTE_LIMIT - buffered);
        }

        /** Retires the event sink and frees any producer waiting for the FX thread. */
        private synchronized void retire() {
            retired = true;
            pending.clear();
            pendingPixelBytes = 0;
            notifyAll();
        }

        /** Drains one bounded batch on FX and schedules another batch if updates arrive. */
        private void drain() {
            ArrayDeque<RdpEvent> batch;
            long batchBytes;
            synchronized (this) {
                batch = new ArrayDeque<>(pending);
                pending.clear();
                batchBytes = pendingPixelBytes;
                drainingPixelBytes += batchBytes;
                pendingPixelBytes = 0;
                scheduled = false;
                notifyAll();
            }
            try {
                while (!batch.isEmpty()) {
                    if (activeAttachment != this) {
                        return;
                    }
                    var event = batch.removeFirst();
                    apply(event);
                    if (!(event instanceof RdpEvent.Pixels || event instanceof RdpEvent.Pointer)) {
                        observer.accept(event);
                    }
                }
                repaint();
            } finally {
                synchronized (this) {
                    drainingPixelBytes -= batchBytes;
                    notifyAll();
                }
            }
        }
    }
}
