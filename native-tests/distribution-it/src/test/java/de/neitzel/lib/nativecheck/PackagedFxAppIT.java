package de.neitzel.lib.nativecheck;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
        var result = submit("fx-reference-app", List.of());
        assertEquals(0, result.exit(), result.output());
        assertEquals("Submitted: North Star", result.stdout().strip(), result.output());
    }

    /**
     * Requires an exception thrown by the FX event handler to reach Failsafe as a failed process.
     *
     * @throws IOException if the executable, driver or process logs are unavailable
     * @throws InterruptedException if the driving thread is interrupted
     */
    @Test
    void reportsJavaFxEventFailure() throws IOException, InterruptedException {
        var result = submit("fx-reference-app-event-failure", List.of("--fail-submission"));
        assertEquals(2, result.exit(), result.output());
        assertTrue(result.stdout().isBlank(), result.output());
        assertTrue(result.stderr().contains("JavaFX event failed on JavaFX Application Thread"), result.output());
        assertTrue(result.stderr().contains("Intentional JavaFX submission failure"), result.output());
    }

    /**
     * Sends the same keyboard input to a fresh packaged process for each scenario.
     *
     * @param logName basename for the process output files
     * @param arguments additional application arguments
     * @return the exit status and captured output of the driver
     * @throws IOException if the executable, driver or process logs are unavailable
     * @throws InterruptedException if the driving thread is interrupted
     */
    private PackagedProcess.Result submit(String logName, List<String> arguments)
            throws IOException, InterruptedException {
        Path executable = Path.of(System.getProperty("native.tests.fx.executable")).toRealPath();
        Path driver = Path.of(System.getProperty("native.tests.fx.driver")).toRealPath();
        var command = new ArrayList<>(List.of(
                "sh", driver.resolveSibling("run-with-xvfb.sh").toString(), "python3", driver.toString(),
                "--title", "NeitzelLib Native FX", "--submit", "North Star", "--",
                executable.toString(), "-XX:MissingRegistrationReportingMode=Exit", "-Dprism.order=sw"));
        command.addAll(arguments);
        return PackagedProcess.run(logName, work, command, Duration.ofSeconds(45));
    }
}
