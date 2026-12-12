package de.neitzel.core.io;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.TimeZone;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

/** Checks the new debug timestamp API independently of the mutable legacy field. */
@Isolated
final class DebugTimestampTest {

    /**
     * Formats the same instant in UTC and Berlin from multiple threads after changing the legacy formatter.
     *
     * @throws Exception if a concurrent formatter call fails
     */
    @Test
    @SuppressWarnings("deprecation")
    void formatsConcurrentlyAndIgnoresLegacySettings() throws Exception {
        var instant = Instant.parse("2026-12-31T23:59:58.007Z");
        var berlin = ZoneId.of("Europe/Berlin");
        var legacy = FileUtils.DEBUG_FILE_TIMESTAMP_FORMAT;
        String oldPattern = legacy.toPattern();
        var oldZone = legacy.getTimeZone();
        try (var workers = Executors.newFixedThreadPool(4)) {
            legacy.applyPattern("z");
            legacy.setTimeZone(TimeZone.getTimeZone("America/Los_Angeles"));
            var tasks = new ArrayList<Callable<String>>();
            for (int i = 0; i < 32; i++) {
                tasks.add(() -> FileUtils.formatDebugFileTimestamp(instant));
                tasks.add(() -> FileUtils.formatDebugFileTimestamp(instant, berlin));
            }
            var results = workers.invokeAll(tasks);
            for (int i = 0; i < results.size(); i += 2) {
                assertEquals("2026-12-31_23_59_58_007", results.get(i).get());
                assertEquals("2027-01-01_00_59_58_007", results.get(i + 1).get());
            }
        } finally {
            legacy.applyPattern(oldPattern);
            legacy.setTimeZone(oldZone);
        }
    }
}
