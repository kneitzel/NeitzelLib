package de.neitzel.log4j;

import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.security.ProtectionDomain;
import java.security.cert.Certificate;
import java.util.Properties;

import org.apache.log4j.LogManager;
import org.apache.log4j.Logger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Checks that Log4j can configure a real appender without a local artifact location. */
class Log4jLocationTest {

    /** Creates the test fixture. */
    Log4jLocationTest() {
    }

    /**
     * Configures a file appender before checking whether an artifact neighbor is available.
     * @param variant code source or URL omitted by the class loader
     * @param files isolated appender files
     * @throws Exception if the test classes or files cannot be loaded
     */
    @Tag("LOG-01")
    @ParameterizedTest
    @ValueSource(strings = {"no-source", "no-location", "https"})
    void configuresAppenderFromExplicitFile(String variant, @TempDir Path files) throws Exception {
        URL location = variant.equals("https") ? URI.create("https://example.invalid/log4j.jar").toURL() : null;
        CodeSource source = variant.equals("no-source") ? null : new CodeSource(location, (Certificate[]) null);
        var utils = new IsolatedLog4jUtils(source).load();
        Path log = files.resolve("output.log");
        Path config = files.resolve("logging.properties");
        var settings = new Properties();
        settings.setProperty("log4j.rootLogger", "INFO, FILE");
        settings.setProperty("log4j.appender.FILE", "org.apache.log4j.FileAppender");
        settings.setProperty("log4j.appender.FILE.File", log.toString());
        settings.setProperty("log4j.appender.FILE.layout", "org.apache.log4j.PatternLayout");
        settings.setProperty("log4j.appender.FILE.layout.ConversionPattern", "%m%n");
        try (var stream = Files.newOutputStream(config)) {
            settings.store(stream, null);
        }
        try {
            utils.getMethod("setLog4jConfiguration", String.class, String.class)
                    .invoke(null, config.toString(), "/unused.properties");
            Logger.getLogger("configuration-location-test").info("file appender works");
            assertEquals("file appender works" + System.lineSeparator(), Files.readString(log));
            assertNull(utils.getMethod("getLog4jLogfileAtJar", String.class).invoke(null, "neighbor.properties"));
        } finally {
            LogManager.resetConfiguration();
        }
    }

    /** Defines the real configuration utility in a selected protection domain. */
    private static final class IsolatedLog4jUtils extends ClassLoader {
        /** Code source supplied by the test. */
        private final CodeSource source;

        /**
         * Stores the code source while resolving dependency classes normally.
         * @param source code source of the Log4j utility class
         */
        private IsolatedLog4jUtils(CodeSource source) {
            super(Log4jUtils.class.getClassLoader());
            this.source = source;
        }

        /**
         * Defines the Log4j utility with the test code source.
         * @return the utility class owned by this loader
         * @throws Exception if the class bytes cannot be read
         */
        private Class<?> load() throws Exception {
            try (var stream = Log4jUtils.class.getResourceAsStream("Log4jUtils.class")) {
                byte[] bytes = stream.readAllBytes();
                return defineClass(Log4jUtils.class.getName(), bytes, 0, bytes.length,
                        new ProtectionDomain(source, null));
            }
        }
    }
}
