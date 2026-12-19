package de.neitzel.lib.nativecheck;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Exercises the packaged executable and the external driver's timeout boundary. */
class PackagedAppIT {

    /** Fresh working directory isolated for each launched application. */
    @TempDir
    Path work;

    /** Creates the fixture used by Jupiter. */
    PackagedAppIT() {}

    /**
     * Requires successful execution and the public output from a fresh working directory.
     *
     * @throws IOException if the process or its logs are unavailable
     * @throws InterruptedException if the driving thread is interrupted
     */
    @Test
    void readsValueFromPackagedApp() throws IOException, InterruptedException {
        Path executable = Path.of(System.getProperty("native.tests.executable")).toRealPath();
        var result = PackagedProcess.run("reference-app", work,
                List.of(executable.toString(), "-XX:MissingRegistrationReportingMode=Exit"), Duration.ofSeconds(15));
        assertEquals(0, result.exit(), result.output());
        assertEquals("group=reference-app depth=1", result.stdout().strip(), result.output());
    }

    /**
     * Observes a timeout and confirms the controlled process and child have exited.
     *
     * @throws IOException if the saved process identities cannot be read
     */
    @Test
    void terminatesTimedOutProcessTree() throws IOException {
        var failure = assertThrows(IOException.class, () -> PackagedProcess.run("timeout", work,
                List.of("/bin/sh", "-c", "sleep 600 & printf '%s\\n' \"$$\" \"$!\" > pids; wait"),
                Duration.ofSeconds(2)));
        assertTrue(failure.getMessage().contains("Timed out"), failure::getMessage);
        if (failure.getSuppressed().length != 0) {
            throw failure;
        }
        List<String> pids = Files.readAllLines(work.resolve("pids"));
        assertEquals(2, pids.size());
        for (String pid : pids) {
            assertFalse(ProcessHandle.of(Long.parseLong(pid)).map(ProcessHandle::isAlive).orElse(false),
                    "Process survived driver timeout: " + pid);
        }
    }
}
