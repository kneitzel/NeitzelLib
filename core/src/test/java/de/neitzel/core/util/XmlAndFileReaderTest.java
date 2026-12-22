package de.neitzel.core.util;

import static org.junit.jupiter.api.Assertions.*;

import de.neitzel.core.io.ConvertedEncodingFileReader;
import de.neitzel.core.io.FileUtils;
import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Exercises XML validation and the reader's conversion contract. */
final class XmlAndFileReaderTest {

    /** Creates the test suite. */
    XmlAndFileReaderTest() {
    }

    /** Preserves text during formatting and rejects mismatched tags. */
    @Tag("CORE-08")
    @Test
    void formatsWellFormedXmlAndRejectsBrokenXml() {
        String formatted = XmlUtils.format("<root><value>Größe</value></root>");
        assertTrue(XmlUtils.checkXml(formatted));
        assertTrue(formatted.contains("<value>Größe</value>"));
        assertFalse(XmlUtils.checkXml("<root><value></root>"));
    }

    /**
     * Reads UTF-8 input into an explicit legacy encoding and reports a missing file.
     *
     * @param directory source directory
     * @throws IOException if the UTF-8 fixture cannot be read
     */
    @Test
    void convertsUtf8AndReportsMissingInput(@TempDir Path directory) throws IOException {
        var input = directory.resolve("source.txt");
        Files.writeString(input, "Größe 5 €", StandardCharsets.UTF_8);
        try (var reader = new BufferedReader(new ConvertedEncodingFileReader(input.toFile(), "ISO-8859-15"))) {
            assertEquals("Größe 5 €", reader.readLine());
            assertNull(reader.readLine());
        }
        assertThrows(FileNotFoundException.class, () -> new ConvertedEncodingFileReader(
                directory.resolve("missing.txt").toFile(), "ISO-8859-15"));
    }
    /** Rejects aliased destinations and invalid encodings before overwriting either file.
     * @param directory isolated filesystem fixture
     * @throws IOException if the fixture cannot be prepared
     */
    @Test
    void preservesExistingBytes(@TempDir Path directory) throws IOException {
        var input = Files.writeString(directory.resolve("in"), "Grüße");
        var alias = Files.createLink(directory.resolve("alias"), input);
        var output = Files.writeString(directory.resolve("out"), "old");
        for (var destination : List.of(input, alias)) {
            assertThrows(IOException.class, () -> FileUtils.convertTextFile(
                    input.toFile(), "UTF-8", destination.toFile(), "UTF-16"));
            assertEquals("Grüße", Files.readString(input));
        }
        assertThrows(IOException.class, () -> FileUtils.convertTextFile(input.toFile(), "UTF-8", output.toFile(), "unknown"));
        assertEquals("old", Files.readString(output));
        FileUtils.convertTextFile(input.toFile(), "UTF-8", output.toFile(), "UTF-16");
        assertEquals("Grüße", Files.readString(output, StandardCharsets.UTF_16));
    }

    /** Converts short BOM-prefixed names and releases the temporary input on close.
     * @param directory isolated filesystem fixture
     * @throws IOException if opening or reading fails
     */
    @Test
    void convertsShortNames(@TempDir Path directory) throws IOException {
        for (var name : List.of("a", "ab")) {
            var input = Files.writeString(directory.resolve(name), "\uFEFFä");
            try (var reader = new ConvertedEncodingFileReader(input.toFile(), "ISO-8859-1")) {
                assertEquals('ä', reader.read());
                assertEquals(-1, reader.read());
            }
        }
    }

}
