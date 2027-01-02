package de.neitzel.core.util;

import de.neitzel.core.io.StringEncoder;
import de.neitzel.core.io.TempDirectory;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import static org.junit.jupiter.api.Assertions.*;

/** Distinguishes null-preserving utilities from helpers that supply defaults. */
final class NullContractTest {
    /** Each production package must carry its own default, including packages without nullable APIs. */
    @Tag("CORE-11")
    @Test
    void marksAllCorePackages() {
        for (Class<?> type : new Class<?>[]{
                de.neitzel.core.commandline.Parser.class,
                de.neitzel.core.config.Configuration.class,
                de.neitzel.core.desktop.ForegroundDetector.class,
                de.neitzel.core.image.ImageScaler.class,
                de.neitzel.core.io.StringEncoder.class,
                de.neitzel.core.sound.ToneTable.class,
                de.neitzel.core.sql.Query.class,
                Strings.class}) {
            assertTrue(type.getPackage().isAnnotationPresent(NullMarked.class), type.getPackageName());
        }
    }

    /** Null text survives expansion and truncation, while the encoder uses empty text. */
    @Tag("CORE-14")
    @Test
    void distinguishesMissingAndEmptyText() {
        assertTrue(Strings.isNullOrEmpty(null));
        assertNull(Strings.expandEnvironmentVariables(null));
        assertNull(Strings.limitCharNumber(null, 4));
        assertTrue(EnumUtil.parseFlags(Thread.State.class, null).isEmpty());
        assertTrue(ArrayUtils.contains(new String[]{null, "a"}, null));
        assertEquals("", StringEncoder.decodeData(null));
        assertEquals("", StringEncoder.encodeData(null));
    }

    /** Present text can be used immediately through the non-null operations. */
    @Tag("CORE-14")
    @Test
    void transformsPresentText() {
        assertEquals(5, Strings.expandEnvironmentVariablesIn("plain").length());
        assertEquals("", Strings.expandEnvironmentVariablesIn(""));
        assertEquals("plain", Strings.expandEnvironmentVariables("plain"));
        assertEquals(2, Strings.truncate("plain", 2).length());
        assertEquals("pl", Strings.limitCharNumber("plain", 2));
        assertEquals("", Strings.truncate("plain", 0));
        assertEquals("plain", Strings.truncate("plain", 5));
        assertThrows(IndexOutOfBoundsException.class, () -> Strings.truncate("plain", -1));
        assertNull(Strings.limitCharNumber(null, -1));
    }

    /** Missing messages use the fallback and formatting honors an overridden lookup. */
    @Tag("CORE-14")
    @Test
    void preservesMessageFallbacksAndOverrides() {
        String bundle = "de.neitzel.core.util.null-contract-messages";
        var messages = new RegionalizationMessage(bundle, Locale.ROOT);
        assertNull(messages.getMessage("missing"));
        assertNull(messages.getMessage("missing", null));
        assertEquals("fallback", messages.getMessage("missing", "fallback"));
        assertEquals("Welcome, {0}", messages.getMessage("welcome", null));
        assertEquals("Welcome, Sam", messages.getFormattedMessage("welcome", "Fallback, {0}", "Sam"));
        assertEquals("Fallback, Sam", messages.getFormattedMessage("missing", "Fallback, {0}", "Sam"));

        var overridden = new RegionalizationMessage(bundle, Locale.ROOT) {
            /** {@inheritDoc} */
            @Override
            public @Nullable String getMessage(String key, @Nullable String defaultMessage) {
                return "missing".equals(key) ? null : "Override, {0}";
            }
        };
        assertEquals("Override, Sam", overridden.getFormattedMessage("welcome", "Fallback, {0}", "Sam"));
        assertThrows(NullPointerException.class,
                () -> overridden.getFormattedMessage("missing", "Fallback, {0}", "Sam"));
    }

    /**
     * The file system supplies the default temporary directory prefix.
     * @throws IOException if the directory cannot be created or removed
     */
    @Test
    void acceptsMissingPrefix() throws IOException {
        try (var temporary = new TempDirectory(null)) {
            assertTrue(Files.isDirectory(temporary.getDirectory()));
        }
    }
    /** Truncation keeps the leading UTF-16 code units and returns fitting text by identity. */
    @Tag("CORE-14")
    @Test
    void truncatesPrefixesByCodeUnit() {
        String text = "prefix-suffix";
        assertSame(text, Strings.truncate(text, text.length()));
        assertSame(text, Strings.truncate(text, text.length() + 1));
        assertEquals("prefix", Strings.truncate(text, 6));
        assertEquals("", Strings.truncate(text, 0));
        assertEquals("\uD83D", Strings.truncate("\uD83D\uDE00x", 1));
        assertThrows(IndexOutOfBoundsException.class, () -> Strings.truncate(text, -1));
    }
}
