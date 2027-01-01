package de.neitzel.core.util;

import de.neitzel.core.io.StringEncoder;
import de.neitzel.core.io.TempDirectory;
import java.io.IOException;
import java.nio.file.Files;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.jspecify.annotations.NullMarked;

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
}
