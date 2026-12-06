package de.neitzel.lib.nativecheck.desktop;

import de.neitzel.core.desktop.ForegroundDetector;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;

/** Inspects a disposable external foreground application through core's public API. */
public final class ForegroundProbe {

    /** This application runs through its entry point. */
    private ForegroundProbe() {
    }

    /**
     * Checks either an observed foreground application or a controlled unavailable environment.
     * @param args supported platform case and the expected external identifiers
     * @throws IOException if the optional Linux process mappings cannot be read
     */
    public static void main(String[] args) throws IOException {
        try (var detector = ForegroundDetector.system()) {
            var snapshot = detector.snapshot();
            var inventory = detector.inventory();
            switch (args[0]) {
                case "x11" -> checkX11(snapshot, inventory, args);
                case "macos" -> checkMac(snapshot, inventory, args[1]);
                case "unavailable" -> {
                    require(!snapshot.focusAvailable() && snapshot.application() == null
                            && snapshot.window() == null && snapshot.limitation().contains(args[1]),
                            "Unexpected foreground result for an unavailable environment");
                    require(!inventory.available() && inventory.applications().isEmpty()
                            && inventory.windows().isEmpty(), "Unexpected inventory for an unavailable environment");
                }
                default -> throw new IllegalArgumentException("Unknown foreground case");
            }
        }
        Path mappings = Path.of("/proc/self/maps");
        if (Files.isRegularFile(mappings)) {
            reportNativeMappings(mappings);
        }
        System.out.println("PASS foreground " + args[0]);
    }

    /**
     * Reports only Xlib and the JNA dispatch library extracted into the fixture's directory.
     * @param mappings the process's Linux mapping table
     * @throws IOException if the mapping table cannot be read
     */
    private static void reportNativeMappings(Path mappings) throws IOException {
        Path extraction = Path.of(System.getProperty("jna.tmpdir"));
        var observed = new LinkedHashSet<Path>();
        for (String line : Files.readAllLines(mappings)) {
            String[] fields = line.split("\\s+", 6);
            if (fields.length < 6 || !fields[5].startsWith("/")) continue;
            Path file = Path.of(fields[5].replaceFirst(" \\(deleted\\)$", ""));
            String basename = file.getFileName().toString();
            if (basename.equals("libX11.so") || basename.startsWith("libX11.so.")
                    || (file.getParent().equals(extraction) && basename.startsWith("jna")
                        && basename.endsWith(".tmp"))) {
                observed.add(file);
            }
        }
        observed.forEach(file -> System.out.println("map=" + file));
    }

    /**
     * Verifies the actual X11 window, its owning process, and the window inventory.
     * @param snapshot foreground observation from the detector
     * @param inventory separate observation of all clients
     * @param args window ID, owner PID and expected number of live windows
     */
    private static void checkX11(ForegroundDetector.Snapshot snapshot, ForegroundDetector.Inventory inventory,
                                 String[] args) {
        require(snapshot.focusAvailable() && snapshot.application() != null && snapshot.window() != null,
                "Foreground window was unavailable: " + snapshot.limitation());
        var app = snapshot.application();
        var window = snapshot.window();
        require(app.namespace().equals("x11.wmClass") && app.identity().equals("QualifiedProbe")
                && app.processId() == Long.parseLong(args[2]), "Application identity or process differs");
        require(window.id().equals("x11:" + args[1]) && "Proof Grüß".equals(window.title()),
                "Foreground window ID or title differs");
        require(inventory.available() && inventory.windows().size() == Integer.parseInt(args[3])
                && inventory.windows().contains(window) && inventory.applications().contains(app),
                "Inventory did not match the live clients: " + inventory.limitation());
    }

    /**
     * Verifies AppKit bundle identity and the unprompted Accessibility fallback if permission is absent.
     * @param snapshot foreground observation from the detector
     * @param inventory separate observation of regular GUI applications
     * @param bundle the bundle identifier of the disposable window
     */
    private static void checkMac(ForegroundDetector.Snapshot snapshot, ForegroundDetector.Inventory inventory,
                                 String bundle) {
        require(snapshot.focusAvailable() && snapshot.application() != null, "AppKit foreground unavailable");
        var app = snapshot.application();
        require(app.namespace().equals("macos.bundleId") && app.identity().equals(bundle) && app.processId() > 0,
                "Unexpected frontmost application");
        require(inventory.available() && inventory.applications().contains(app), "AppKit application missing");
        if (snapshot.limitation().contains("Accessibility")) {
            require(snapshot.window() == null && inventory.windows().isEmpty(),
                    "Untrusted application exposed Accessibility windows");
            System.out.println("accessibility=permission-fallback");
        } else {
            require(snapshot.window() != null && "Neitzel core fixture".equals(snapshot.window().title()),
                    "Trusted detector did not observe the test window title");
            System.out.println("accessibility=test-window-title");
        }
    }

    /**
     * Fails an assertion using only synthetic fixture data and capability messages.
     * @param condition expected observation
     * @param message diagnostic produced on failure
     */
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
