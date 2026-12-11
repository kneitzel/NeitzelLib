package de.neitzel.log4j;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.apache.log4j.Level;
import org.apache.log4j.LogManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

/** Checks the actual configurator with a distinct level for each source. */
@Isolated
final class Log4jConfigurationTest {

    /** Classpath fallback with an ERROR root level. */
    private static final String FALLBACK = "/coverage-log4j-fallback.properties";

    /** Creates the test suite. */
    Log4jConfigurationTest() {
    }

    /**
     * Exercises property, file, neighboring artifact, resource and missing-source precedence.
     *
     * @param directory destination for explicit configuration
     * @throws IOException if a temporary configuration cannot be written
     */
    @Test
    void configuresTheFirstAvailableSource(@TempDir Path directory) throws IOException {
        var root = LogManager.getRootLogger();
        var originalLevel = root.getLevel();
        var property = System.getProperty("log4j.configuration");
        var explicit = Files.writeString(directory.resolve("explicit.properties"), "log4j.rootLogger=DEBUG\n");
        String neighborName = "coverage-" + UUID.randomUUID() + ".properties";
        var neighbor = Path.of(Log4jUtils.getLog4jLogfileAtJar(neighborName));
        try {
            root.setLevel(Level.FATAL);
            System.setProperty("log4j.configuration", "test-managed");
            Log4jUtils.setLog4jConfiguration(explicit.toString(), FALLBACK);
            assertEquals(Level.FATAL, root.getLevel());
            System.clearProperty("log4j.configuration");

            Log4jUtils.setLog4jConfiguration(explicit.toString(), FALLBACK);
            assertEquals(Level.DEBUG, root.getLevel());
            Files.writeString(neighbor, "log4j.rootLogger=WARN\n");
            Log4jUtils.setLog4jConfiguration(neighborName, FALLBACK);
            assertEquals(Level.WARN, root.getLevel());
            Files.delete(neighbor);
            Log4jUtils.setLog4jConfiguration(neighborName, FALLBACK);
            assertEquals(Level.ERROR, root.getLevel());
            Log4jUtils.setLog4jConfiguration(neighborName, "/missing-coverage.properties");
            assertEquals(Level.ERROR, root.getLevel());
        } finally {
            Files.deleteIfExists(neighbor);
            root.setLevel(originalLevel);
            if (property == null) {
                System.clearProperty("log4j.configuration");
            } else {
                System.setProperty("log4j.configuration", property);
            }
        }
    }
}
