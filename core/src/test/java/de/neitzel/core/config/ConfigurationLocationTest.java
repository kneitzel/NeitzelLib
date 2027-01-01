package de.neitzel.core.config;

import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import org.jspecify.annotations.Nullable;
import java.security.ProtectionDomain;
import java.security.cert.Certificate;
import java.util.Properties;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Exercises public configuration loading with class-loader-supplied locations. */
class ConfigurationLocationTest {

    /** Creates the test fixture. */
    ConfigurationLocationTest() {
    }

    /**
     * Loads a real file and retains the loaded values when no local artifact can supply another file.
     * @param variant code source or URL omitted by the class loader
     * @param files isolated configuration paths
     * @throws Exception if the test class cannot be loaded or a fixture file cannot be written
     */
    @Tag("CORE-02")
    @ParameterizedTest
    @ValueSource(strings = {"no-source", "no-location", "https"})
    void readsExplicitFileAndKeepsValuesOnMissingFile(String variant, @TempDir Path files) throws Exception {
        URL location = variant.equals("https") ? URI.create("https://example.invalid/core.jar").toURL() : null;
        CodeSource source = variant.equals("no-source") ? null : new CodeSource(location, (Certificate[]) null);
        var configurationClass = new IsolatedConfiguration(source).load();
        var properties = new Properties();
        var configuration = configurationClass.getConstructor(Properties.class).newInstance(properties);
        var load = configurationClass.getMethod("load", String.class);
        Path explicit = Files.writeString(files.resolve("explicit.properties"), "source=explicit\n");
        load.invoke(configuration, explicit.toString());
        load.invoke(configuration, "absent-" + files.getFileName() + ".properties");
        assertEquals("explicit", properties.getProperty("source"));
    }

    /** Defines the real configuration class in a selected protection domain. */
    private static final class IsolatedConfiguration extends ClassLoader {
        /** Code source supplied by the test. */
        private final @Nullable CodeSource source;

        /**
         * Stores the code source to use while resolving other classes normally.
         * @param source code source of the configuration class
         */
        private IsolatedConfiguration(@Nullable CodeSource source) {
            super(Configuration.class.getClassLoader());
            this.source = source;
        }

        /**
         * Defines the real class with the test code source.
         * @return configuration class owned by this loader
         * @throws Exception if the class bytes cannot be read
         */
        private Class<?> load() throws Exception {
            try (var stream = Configuration.class.getResourceAsStream("Configuration.class")) {
                byte[] bytes = stream.readAllBytes();
                return defineClass(Configuration.class.getName(), bytes, 0, bytes.length,
                        new ProtectionDomain(source, null));
            }
        }
    }
}
