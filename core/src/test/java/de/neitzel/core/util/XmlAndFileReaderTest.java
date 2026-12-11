package de.neitzel.core.util;

import static org.junit.jupiter.api.Assertions.*;

import de.neitzel.core.io.ConvertedEncodingFileReader;
import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Exercises XML validation and the reader's conversion contract. */
final class XmlAndFileReaderTest {

    /** Creates the test suite. */
    XmlAndFileReaderTest() {
    }

    /** Preserves text during formatting and rejects mismatched tags. */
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
}
