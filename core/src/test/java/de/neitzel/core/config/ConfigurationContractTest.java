package de.neitzel.core.config;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Properties;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Exercises typed configuration values, defaults and persisted empty entries. */
final class ConfigurationContractTest {

    /** String access distinguishes a missing value from a fallback and an explicitly empty value. */
    @Tag("CORE-14")
    @Test
    void preservesStringFallbacksAndQuoteRemoval() {
        var config = new Configuration();
        assertNull(config.getStringPropertyWithEnv("missing", null));
        assertEquals(" fallback ", config.getStringPropertyWithEnv("missing", " fallback "));
        assertEquals(8, config.getStringPropertyWithoutQuotesWithEnv("missing", " \"fallback\" ").length());

        config.setProperty("present", " \"value\" ");
        assertEquals("\"value\"", config.getStringPropertyWithEnv("present", null));
        assertEquals("value", config.getStringPropertyWithoutQuotesWithEnv("present", "fallback"));
        config.setProperty("present", null);
        assertEquals("", config.getStringPropertyWithoutQuotesWithEnv("present", "fallback"));
    }

    /** Derived access respects custom string lookups and rejects a null pattern for quote removal. */
    @Tag("CORE-14")
    @Test
    void preservesOverriddenStringLookup() {
        var config = new Configuration() {
            /** {@inheritDoc} */
            @Override
            protected @Nullable String getStringProperty(String key, @Nullable String defaultValue) {
                return "missing".equals(key) ? null : "\"override\"";
            }
        };
        assertNull(config.getStringPropertyWithEnv("missing", "fallback"));
        assertEquals("override", config.getStringPropertyWithoutQuotesWithEnv("present", "fallback"));
        assertThrows(NullPointerException.class,
                () -> config.getStringPropertyWithoutQuotes("missing", "fallback"));
    }

    /** Distinguishes absent, parsed and malformed values, including the date resolver's calendar adjustment. */
    @Test
    void distinguishesAbsentValidAndMalformedValues() {
        var config = new Configuration();
        var defaultDate = LocalDate.of(2026, 1, 1);
        String pattern = "yyyy-MM-dd";
        assertNull(config.getStringProperty("absent", null));
        assertNull(config.getStringPropertyWithEnv("absent", null));
        assertNull(config.getIntegerProperty("absent", null));
        assertNull(config.getLocalDateProperty("absent", null, pattern));
        assertEquals(17, config.getIntegerProperty("number", 17));
        assertEquals(defaultDate, config.getLocalDateProperty("date", defaultDate, pattern));

        config.setIntegerProperty("number", 42);
        config.setLocalDateProperty("date", LocalDate.of(2026, 12, 12), pattern);
        assertEquals(42, config.getIntegerProperty("number", 17));
        assertEquals(LocalDate.of(2026, 12, 12), config.getLocalDateProperty("date", defaultDate, pattern));
        config.setProperty("date", "2026-02-31");
        assertEquals(LocalDate.of(2026, 2, 28), config.getLocalDateProperty("date", defaultDate, pattern));

        config.setProperty("number", "1.5");
        config.setProperty("date", "invalid");
        assertThrows(NumberFormatException.class, () -> config.getIntegerProperty("number", 17));
        assertThrows(DateTimeParseException.class, () -> config.getLocalDateProperty("date", defaultDate, pattern));
    }

    /**
     * Checks that writing null creates empty values that take precedence over defaults after reloading the file.
     *
     * @param directory destination for the properties fixture
     * @throws IOException if the fixture cannot be written
     */
    @Test
    void preservesExplicitNullAcrossReload(@TempDir Path directory) throws IOException {
        var properties = new Properties();
        var config = new Configuration(properties);
        String pattern = "yyyy-MM-dd";
        config.setIntegerProperty("number", null);
        config.setLocalDateProperty("date", null, pattern);
        assertEquals("", properties.getProperty("number"));
        assertEquals("", properties.getProperty("date"));
        assertNull(config.getIntegerProperty("number", 17));
        assertNull(config.getLocalDateProperty("date", LocalDate.of(2026, 1, 1), pattern));

        var file = directory.resolve("settings.properties");
        try (var writer = Files.newBufferedWriter(file)) {
            properties.store(writer, null);
        }
        var loaded = new Configuration();
        loaded.load(file.toString(), "UTF-8", false);
        assertNull(loaded.getIntegerProperty("number", 17));
        assertNull(loaded.getLocalDateProperty("date", LocalDate.of(2026, 1, 1), pattern));
    }

    /**
     * Verifies that Configuration enables the requested UTF-8 detection and otherwise uses the supplied charset.
     *
     * @param directory destination for the UTF-8 file
     * @throws IOException if the fixture cannot be written
     */
    @Test
    void appliesReaderEncodingSelection(@TempDir Path directory) throws IOException {
        var file = Files.writeString(directory.resolve("settings.properties"), "message=棋");
        var detected = new Configuration();
        detected.load(file.toString(), "ISO-8859-1", true);
        assertEquals("棋", detected.getStringProperty("message", ""));
        var explicit = new Configuration();
        explicit.load(file.toString(), "ISO-8859-1", false);
        assertEquals("æ£\u008b", explicit.getStringProperty("message", ""));
    }
}
