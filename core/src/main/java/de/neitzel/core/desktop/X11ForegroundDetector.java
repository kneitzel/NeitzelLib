package de.neitzel.core.desktop;

import org.jspecify.annotations.Nullable;

import com.sun.jna.*;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.NativeLongByReference;
import com.sun.jna.ptr.PointerByReference;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** EWMH on a private X connection. Never selected merely because XWayland exports DISPLAY. */
final class X11ForegroundDetector implements ForegroundDetector {
    /** Receives protocol errors raised during an X11 observation. */
    interface XErrorHandler extends Callback {
        /**
         * Receives an Xlib error from the active native query.
         *
         * @param display native connection to the X display
         * @param event input or lifecycle event delivered to the handler
         * @return native Xlib callback result
         */
        int invoke(Pointer display, Pointer event); }
    /** JNA mapping for querying the active X11 display, its root window and window properties. */
    interface X11 extends Library {
        /**
         * Opens a client connection to the named X11 display.
         *
         * @param name X display name, or null to use the process default
         * @return display connection handle, or a null handle if the connection failed
         */
        @Nullable Pointer XOpenDisplay(String name);
        /**
         * Releases the connection to the X server.
         *
         * @param display native connection to the X display
         * @return Xlib status code for the native operation
         */
        int XCloseDisplay(Pointer display);
        /**
         * Reads the root window of the default X screen.
         *
         * @param display native connection to the X display
         * @return the root window of the default X screen
         */
        NativeLong XDefaultRootWindow(Pointer display);
        /**
         * Looks up an X11 property atom by name.
         *
         * @param display native connection to the X display
         * @param name atom name to look up on the display
         * @param onlyIfExists Xlib Bool, 1 to return only an existing atom or 0 to create it
         * @return native atom identifier, or None when lookup cannot find an existing one
         */
        NativeLong XInternAtom(Pointer display, String name, int onlyIfExists);
        /**
         * Reads property metadata and data from an X11 window.
         *
         * @param display native connection to the X display
         * @param window window associated with the operation
         * @param property named attribute or observable endpoint used in the operation
         * @param offset zero-based position of the first requested entry
         * @param length maximum number of elements to read
         * @param delete Xlib Bool, 1 to remove the property after reading or 0 to retain it
         * @param type kind of value expected by the caller
         * @param actualType receives the type atom returned by Xlib
         * @param format representation of the encoded data
         * @param count number of matching or collected entries
         * @param remaining receives the number of unread bytes reported by Xlib
         * @param data receives the Xlib-owned property data, or null when no bytes are returned
         * @return Xlib status code, with zero indicating success
         */
        int XGetWindowProperty(Pointer display, NativeLong window, NativeLong property, NativeLong offset,
                NativeLong length, int delete, NativeLong type, NativeLongByReference actualType,
                IntByReference format, NativeLongByReference count, NativeLongByReference remaining, PointerByReference data);
        /**
         * Releases memory allocated by Xlib.
         *
         * @param value memory returned by Xlib and owned by the caller
         * @return Xlib status code for the native operation
         */
        int XFree(Pointer value);
        /**
         * Installs an Xlib error callback and returns the previous handler.
         *
         * @param handler callback invoked when the event occurs
         * @return previous Xlib error handler
         */
        @Nullable Pointer XSetErrorHandler(@Nullable XErrorHandler handler);
    }
    /** Xlib bindings used by this display connection. */
    private final X11 x = Native.load("X11", X11.class);
    /** Name of the X11 display selected from the environment. */
    private final String displayName;
    /** Serializes changes to the process-wide Xlib error handler. */
    private static final Object ERROR_LOCK = new Object();

    /**
     * Creates the x11 foreground detector with X11 display to open for observation.
     *
     * @param displayName X11 display to open for observation
     */
    X11ForegroundDetector(String displayName) { this.displayName = displayName; }

    /**
     * Native X11 property payload decoded according to its format.
     *
     * @param format representation of the encoded data
     * @param bytes encoded content read from native memory or storage
     * @param numbers numeric words returned by an X11 property query
     */
    private record Property(int format, byte @Nullable [] bytes, long @Nullable [] numbers) { }
    /**
     * Reads an atom's property from the specified X window.
     *
     * @param display live X11 connection
     * @param window window associated with the operation
     * @param name X11 window property name to resolve as an atom
     * @return an atom's property from the specified X window
     */
    private @Nullable Property property(Pointer display, long window, String name) {
        // Xlib encodes its Bool argument on the wire, where True is 1. JNA maps Java true to -1.
        NativeLong atom = x.XInternAtom(display, name, 1);
        if (atom.longValue() == 0) return null;
        NativeLongByReference actual = new NativeLongByReference(), count = new NativeLongByReference(), remaining = new NativeLongByReference();
        IntByReference format = new IntByReference(); PointerByReference data = new PointerByReference();
        int result = x.XGetWindowProperty(display, new NativeLong(window), atom, new NativeLong(0), new NativeLong(4096), 0,
                new NativeLong(0), actual, format, count, remaining, data);
        Pointer bytes = data.getValue();
        if (bytes == null) return null;
        try {
            if (result != 0 || remaining.getValue().longValue() != 0) return null;
            int size = (int)Math.min(count.getValue().longValue(), 16384);
            if (format.getValue() == 8) return new Property(8, bytes.getByteArray(0, size), null);
            if (format.getValue() == 32) {
                long[] values = new long[size];
                for (int i = 0; i < size; i++) values[i] = bytes.getNativeLong((long)i * NativeLong.SIZE).longValue();
                return new Property(32, null, values);
            }
            return null;
        } finally { x.XFree(bytes); }
    }
    /**
     * Decodes text from the native X11 window property.
     *
     * @param display live X11 connection
     * @param window window associated with the operation
     * @param name X11 window property name to resolve as an atom
     * @param encoding character encoding used for the supplied bytes
     * @return decoded text from the requested X11 property
     */
    private @Nullable String text(Pointer display, long window, String name, java.nio.charset.Charset encoding) {
        Property value = property(display, window, name);
        if (value == null || value.bytes == null) return null;
        int size = value.bytes.length; while (size > 0 && value.bytes[size - 1] == 0) size--;
        return new String(value.bytes, 0, size, encoding);
    }
    /**
     * Decodes the numeric values of an X11 window property.
     *
     * @param display live X11 connection
     * @param window window associated with the operation
     * @param name X11 window property name to resolve as an atom
     * @return numeric values from the requested window property
     */
    private long[] numbers(Pointer display, long window, String name) {
        Property value = property(display, window, name); return value == null || value.numbers == null ? new long[0] : value.numbers;
    }
    /**
     * Builds a desktop observation from an X11 window and its owning application.
     *
     * @param display live X11 connection
     * @param id identifier used to look up this entry
     * @return a desktop observation from an X11 window and its owning application
     */
    private @Nullable Window window(Pointer display, long id) {
        if (id == 0) return null;
        String wmClass = text(display, id, "WM_CLASS", StandardCharsets.ISO_8859_1);
        if (wmClass == null || wmClass.isBlank()) return null;
        int split = wmClass.indexOf('\0');
        String identity = split >= 0 ? wmClass.substring(split + 1) : wmClass;
        if (identity.isBlank()) return null;
        long[] pid = numbers(display, id, "_NET_WM_PID");
        Application app = new Application("x11.wmClass", identity, identity, pid.length == 0 ? -1 : pid[0]);
        String title = text(display, id, "_NET_WM_NAME", StandardCharsets.UTF_8);
        if (title == null) title = text(display, id, "WM_NAME", StandardCharsets.ISO_8859_1);
        return new Window("x11:" + Long.toUnsignedString(id), app, title);
    }
    /**
     * Runs a native observation with a connection to the X display.
     *
     * @param <T> element type handled by this operation
     * @param operation operation to execute when the caller is ready
     * @param unavailable outcome to use if native observation cannot complete
     * @return result of the supplied observation on the active X connection
     */
    private <T> T connected(java.util.function.Function<Pointer, T> operation, T unavailable) {
        synchronized (ERROR_LOCK) {
            Pointer display = x.XOpenDisplay(displayName);
            if (display == null) return unavailable;
            // A window can disappear between enumeration and a property request. Preserve the
            // process's handler for other displays and suppress errors only on our private display.
            @Nullable Pointer[] previous = {null};
            XErrorHandler handler = (connection, event) -> {
                if (connection.equals(display) || previous[0] == null) return 0;
                return Function.getFunction(previous[0]).invokeInt(new Object[]{connection, event});
            };
            previous[0] = x.XSetErrorHandler(handler);
            try { return operation.apply(display); }
            finally {
                x.XCloseDisplay(display);
                XErrorHandler restore = previous[0] == null ? null : (XErrorHandler)CallbackReference.getCallback(XErrorHandler.class, previous[0]);
                x.XSetErrorHandler(restore);
                java.lang.ref.Reference.reachabilityFence(handler);
            }
        }
    }
    /**
     * Captures the current state for use independently of later changes.
     *
     * @return the current state for use independently of later changes
     */
    public Snapshot snapshot() {
        return connected(display -> {
            long root = x.XDefaultRootWindow(display).longValue();
            Property active = property(display, root, "_NET_ACTIVE_WINDOW");
            if (active == null || active.numbers == null) return new Snapshot(null, null, false, "The X11 window manager does not expose foreground context.");
            Window window = active.numbers.length == 0 ? null : window(display, active.numbers[0]);
            return new Snapshot(window == null ? null : window.application(), window, true, "");
        }, new Snapshot(null, null, false, "Cannot connect to the X11 display."));
    }
    /**
     * Enumerates applications and windows together so callers can present a manual selection.
     *
     * @return observed applications and windows with their availability status
     */
    public Inventory inventory() {
        return connected(display -> {
            long root = x.XDefaultRootWindow(display).longValue();
            Property clients = property(display, root, "_NET_CLIENT_LIST");
            if (clients == null || clients.numbers == null) return new Inventory(List.of(), List.of(), false, "The X11 window manager does not expose a window list.");
            List<Window> windows = new ArrayList<>(); var apps = new LinkedHashMap<String, Application>();
            for (long id : clients.numbers) {
                Window window = window(display, id);
                if (window != null) { windows.add(window); apps.putIfAbsent(window.application().identity(), window.application()); }
            }
            return new Inventory(new ArrayList<>(apps.values()), windows, true, "");
        }, new Inventory(List.of(), List.of(), false, "Cannot connect to the X11 display."));
    }
}
