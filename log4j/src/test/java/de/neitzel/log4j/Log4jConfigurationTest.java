package de.neitzel.log4j;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.log4j.Level;
import org.apache.log4j.LogManager;
import org.apache.log4j.varia.NullAppender;
import org.junit.jupiter.api.Tag;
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
    @Tag("LOG-03")
    @Test
    void configuresTheFirstAvailableSource(@TempDir Path directory) throws IOException {
        var root = LogManager.getRootLogger();
        var originalLevel = root.getLevel();
        var property = System.getProperty("log4j.configuration");
        var explicit = Files.writeString(directory.resolve("explicit.properties"), "log4j.rootLogger=DEBUG\n");
        String neighborName = "coverage-" + UUID.randomUUID() + ".properties";
        var neighbor = Path.of(Log4jUtils.getLog4jLogfileAtJar(neighborName));
        var local = Path.of(neighborName);
        try {
            root.setLevel(Level.FATAL);
            System.setProperty("log4j.configuration", "test-managed");
            Log4jUtils.setLog4jConfiguration(explicit.toString(), FALLBACK);
            assertEquals(Level.FATAL, root.getLevel());
            System.clearProperty("log4j.configuration");

            Log4jUtils.setLog4jConfiguration(explicit.toString(), FALLBACK);
            assertEquals(Level.DEBUG, root.getLevel());
            Files.writeString(neighbor, "log4j.rootLogger=WARN\n");
            Files.writeString(local, "log4j.rootLogger=INFO\n");
            Log4jUtils.setLog4jConfiguration(neighborName, FALLBACK);
            assertEquals(Level.INFO, root.getLevel());
            Files.delete(local);
            Log4jUtils.setLog4jConfiguration(neighborName, FALLBACK);
            assertEquals(Level.WARN, root.getLevel());
            Files.delete(neighbor);
            Log4jUtils.setLog4jConfiguration(neighborName, FALLBACK);
            assertEquals(Level.ERROR, root.getLevel());
            Log4jUtils.setLog4jConfiguration(neighborName, "/missing-coverage.properties");
            assertEquals(Level.ERROR, root.getLevel());
        } finally {
            Files.deleteIfExists(local);
            Files.deleteIfExists(neighbor);
            root.setLevel(originalLevel);
            if (property == null) {
                System.clearProperty("log4j.configuration");
            } else {
                System.setProperty("log4j.configuration", property);
            }
        }
    }
    /** The warning names the missing file and resource while preserving existing logger configuration.
     * @param directory destination for child output
     * @throws Exception if the isolated JVM fails to run
     */
    @Tag("LOG-02")
    @Test
    void reportsBothMissingSources(@TempDir Path directory) throws Exception {
        String file = directory.resolve("absent-" + UUID.randomUUID()).toString();
        String resource = "/missing-" + UUID.randomUUID();
        var output = directory.resolve("warning.log");
        var child = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"), getClass().getName(), file, resource)
                .redirectErrorStream(true).redirectOutput(output.toFile()).start();
        try {
            assertTrue(child.waitFor(30, TimeUnit.SECONDS));
            String diagnostic = Files.readString(output);
            assertEquals(0, child.exitValue(), diagnostic);
            assertTrue(diagnostic.lines().anyMatch(line -> line.contains(file) && line.contains(resource)), diagnostic);
        } finally {
            child.destroyForcibly();
        }
    }

    /** Exercises missing configuration in the child process with a pre-existing appender.
     * @param args absent configuration filename and fallback resource name
     */
    public static void main(String[] args) {
        var logger = LogManager.getRootLogger();
        var appender = new NullAppender();
        logger.addAppender(appender);
        logger.setLevel(Level.ERROR);
        Log4jUtils.setLog4jConfiguration(args[0], args[1]);
        assertTrue(logger.isAttached(appender));
        assertEquals(Level.ERROR, logger.getLevel());
    }

}
