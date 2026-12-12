package de.neitzel.core.io;

import lombok.extern.slf4j.Slf4j;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;

/**
 * Reads text in the target charset. A valid UTF-8 file with a BOM or multibyte characters
 * is converted to the target charset in a temporary file. Empty, ASCII-only and non-UTF-8
 * files without a BOM are read directly in the target charset. Malformed input after
 * a UTF-8 BOM prevents opening the reader. Closing the reader deletes its temporary copy.
 */
@Slf4j
public class ConvertedEncodingFileReader extends InputStreamReader {

    /**
     * Opens the file at the supplied path using the same conversion rules as
     * {@link #ConvertedEncodingFileReader(File, String)}.
     *
     * @param filename     the path to the file to be read
     * @param targetFormat the target encoding format to use for reading the file
     * @throws IOException if detection, opening or conversion fails or the target charset is unsupported
     */
    public ConvertedEncodingFileReader(final String filename, final String targetFormat) throws IOException {
        this(new File(filename), targetFormat);
    }

    /**
     * Opens the file in the target charset, converting detected UTF-8 in a temporary file.
     *
     * @param file         The file to be read. Must exist and be accessible.
     * @param targetFormat The target character encoding format to which the file content should be converted.
     * @throws IOException if detection, opening or conversion fails or the target charset is unsupported
     */
    public ConvertedEncodingFileReader(final File file, final String targetFormat) throws IOException {
        Charset encoding = FileUtils.encoding(targetFormat);
        super(createTargetFormatInputFileStream(file, targetFormat), encoding);
    }

    /**
     * Creates an input file stream for a given file, converting its encoding if necessary.
     * A file identified as UTF-8 by automatic detection is converted into the target charset.
     *
     * @param file         the file for which the input stream is to be created
     * @param targetFormat the desired target encoding format
     * @return the source stream or a converted stream whose temporary file is deleted on close
     * @throws IOException if the file does not exist or an error occurs during file operations
     */
    private static InputStream createTargetFormatInputFileStream(final File file, final String targetFormat) throws IOException {
        if (!file.exists()) {
            String errorMessage = "File " + file.toString() + " does not exist!";
            log.error(errorMessage);
            throw new FileNotFoundException(errorMessage);
        }

        if (!FileUtils.shouldReadAsUtf8(file)) {
            return new FileInputStream(file);
        } else {
            var temporary = Files.createTempFile("neitzel-reader-", ".tmp");
            try {
                FileUtils.convertTextFile(file, "UTF-8", temporary.toFile(), targetFormat);
                return Files.newInputStream(temporary, StandardOpenOption.DELETE_ON_CLOSE);
            } catch (IOException | RuntimeException | Error failure) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException cleanup) {
                    failure.addSuppressed(cleanup);
                }
                throw failure;
            }
        }
    }
}
