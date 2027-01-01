package de.neitzel.core.desktop;

import org.jspecify.annotations.Nullable;

import com.sun.jna.*;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.StdCallLibrary;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

/** Win32 top-level windows; unavailable process identity is never replaced by a guessed name. */
final class WindowsForegroundDetector implements ForegroundDetector {

    /** Creates an instance of {@code WindowsForegroundDetector}. */
    WindowsForegroundDetector() {}

    /** Receives each top-level window enumerated by Windows. */
    interface WindowCallback extends StdCallLibrary.StdCallCallback {
        /**
         * Receives the enumerated native window through the JNA callback.
         *
         * @param window window associated with the operation
         * @param data source content used to construct the result
         * @return whether Windows should continue enumeration
         */
        boolean invoke(Pointer window, @Nullable Pointer data); }
    /** Maps the Windows APIs used to locate windows and their owning processes. */
    interface User32 extends StdCallLibrary {
        /**
         * Reads the native handle of the window in the foreground.
         *
         * @return the native handle of the window in the foreground
         */
        @Nullable Pointer GetForegroundWindow();
        /**
         * Obtains the process identifier associated with a window handle.
         *
         * @param window window associated with the operation
         * @param pid operating-system process identifier at observation time
         * @return the process identifier associated with a window handle
         */
        int GetWindowThreadProcessId(Pointer window, IntByReference pid);
        /**
         * Copies a window caption into a UTF-16 buffer.
         *
         * @param window window associated with the operation
         * @param text characters read or displayed by the operation
         * @param size number of entries or dimensions requested by the caller
         * @return number of UTF-16 characters copied, excluding the terminator
         */
        int GetWindowTextW(Pointer window, char[] text, int size);
        /**
         * Tests the visibility flag on a native window.
         *
         * @param window window associated with the operation
         * @return the visibility flag on a native window
         */
        boolean IsWindowVisible(Pointer window);
        /**
         * Enumerates top-level windows through the supplied native callback.
         *
         * @param callback callback invoked when the event occurs
         * @param data source content used to construct the result
         * @return whether the enumeration completed successfully
         */
        boolean EnumWindows(WindowCallback callback, @Nullable Pointer data);
    }
    /** Maps the process-handle operations needed to resolve executable identities on Windows. */
    interface Kernel32 extends StdCallLibrary {
        /**
         * Opens the process with the requested access rights.
         *
         * @param access requested Windows process access rights
         * @param inherit whether the returned handle can be inherited by a child process
         * @param pid operating-system process identifier at observation time
         * @return opened native handle, or a null handle on failure
         */
        @Nullable Pointer OpenProcess(int access, boolean inherit, int pid);
        /**
         * Copies the full executable image path for a process into a wide-character buffer.
         *
         * @param process native process handle used for the executable-path query
         * @param flags native API options for the requested query
         * @param path location or hierarchy used to identify the target
         * @param size number of entries or dimensions requested by the caller
         * @return whether the executable path was written to the supplied buffer
         */
        boolean QueryFullProcessImageNameW(Pointer process, int flags, char[] path, IntByReference size);
        /**
         * Releases a Windows kernel handle held by the detector.
         *
         * @param handle native resource identifier used by the operating system
         * @return whether the native handle was closed successfully
         */
        boolean CloseHandle(Pointer handle);
    }
    /** User32 bindings for top-level window discovery. */
    private final User32 user = Native.load("user32", User32.class);
    /** Kernel32 bindings for process-handle queries. */
    private final Kernel32 kernel = Native.load("kernel32", Kernel32.class);

    /**
     * Reads the handle, owning process and available caption for a window.
     *
     * @param handle native resource identifier used by the operating system
     * @return the handle, owning process and available caption for a window
     */
    private @Nullable Window window(@Nullable Pointer handle) {
        if (handle == null) return null;
        IntByReference pid = new IntByReference(); user.GetWindowThreadProcessId(handle, pid);
        Pointer process = kernel.OpenProcess(0x1000, false, pid.getValue());
        if (process == null) return null;
        String path;
        try {
            char[] value = new char[32768]; IntByReference size = new IntByReference(value.length);
            if (!kernel.QueryFullProcessImageNameW(process, 0, value, size)) return null;
            path = new String(value, 0, size.getValue());
        } finally { kernel.CloseHandle(process); }
        // A generic host executable does not identify the packaged application it is displaying.
        if (path.toLowerCase(Locale.ROOT).endsWith("\\applicationframehost.exe")) return null;
        int slash = path.lastIndexOf('\\');
        Application app = new Application("windows.exe", path.toLowerCase(Locale.ROOT), path.substring(slash + 1), Integer.toUnsignedLong(pid.getValue()));
        char[] text = new char[8192]; int count = user.GetWindowTextW(handle, text, text.length);
        return new Window("hwnd:" + Long.toUnsignedString(Pointer.nativeValue(handle)), app, count > 0 ? new String(text, 0, count) : null);
    }

    /**
     * Captures the current state for use independently of later changes.
     *
     * @return the current state for use independently of later changes
     */
    public Snapshot snapshot() {
        Pointer handle = user.GetForegroundWindow();
        Window window = window(handle);
        return new Snapshot(window == null ? null : window.application(), window, true,
                handle != null && window == null ? "Foreground application identity is unavailable or hosted; use a supported application or Manual mode." : "");
    }

    /**
     * Enumerates applications and windows together so callers can present a manual selection.
     *
     * @return observed applications and windows with their availability status
     */
    public Inventory inventory() {
        List<Window> windows = new ArrayList<>();
        var apps = new LinkedHashMap<String, Application>();
        boolean available = user.EnumWindows((handle, data) -> {
            if (user.IsWindowVisible(handle)) {
                Window window = window(handle);
                if (window != null) { windows.add(window); apps.putIfAbsent(window.application().identity(), window.application()); }
            }
            return true;
        }, null);
        return new Inventory(new ArrayList<>(apps.values()), windows, available,
                available ? "Some hosted or protected application identities may be unavailable." : "Window enumeration is unavailable.");
    }
}
