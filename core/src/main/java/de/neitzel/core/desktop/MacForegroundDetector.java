package de.neitzel.core.desktop;

import org.jspecify.annotations.Nullable;

import com.sun.jna.*;
import com.sun.jna.ptr.PointerByReference;
import java.util.ArrayList;
import java.util.List;

/** AppKit application identity and optional Accessibility window observations, without prompting. */
final class MacForegroundDetector implements ForegroundDetector {

    /** Creates an instance of {@code MacForegroundDetector}. */
    MacForegroundDetector() {}

    /** Objective-C runtime used to send messages to Cocoa objects. */
    private final NativeLibrary objc = NativeLibrary.getInstance("objc");
    /** Native AppKit library used for application discovery. */
    @SuppressWarnings("unused") private final NativeLibrary appkit = NativeLibrary.getInstance("/System/Library/Frameworks/AppKit.framework/AppKit");
    /** Objective-C message dispatch function. */
    private final Function message = objc.getFunction("objc_msgSend");
    /** Core Foundation bindings used to inspect returned native values. */
    private final CoreFoundation cf = Native.load("/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation", CoreFoundation.class);
    /** Accessibility bindings used for focused-window observations. */
    private final Accessibility ax = Native.load("/System/Library/Frameworks/ApplicationServices.framework/ApplicationServices", Accessibility.class);
    /** Core Foundation encoding identifier for UTF-8 conversion. */
    private static final int UTF8 = 0x08000100;
    /** Diagnostic shown when Accessibility permission restricts a window observation. */
    private static final String PERMISSION = "Window details unavailable. To enable them, open System Settings > Privacy & Security > Accessibility and allow this application. Application rules remain available.";

    /** JNA mapping for the Core Foundation object and string operations used during desktop observation. */
    interface CoreFoundation extends Library {
        /**
         * Converts a native byte string to a Core Foundation string owned by the caller.
         *
         * @param allocator Core Foundation allocator for the created string
         * @param value text to encode in the new Core Foundation string
         * @param encoding character encoding used for the supplied bytes
         * @return native reference to the newly allocated string
         */
        @Nullable Pointer CFStringCreateWithCString(@Nullable Pointer allocator, String value, int encoding);
        /**
         * Copies a Core Foundation string into the supplied native buffer.
         *
         * @param value Core Foundation string to copy into the caller's buffer
         * @param buffer destination receiving the native character data
         * @param size capacity of the destination buffer in bytes, including room for the terminating zero
         * @param encoding character encoding to use for the output bytes
         * @return native success flag indicating whether the buffer contains the complete string
         */
        byte CFStringGetCString(Pointer value, byte[] buffer, long size, int encoding);
        /**
         * Reads the runtime type identifier of a Core Foundation object.
         *
         * @param value Core Foundation object whose runtime type is requested
         * @return the runtime type identifier of a Core Foundation object
         */
        long CFGetTypeID(Pointer value);
        /**
         * Reads the Core Foundation hash for a native object.
         *
         * @param value Core Foundation object whose native hash is requested
         * @return the Core Foundation hash for a native object
         */
        long CFHash(Pointer value);
        /**
         * Identifies Core Foundation string values during native type checks.
         *
         * @return native type identifier shared by Core Foundation strings
         */
        long CFStringGetTypeID();
        /**
         * Reads the number of entries in a Core Foundation array.
         *
         * @param value Core Foundation array being inspected
         * @return the number of entries in a Core Foundation array
         */
        long CFArrayGetCount(Pointer value);
        /**
         * Borrows an element from the native array by its zero-based position.
         *
         * @param value Core Foundation array being inspected
         * @param index zero-based position within the ordered items
         * @return borrowed reference at the requested array position
         */
        Pointer CFArrayGetValueAtIndex(Pointer value, long index);
        /**
         * Balances ownership of a Core Foundation object acquired by the caller.
         *
         * @param value owned Core Foundation reference to release
         */
        void CFRelease(Pointer value);
    }
    /** JNA mapping for reading application and window attributes through macOS Accessibility. */
    interface Accessibility extends Library {
        /**
         * Checks whether the current process has macOS Accessibility permission.
         *
         * @return native flag indicating whether this process has Accessibility permission
         */
        byte AXIsProcessTrusted();
        /**
         * Creates an Accessibility application handle for a process identifier.
         *
         * @param pid operating-system process identifier at observation time
         * @return an owned application {@code AXUIElementRef} that the caller must release
         */
        @Nullable Pointer AXUIElementCreateApplication(int pid);
        /**
         * Bounds how long an Accessibility request to the target may block.
         *
         * @param value JNA pointer to the {@code AXUIElementRef} whose messaging timeout is being set
         * @param timeout messaging timeout in seconds
         * @return Accessibility error code, zero on success
         */
        int AXUIElementSetMessagingTimeout(Pointer value, float timeout);
        /**
         * Reads a native Accessibility attribute and transfers ownership of the returned object.
         *
         * @param value JNA pointer to the {@code AXUIElementRef} to query
         * @param attribute Core Foundation string naming the requested Accessibility attribute
         * @param result output pointer receiving an owned attribute value on success
         * @return Accessibility error code, zero on success
         */
        int AXUIElementCopyAttributeValue(Pointer value, Pointer attribute, PointerByReference result);
    }

    /**
     * Looks up an Objective-C class by its runtime name.
     *
     * @param name registered Objective-C class name
     * @return Objective-C runtime handle of the named class
     */
    private Pointer cls(String name) { return objc.getFunction("objc_getClass").invokePointer(new Object[]{name}); }
    /**
     * Resolves an Objective-C message selector.
     *
     * @param name Objective-C selector spelling, including any argument colons
     * @return an Objective-C message selector
     */
    private Pointer selector(String name) { return objc.getFunction("sel_registerName").invokePointer(new Object[]{name}); }
    /**
     * Dispatches an Objective-C message to a native receiver.
     *
     * @param target Objective-C object or class receiving the message
     * @param method Objective-C selector name to dispatch
     * @param args native message arguments following the receiver and selector
     * @return native result of dispatching the selector
     */
    private @Nullable Pointer send(@Nullable Pointer target, String method, Object... args) { return message.invokePointer(arguments(target, method, args)); }
    /**
     * Converts an Objective-C numeric result to its Java representation.
     *
     * @param target Objective-C object or class receiving the message
     * @param method Objective-C selector name to dispatch
     * @return numeric return value of the native message
     */
    private long number(@Nullable Pointer target, String method) { return message.invokeLong(arguments(target, method)); }
    /**
     * Prepares native message arguments for the Objective-C runtime.
     *
     * @param target Objective-C object or class receiving the message
     * @param method Objective-C selector name to dispatch
     * @param args native message arguments following the receiver and selector
     * @return native call arguments starting with the receiver and selector
     */
    private @Nullable Object[] arguments(@Nullable Pointer target, String method, Object... args) {
        @Nullable Object[] all = new @Nullable Object[args.length + 2]; all[0] = target; all[1] = selector(method); System.arraycopy(args, 0, all, 2, args.length); return all;
    }
    /**
     * Converts the native string result for use in an observation.
     *
     * @param value native string object whose UTF-8 representation is requested
     * @return decoded text, or null if the object or its UTF-8 representation is unavailable
     */
    private @Nullable String string(@Nullable Pointer value) {
        if (value == null) return null;
        Pointer bytes = send(value, "UTF8String"); return bytes == null ? null : bytes.getString(0, "UTF-8");
    }
    /**
     * Creates an autorelease pool for the native observation.
     *
     * @return an autorelease pool for the native observation
     */
    private @Nullable Pointer pool() { return send(send(cls("NSAutoreleasePool"), "alloc"), "init"); }
    /**
     * Drains the observation's Objective-C autorelease pool.
     *
     * @param pool autorelease pool to drain after the native observation
     */
    private void releasePool(@Nullable Pointer pool) { message.invokeVoid(arguments(pool, "drain")); }
    /**
     * Converts a running application into a stable identity and transient process details.
     *
     * @param app JNA pointer to the observed {@code NSRunningApplication}, or null
     * @return observed application identity, or null if the process has no usable bundle identifier
     */
    private @Nullable Application application(@Nullable Pointer app) {
        if (app == null) return null;
        String identity = string(send(app, "bundleIdentifier"));
        if (identity == null || identity.isBlank()) return null;
        String name = string(send(app, "localizedName"));
        return new Application("macos.bundleId", identity, name == null ? identity : name, number(app, "processIdentifier"));
    }
    /**
     * Reads a named Accessibility attribute from a native element.
     *
     * @param element JNA pointer to the {@code AXUIElementRef} whose attribute is requested
     * @param name Accessibility attribute name, such as {@code AXTitle}
     * @return owned Core Foundation reference to release after use, or null if the request fails
     */
    private @Nullable Pointer attribute(Pointer element, String name) {
        Pointer key = cf.CFStringCreateWithCString(null, name, UTF8);
        if (key == null) return null;
        try {
            PointerByReference result = new PointerByReference();
            return ax.AXUIElementCopyAttributeValue(element, key, result) == 0 ? result.getValue() : null;
        } finally { cf.CFRelease(key); }
    }
    /**
     * Reads the accessible title of a native window.
     *
     * @param element JNA pointer to the native window’s {@code AXUIElementRef}
     * @return decoded window title, or null when the attribute is unavailable, is not a string,
     *         or cannot be copied into the UTF-8 buffer
     */
    private @Nullable String title(Pointer element) {
        Pointer value = attribute(element, "AXTitle");
        if (value == null) return null;
        try {
            if (cf.CFGetTypeID(value) != cf.CFStringGetTypeID()) return null;
            byte[] bytes = new byte[16384];
            return cf.CFStringGetCString(value, bytes, bytes.length, UTF8) != 0 ? Native.toString(bytes, "UTF-8") : null;
        } finally { cf.CFRelease(value); }
    }
    /**
     * Looks up the focused window through the application's Accessibility element.
     *
     * @param app observed application whose process identifier selects the Accessibility element
     * @return focused window, or null if the application, permission or focused window is unavailable
     */
    private @Nullable Window focusedWindow(@Nullable Application app) {
        if (app == null || ax.AXIsProcessTrusted() == 0) return null;
        Pointer element = ax.AXUIElementCreateApplication((int)app.processId());
        if (element == null) return null;
        try {
            ax.AXUIElementSetMessagingTimeout(element, .10f);
            Pointer window = attribute(element, "AXFocusedWindow");
            if (window == null) return null;
            try { return new Window("ax:" + app.processId() + ":" + cf.CFHash(window), app, title(window)); }
            finally { cf.CFRelease(window); }
        } finally { cf.CFRelease(element); }
    }

    /**
     * Observes the frontmost AppKit application and queries its focused Accessibility window.
     *
     * @return application and window observations with a diagnostic when window details are unavailable
     */
    public Snapshot snapshot() {
        Pointer pool = pool();
        try {
            Application app = application(send(send(cls("NSWorkspace"), "sharedWorkspace"), "frontmostApplication"));
            Window window = focusedWindow(app);
            String limitation = "";
            if (app != null && (window == null || window.title() == null))
                limitation = ax.AXIsProcessTrusted() == 0 ? PERMISSION : "The active application does not expose its focused window or title.";
            return new Snapshot(app, window, true, limitation);
        } finally { releasePool(pool); }
    }

    /**
     * Enumerates applications and windows together so callers can present a manual selection.
     *
     * @return observed applications and windows with their availability status
     */
    public Inventory inventory() {
        Pointer pool = pool();
        try {
            List<Application> apps = new ArrayList<>(); List<Window> windows = new ArrayList<>();
            Pointer running = send(send(cls("NSWorkspace"), "sharedWorkspace"), "runningApplications");
            long count = number(running, "count");
            boolean trusted = ax.AXIsProcessTrusted() != 0;
            for (long i = 0; i < count; i++) {
                Pointer nativeApp = send(running, "objectAtIndex:", new NativeLong(i));
                if (number(nativeApp, "activationPolicy") != 0) continue;
                Application app = application(nativeApp); if (app == null) continue; apps.add(app);
                if (!trusted) continue;
                Pointer element = ax.AXUIElementCreateApplication((int)app.processId());
                if (element == null) continue;
                try {
                    ax.AXUIElementSetMessagingTimeout(element, .05f);
                    Pointer values = attribute(element, "AXWindows");
                    if (values == null) continue;
                    try {
                        long size = cf.CFArrayGetCount(values);
                        for (long j = 0; j < size; j++) {
                            Pointer window = cf.CFArrayGetValueAtIndex(values, j);
                            windows.add(new Window("ax:" + app.processId() + ":" + cf.CFHash(window), app, title(window)));
                        }
                    } finally { cf.CFRelease(values); }
                } finally { cf.CFRelease(element); }
            }
            return new Inventory(apps, windows, true, trusted ? "" : PERMISSION);
        } finally { releasePool(pool); }
    }
}
