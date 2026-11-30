package de.neitzel.fx.docking;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.util.Locale;

/** Narrow, read-only native mouse state. Unknown input state never means release. */
final class NativeMouseButtons {

    /** Native mouse button detection diagnostics. */
    private static final Logger log = LoggerFactory.getLogger(NativeMouseButtons.class);

    /** Classifies native button state, including cases where it cannot be observed. */
    enum State {
        /** The native input backend reports a pressed mouse button. */
        DOWN,
        /** The native input backend reports a released mouse button. */
        UP,
        /** The native backend could not determine button state. */
        UNKNOWN }
    /** Samples the native mouse-button state without depending on JavaFX drag events. */
    @FunctionalInterface private interface Query {
        /**
         * Queries the platform for the current native mouse-button state.
         *
         * @return pressed, released or unknown native button state
         * @throws Throwable if execution reports a failure
         */
        State sample() throws Throwable; }
    /** Records failure of the native mouse-button probe. */
    private static boolean failed;

    /** Creates a native mouse buttons instance. */
    private NativeMouseButtons() { }

    /** Provides the platform-specific native mouse-button query. */
    private static final class Backend {

        /** Creates an instance of {@code Backend}. */
        private Backend() {}

        /** Shared native mouse-button query selected for the current platform. */
        private static final Query QUERY = create();
    }

    /** Called on the JavaFX thread by floating-window geometry trackers.
     * @return pressed, released or unknown native button state
     */
    static State state() {
        if (failed || Backend.QUERY == null) return State.UNKNOWN;
        try {
            return Backend.QUERY.sample();
        } catch (Throwable failure) {
            if (failure instanceof Error error) throw error;
            failed = true;
            log.warn("Native mouse state failed; floating-window geometry remains at its last committed bounds", failure);
            return State.UNKNOWN;
        }
    }

    /**
     * Chooses the native mouse observation for the host platform.
     *
     * @return the native mouse observation for the host platform
     */
    private static Query create() {
        try {
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            if (os.contains("mac")) return mac();
            if (os.contains("win")) return windows();
            if (os.contains("linux") && !present("WAYLAND_DISPLAY")
                    && !"wayland".equalsIgnoreCase(System.getenv("XDG_SESSION_TYPE"))
                    && !"wayland".equalsIgnoreCase(System.getenv("GDK_BACKEND")) && present("DISPLAY")) return x11();
            log.warn("Native mouse-state observation is unavailable for this desktop backend; floating-window bounds remain committed");
        } catch (RuntimeException | LinkageError failure) {
            log.warn("Native mouse-state observation is unavailable; enable native access for the library module. Floating-window bounds remain committed", failure);
        } catch (Throwable failure) {
            if (failure instanceof Error error) throw error;
            log.warn("Native mouse-state initialization failed; floating-window bounds remain committed", failure);
        }
        return null;
    }

    /**
     * Checks whether the native backend is available for sampling.
     *
     * @param name environment variable name to inspect
     * @return whether the native backend is available for sampling
     */
    private static boolean present(String name) {
        String value = System.getenv(name);
        return value != null && !value.isBlank();
    }

    /**
     * Obtains native button state using the platform's desktop API.
     *
     * @return native button state using the platform's desktop API
     */
    private static Query mac() {
        Linker linker = Linker.nativeLinker();
        if (!ValueLayout.JAVA_BOOLEAN.equals(linker.canonicalLayouts().get("bool"))) {
            throw new IllegalStateException("Unsupported CoreGraphics bool ABI");
        }
        // The String overload also loads frameworks supplied only by the macOS dyld cache.
        SymbolLookup library = SymbolLookup.libraryLookup(
                "/System/Library/Frameworks/CoreGraphics.framework/CoreGraphics", Arena.global());
        MethodHandle button = linker.downcallHandle(library.findOrThrow("CGEventSourceButtonState"),
                FunctionDescriptor.of(ValueLayout.JAVA_BOOLEAN, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
        return () -> {
            // Combined-session state includes accessibility and posted input; check both primary mappings and middle.
            for (int number = 0; number <= 2; number++) {
                if ((boolean) button.invokeExact(0, number)) return State.DOWN;
            }
            return State.UP;
        };
    }

    /**
     * Obtains native button state using the platform's desktop API.
     *
     * @return native button state using the platform's desktop API
     */
    private static Query windows() {
        Linker linker = Linker.nativeLinker();
        SymbolLookup library = SymbolLookup.libraryLookup("user32.dll", Arena.global());
        MethodHandle button = linker.downcallHandle(library.findOrThrow("GetAsyncKeyState"),
                FunctionDescriptor.of(ValueLayout.JAVA_SHORT, ValueLayout.JAVA_INT));
        MethodHandle foreground = linker.downcallHandle(library.findOrThrow("GetForegroundWindow"),
                FunctionDescriptor.of(ValueLayout.ADDRESS));
        MethodHandle owner = linker.downcallHandle(library.findOrThrow("GetWindowThreadProcessId"),
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        return () -> {
            // Physical buttons, including swapped primary buttons and the two extra buttons.
            for (int key : new int[] {1, 2, 4, 5, 6}) {
                if ((short) button.invokeExact(key) < 0) return State.DOWN;
            }
            // A zero key state can mean inaccessible input. Accept up only for our foreground process.
            MemorySegment window = (MemorySegment) foreground.invokeExact();
            if (window.equals(MemorySegment.NULL)) return State.UNKNOWN;
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment process = arena.allocate(ValueLayout.JAVA_INT);
                int thread = (int) owner.invokeExact(window, process);
                return thread != 0 && Integer.toUnsignedLong(process.get(ValueLayout.JAVA_INT, 0)) == ProcessHandle.current().pid()
                        ? State.UP : State.UNKNOWN;
            }
        };
    }

    /** Both shutdown and sampling hold this monitor before accessing the display. */
    private static final class X11ConnectionState {

        /** Creates an instance of {@code X11ConnectionState}. */
        private X11ConnectionState() {}

        /** Set after the owner releases its resources. */
        private boolean closed;
    }

    /**
     * Obtains native button state using the platform's desktop API.
     *
     * @return native button state using the platform's desktop API
     * @throws Throwable if execution reports a failure
     */
    private static Query x11() throws Throwable {
        Linker linker = Linker.nativeLinker();
        if (!ValueLayout.JAVA_LONG.equals(linker.canonicalLayouts().get("long"))) {
            throw new IllegalStateException("Unsupported X11 Window ABI");
        }
        SymbolLookup library = SymbolLookup.libraryLookup("libX11.so.6", Arena.global());
        MethodHandle open = linker.downcallHandle(library.findOrThrow("XOpenDisplay"),
                FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        MethodHandle root = linker.downcallHandle(library.findOrThrow("XDefaultRootWindow"),
                FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
        MethodHandle query = linker.downcallHandle(library.findOrThrow("XQueryPointer"),
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG,
                        ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS,
                        ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        MethodHandle close = linker.downcallHandle(library.findOrThrow("XCloseDisplay"),
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
        X11ConnectionState connection = new X11ConnectionState();
        MemorySegment display = (MemorySegment) open.invokeExact(MemorySegment.NULL);
        if (display.equals(MemorySegment.NULL)) throw new IllegalStateException("Cannot open the X11 display");
        try {
            long rootWindow = (long) root.invokeExact(display);
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                synchronized (connection) {
                    if (connection.closed) return;
                    connection.closed = true;
                    try { int ignored = (int) close.invokeExact(display); }
                    catch (Throwable failure) {
                        if (failure instanceof Error error) throw error;
                        log.debug("Closing native mouse-state X11 connection failed", failure);
                    }
                }
            }, "docking-mouse-state-cleanup"));
            return () -> {
                synchronized (connection) {
                    if (connection.closed) return State.UNKNOWN;
                    try (Arena arena = Arena.ofConfined()) {
                        MemorySegment rootResult = arena.allocate(ValueLayout.JAVA_LONG);
                        MemorySegment child = arena.allocate(ValueLayout.JAVA_LONG);
                        MemorySegment rootX = arena.allocate(ValueLayout.JAVA_INT);
                        MemorySegment rootY = arena.allocate(ValueLayout.JAVA_INT);
                        MemorySegment windowX = arena.allocate(ValueLayout.JAVA_INT);
                        MemorySegment windowY = arena.allocate(ValueLayout.JAVA_INT);
                        MemorySegment mask = arena.allocate(ValueLayout.JAVA_INT);
                        int valid = (int) query.invokeExact(display, rootWindow, rootResult, child,
                                rootX, rootY, windowX, windowY, mask);
                        if (valid == 0) return State.UNKNOWN;
                        return (mask.get(ValueLayout.JAVA_INT, 0) & 0x1f00) != 0 ? State.DOWN : State.UP;
                    }
                }
            };
        } catch (Throwable failure) {
            synchronized (connection) {
                if (!connection.closed) {
                    connection.closed = true;
                    try { int ignored = (int) close.invokeExact(display); }
                    catch (Throwable cleanup) {
                        if (cleanup != failure) failure.addSuppressed(cleanup);
                    }
                }
            }
            throw failure;
        }
    }
}
