package de.neitzel.core.desktop;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;

/** Local desktop observations; callers own polling and application-specific selection policy. */
public interface ForegroundDetector extends AutoCloseable {
    /** A persistent application identity plus transient process information.
     * @param namespace namespace qualifying the stable identifier
     * @param identity stable application identifier within its namespace
     * @param name display name observed for the application
     * @param processId operating-system process identifier at observation time
     */
    record Application(String namespace, String identity, String name, long processId) { }

    /** A transient window handle. A null title means that the title is unavailable.
     * @param id transient native window identifier
     * @param application application owning the observed window
     * @param title observed title, or null if unavailable
     */
    record Window(String id, Application application, @Nullable String title) {
        /** {@inheritDoc} */
        @Override public String toString() { return "Window[id=" + id + ", application=" + application + "]"; }
    }

    /** focusAvailable=true with a null application means no identifiable app is foreground.
     * @param application foreground application, or null if none could be identified
     * @param window focused window, or null if unavailable
     * @param focusAvailable whether the detector could observe foreground focus
     * @param limitation diagnostic description when the observation is unavailable
     */
    record Snapshot(@Nullable Application application, @Nullable Window window, boolean focusAvailable, String limitation) { }

    /** Availability is independent of foreground detection; lists are immutable snapshots.
     * @param applications applications observed during this inventory
     * @param windows windows observed during this inventory
     * @param available whether the requested observation is supported
     * @param limitation diagnostic description when the observation is unavailable
     */
    record Inventory(List<Application> applications, List<Window> windows, boolean available, String limitation) {
        /**
         * Initializes {@code Inventory} for {@code ForegroundDetector}.
         *
         * @param applications applications observed during this inventory
         * @param windows windows observed during this inventory
         * @param available whether the requested observation is supported
         * @param limitation diagnostic description when the observation is unavailable
         */
        public Inventory { applications = List.copyOf(applications); windows = List.copyOf(windows); }
    }

    /**
     * Samples the current foreground application and its focused window.
     *
     * @return foreground observation with its availability and limitation
     */
    Snapshot snapshot();
    /**
     * Enumerates applications and windows together so callers can present a manual selection.
     *
     * @return observed applications and windows with their availability status
     */
    Inventory inventory();
    /** {@inheritDoc} */
    @Override default void close() { }

    /**
     * Selects the native foreground detector using the process environment.
     *
     * @return the native foreground detector using the process environment
     */
    static ForegroundDetector system() {
        return forEnvironment(System.getProperty("os.name", ""), System.getenv());
    }

    /** Explicit environment selection also allows capability checks without probing unsupported desktops.
     * @param osName operating-system name used to select a supported observation backend
     * @param environment environment variables supplied by the host process
     * @return detector appropriate to the platform, including an unavailable detector for unsupported sessions
     */
    static ForegroundDetector forEnvironment(String osName, Map<String, String> environment) {
        String os = osName.toLowerCase(java.util.Locale.ROOT);
        if (os.contains("mac")) return new BoundedForegroundDetector(MacForegroundDetector::new);
        if (os.contains("windows")) return new BoundedForegroundDetector(WindowsForegroundDetector::new);
        if (os.contains("linux")) {
            if ("wayland".equalsIgnoreCase(environment.get("XDG_SESSION_TYPE"))
                    || environment.containsKey("WAYLAND_DISPLAY")) return unavailable("Wayland foreground detection is not supported; use Manual mode.");
            if (!environment.containsKey("DISPLAY")) return unavailable("No X11 display is available; use Manual mode.");
            String display = environment.get("DISPLAY");
            return new BoundedForegroundDetector(() -> new X11ForegroundDetector(display));
        }
        return unavailable("Foreground detection is unavailable on this operating system; use Manual mode.");
    }

    /**
     * Creates a detector that reports the supplied capability limitation on every observation.
     *
     * @param reason explanation shown when the operation cannot proceed
     * @return a detector that reports the supplied capability limitation on every observation
     */
    private static ForegroundDetector unavailable(String reason) {
        return new ForegroundDetector() {
            /** {@inheritDoc} */
            public Snapshot snapshot() { return new Snapshot(null, null, false, reason); }
            /** {@inheritDoc} */
            public Inventory inventory() { return new Inventory(List.of(), List.of(), false, reason); }
        };
    }
}
