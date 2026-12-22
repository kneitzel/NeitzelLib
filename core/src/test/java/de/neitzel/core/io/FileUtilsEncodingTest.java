package de.neitzel.core.io;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_16LE;
import static org.junit.jupiter.api.Assertions.*;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Checks strict UTF-8 byte validation and the separate selection of a file reader. */
final class FileUtilsEncodingTest {

    /**
     * Validates bytes through end-of-file, including a multibyte character split across decoder buffers.
     *
     * @param directory location of the byte fixtures
     * @throws IOException if a fixture cannot be read or written
     */
    @Test
    void validatesCompleteSequences(@TempDir Path directory) throws IOException {
        assertTrue(FileUtils.isUTF8(Files.write(directory.resolve("empty"), new byte[0]).toFile()));
        assertTrue(FileUtils.isUTF8(Files.writeString(directory.resolve("ascii"), "plain").toFile()));

        var bom = Files.writeString(directory.resolve("bom"), "\uFEFF棋");
        assertTrue(FileUtils.hasUTF8BOM(bom.toFile()));
        assertTrue(FileUtils.isUTF8(bom.toFile()));
        String acrossBoundary = "a".repeat(8191) + "棋";
        var boundary = Files.writeString(directory.resolve("boundary"), acrossBoundary);
        assertTrue(FileUtils.isUTF8(boundary.toFile(), "ISO-8859-1"));
        assertEquals(acrossBoundary, read(FileUtils.createUniversalFileReader(boundary.toFile())));

        var truncated = Files.write(directory.resolve("truncated"), new byte[]{(byte) 0xc3});
        assertFalse(FileUtils.isUTF8(truncated.toFile()));
        var malformed = Files.write(directory.resolve("malformed"), new byte[]{(byte) 0xc3, 0x20});
        assertFalse(FileUtils.isUTF8(malformed.toFile()));
        Files.write(boundary, new byte[]{(byte) 0xff}, java.nio.file.StandardOpenOption.APPEND);
        assertFalse(FileUtils.isUTF8(boundary.toFile()));
    }

    /**
     * Prefers UTF-8 for multibyte text, falls back on ASCII and malformed unmarked bytes, and honors a disabled detector.
     *
     * @param directory location of the reader fixtures
     * @throws IOException if a fixture cannot be read or written
     */
    @Tag("CORE-09")
    @Test
    void choosesEncodingAndHandlesMarks(@TempDir Path directory) throws IOException {
        var marked = Files.writeString(directory.resolve("marked"), "\uFEFFé");
        assertEquals("é", read(FileUtils.createUniversalFileReader(marked.toFile(), "ISO-8859-1")));
        assertEquals("é", read(FileUtils.createUniversalFileReader(marked.toFile(), "UTF8", false)));
        assertEquals("ï»¿Ã©", read(FileUtils.createUniversalFileReader(marked.toFile(), "ISO-8859-1", false)));
        var unmarked = Files.writeString(directory.resolve("unmarked"), "é");
        assertEquals("é", read(FileUtils.createUniversalFileReader(unmarked.toFile(), "ISO-8859-1")));
        assertEquals("Ã©", read(FileUtils.createUniversalFileReader(unmarked.toFile(), "ISO-8859-1", false)));

        var malformed = Files.write(directory.resolve("legacy"), new byte[]{(byte) 0xc3});
        assertEquals("Ã", read(FileUtils.createUniversalFileReader(malformed.toFile(), ISO_8859_1.name())));
        var malformedMarked = Files.write(directory.resolve("broken-bom"),
                new byte[]{(byte) 0xef, (byte) 0xbb, (byte) 0xbf, (byte) 0xc3});
        assertFalse(FileUtils.isUTF8(malformedMarked.toFile()));
        assertThrows(IOException.class, () -> FileUtils.createUniversalFileReader(malformedMarked.toFile(), "ISO-8859-1"));

        var empty = Files.write(directory.resolve("empty"), new byte[0]);
        try (var reader = FileUtils.createUniversalFileReader(empty.toFile(), "ISO-8859-1")) {
            assertEquals(ISO_8859_1, java.nio.charset.Charset.forName(reader.getEncoding()));
            assertEquals(-1, reader.read());
        }
        var asciiBytes = Files.writeString(directory.resolve("ascii-bytes"), "ASCII", UTF_16LE);
        assertTrue(FileUtils.isUTF8(asciiBytes.toFile()));
        assertEquals("ASCII", read(FileUtils.createUniversalFileReader(asciiBytes.toFile(), "UTF-16LE")));
        assertEquals("ASCII", read(new ConvertedEncodingFileReader(asciiBytes.toFile(), "UTF-16LE")));
    }

    /**
     * Reads the single line and closes its underlying file.
     *
     * @param input reader for the fixture
     * @return the decoded fixture text
     * @throws IOException if reading or closing fails
     */
    private static String read(InputStreamReader input) throws IOException {
        try (var reader = new BufferedReader(input)) {
            return reader.readLine();
        }
    }
}
