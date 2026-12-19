package de.neitzel.lib.nativecheck;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Observes a genuine keyboard submission in the packaged JavaFX consumer. */
class PackagedFxAppIT {

    /** New isolated working directory for the launched application. */
    @TempDir
    Path work;

    /** Creates the fixture used by Jupiter. */
    PackagedFxAppIT() {}

    /**
     * Opens a fresh virtual X11 display, enters a tag in the window, and checks its response.
     *
     * @throws IOException if the executable, driver or process logs are unavailable
     * @throws InterruptedException if the driving thread is interrupted
     */
    @Test
    void submitsTextInPackagedFxWindow() throws IOException, InterruptedException {
        Path executable = Path.of(System.getProperty("native.tests.fx.executable")).toRealPath();
        Path driver = Path.of(System.getProperty("native.tests.fx.driver")).toRealPath();
        var result = PackagedProcess.run("fx-reference-app", work, List.of(
                "xvfb-run", "-a", "python3", driver.toString(),
                "--title", "NeitzelLib Native FX", "--submit", "North Star", "--",
                executable.toString(), "-XX:MissingRegistrationReportingMode=Exit", "-Dprism.order=sw"),
                Duration.ofSeconds(45));
        assertEquals(0, result.exit(), result.output());
        assertEquals("Submitted: North Star", result.stdout().strip(), result.output());
    }
}
