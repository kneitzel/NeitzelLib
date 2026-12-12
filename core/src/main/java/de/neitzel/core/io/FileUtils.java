package de.neitzel.core.io;

import lombok.extern.slf4j.Slf4j;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.UnsupportedEncodingException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * A utility class for file-related operations. This class provides functionalities
 * for handling files and directories in an efficient manner.
 */
@Slf4j
public class FileUtils {

    /** Pattern for sortable file timestamps with millisecond precision. */
    private static final String DEBUG_FILE_TIMESTAMP_PATTERN = "yyyy-MM-dd_HH_mm_ss_SSS";

    /**
     * Legacy mutable formatter for debug file timestamps.
     *
     * @deprecated Use {@link #formatDebugFileTimestamp(Instant)} for UTC, or
     * {@link #formatDebugFileTimestamp(Instant, ZoneId)} to select a time zone explicitly.
     */
    @Deprecated
    public static final SimpleDateFormat DEBUG_FILE_TIMESTAMP_FORMAT =
            new SimpleDateFormat(DEBUG_FILE_TIMESTAMP_PATTERN);

    /** Immutable formatter shared by the debug file timestamp methods. */
    private static final DateTimeFormatter DEBUG_FILE_TIMESTAMP =
            DateTimeFormatter.ofPattern(DEBUG_FILE_TIMESTAMP_PATTERN, Locale.ROOT);

    /**
     * Formats a debug file timestamp in UTC.
     *
     * @param instant timestamp to format
     * @return UTC timestamp using the pattern {@code yyyy-MM-dd_HH_mm_ss_SSS}
     */
    public static String formatDebugFileTimestamp(Instant instant) {
        return formatDebugFileTimestamp(instant, ZoneOffset.UTC);
    }

    /**
     * Formats a debug file timestamp in the supplied time zone using locale-independent digits.
     *
     * @param instant timestamp to format
     * @param zone time zone in which to express the timestamp
     * @return timestamp using the pattern {@code yyyy-MM-dd_HH_mm_ss_SSS}
     */
    public static String formatDebugFileTimestamp(Instant instant, ZoneId zone) {
        return DEBUG_FILE_TIMESTAMP.format(instant.atZone(zone));
    }

    /**
     * Default fallback encoding for files opened without an explicit encoding.
     * <p>
     * This constant represents the `ISO-8859-15` encoding, which is a standardized
     * character set encoding, commonly used in contexts where backward compatibility
     * with `ISO-8859-1` is required, but with support for certain additional characters,
     * such as the euro currency symbol (€).
     */
    public static final String DEFAULT_CHECK_ENCODING = "ISO-8859-15";

    /**
     * Specifies the default buffer size used for data processing operations.
     * <p>
     * This constant represents the size of the buffer in bytes, set to 1024,
     * and is typically utilized in input/output operations to optimize performance
     * by reducing the number of read/write calls.
     */
    public static final int BUFFER_SIZE = 1024;

    /**
     * Private constructor to prevent instantiation of the utility class.
     * This utility class is not meant to be instantiated, as it only provides
     * static utility methods for array-related operations.
     *
     * @throws UnsupportedOperationException always, to indicate that this class
     *                                       should not be instantiated.
     */
    private FileUtils() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Validates the complete file as UTF-8. An empty file or an ASCII-only file is valid UTF-8.
     *
     * @param file file whose bytes to validate
     * @return whether the entire file can be decoded as UTF-8
     * @throws IOException if the file cannot be opened or read
     */
    public static boolean isUTF8(final File file) throws IOException {
        return inspectUtf8(file).valid();
    }

    /**
     * Validates the file as UTF-8 regardless of the former comparison encoding.
     *
     * @param file file whose bytes to validate
     * @param checkEncoding former comparison encoding, retained for source compatibility
     * @return whether the entire file can be decoded as UTF-8
     * @throws IOException if the file cannot be opened or read
     */
    public static boolean isUTF8(final File file, final String checkEncoding) throws IOException {
        return isUTF8(file);
    }

    /**
     * Indicates whether automatic detection should select UTF-8 over a caller's fallback.
     *
     * @param file file whose bytes to inspect
     * @return whether the file is valid UTF-8 with a BOM or at least one multibyte character
     * @throws IOException if an I/O error occurs or a UTF-8 BOM precedes malformed input
     */
    static boolean shouldReadAsUtf8(File file) throws IOException {
        Utf8Inspection inspection = inspectUtf8(file);
        if (inspection.bom() && !inspection.valid()) {
            throw new IOException("Malformed UTF-8 after byte order mark in " + file);
        }
        return inspection.valid() && (inspection.bom() || inspection.multibyte());
    }

    /**
     * Records the encoding evidence found while decoding a file.
     *
     * @param valid whether decoding reached the end without malformed input
     * @param bom whether the file starts with the UTF-8 byte order mark
     * @param multibyte whether a non-ASCII character was decoded
     */
    private record Utf8Inspection(boolean valid, boolean bom, boolean multibyte) {}

    /**
     * Decodes the file with a strict decoder that carries partial sequences across buffer boundaries.
     *
     * @param file file whose bytes to inspect
     * @return the observed encoding evidence
     * @throws IOException if the file cannot be opened or read
     */
    private static Utf8Inspection inspectUtf8(File file) throws IOException {
        try (var input = new BufferedInputStream(new FileInputStream(file))) {
            boolean bom = consumeUtf8Bom(input);
            try (var reader = new InputStreamReader(input, StandardCharsets.UTF_8.newDecoder())) {
                char[] buffer = new char[BUFFER_SIZE];
                boolean multibyte = false;
                for (int count; (count = reader.read(buffer)) != -1;) {
                    for (int i = 0; !multibyte && i < count; i++) {
                        multibyte = buffer[i] > 0x7f;
                    }
                }
                return new Utf8Inspection(true, bom, multibyte);
            } catch (CharacterCodingException malformed) {
                return new Utf8Inspection(false, bom, false);
            }
        }
    }

    /**
     * Checks whether the file starts with a UTF-8 byte order mark.
     *
     * @param file file whose first bytes to inspect
     * @return whether the first three bytes form the UTF-8 byte order mark
     * @throws IOException if the file cannot be opened or read
     */
    public static boolean hasUTF8BOM(final File file) throws IOException {
        try (var input = new BufferedInputStream(new FileInputStream(file))) {
            return consumeUtf8Bom(input);
        }
    }

    /**
     * Skips an initial UTF-8 byte order mark and otherwise leaves the byte position unchanged.
     *
     * @param input buffered stream positioned at the start of the file
     * @return whether the mark was consumed
     * @throws IOException if the prefix cannot be read or the stream cannot reset
     */
    private static boolean consumeUtf8Bom(BufferedInputStream input) throws IOException {
        input.mark(3);
        if (input.read() == 0xef && input.read() == 0xbb && input.read() == 0xbf) {
            return true;
        }
        input.reset();
        return false;
    }

    /**
     * Resolves an encoding while preserving the stream API's checked failure.
     * @param name encoding requested by the caller
     * @return the supported charset
     * @throws UnsupportedEncodingException for an invalid or unknown name
     */
    static Charset encoding(String name) throws UnsupportedEncodingException {
        try {
            return Charset.forName(name);
        } catch (IllegalArgumentException invalid) {
            throw new UnsupportedEncodingException(name);
        }
    }

    /**
     * Converts the content of a text file from one character encoding format to another.
     * <p>
     * This method reads the input text file using the specified source encoding and writes
     * the content to the output text file in the specified target encoding.
     *
     * @param inFile       The input text file to be converted. Must not be null.
     * @param sourceFormat The character encoding of the input file. Must not be null or empty.
     * @param outFile      The output text file to write the converted content to. Must not be null.
     * @param targetFormat The character encoding to be used for the output file. Must not be null or empty.
     * @throws IOException if the paths name the same file, an encoding is unsupported, or reading or writing fails
     */
    public static void convertTextFile(final File inFile, final String sourceFormat, final File outFile, final String targetFormat) throws IOException {
        if (Files.exists(outFile.toPath()) && Files.isSameFile(inFile.toPath(), outFile.toPath())) {
            throw new IOException("Source and destination refer to the same file");
        }
        // Validate both encodings before opening the destination for writing.
        Charset source = encoding(sourceFormat);
        Charset target = encoding(targetFormat);
        char[] buffer = new char[BUFFER_SIZE];

        int charsRead, startIndex;
        boolean first = true;
        try (InputStreamReader reader = new InputStreamReader(new FileInputStream(inFile), source);
             OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(outFile), target)) {

            while ((charsRead = reader.read(buffer, 0, BUFFER_SIZE)) > 0) {
                startIndex = 0;

                if (first) {
                    // Check UTF-8 BOM
                    if (buffer[0] == 0xFEFF) {
                        log.info("BOM found!");
                        startIndex = 1;
                    }

                    first = false;
                }

                writer.write(buffer, startIndex, charsRead - startIndex);
            }

        } catch (IOException ex) {
            log.error("Exception when converting Textfile.", ex);
            throw ex;
        }
    }

    /**
     * Opens a file with automatic UTF-8 detection and the supplied fallback.
     *
     * @param filename file to read
     * @param expectedFormat fallback charset name
     * @return reader owned by the caller
     * @throws IOException if detection or opening fails
     */
    public static InputStreamReader createUniversalFileReader(final String filename, final String expectedFormat) throws IOException {
        return createUniversalFileReader(new File(filename), expectedFormat);
    }

    /**
     * Opens a file with automatic UTF-8 detection and the supplied fallback.
     *
     * @param file file to read
     * @param expectedFormat fallback charset name
     * @return reader owned by the caller
     * @throws IOException if detection or opening fails
     */
    public static InputStreamReader createUniversalFileReader(final File file, final String expectedFormat) throws IOException {
        return createUniversalFileReader(file, expectedFormat, true);
    }

    /**
     * Opens a reader using the supplied encoding or automatic UTF-8 detection.
     * With detection enabled, valid UTF-8 with a BOM or multibyte characters takes precedence.
     * Empty, ASCII-only and malformed input without a BOM uses the fallback. A UTF-8 BOM
     * followed by malformed bytes is reported as an error. When UTF-8 is selected by either
     * route, the reader skips an initial UTF-8 BOM.
     *
     * @param file file to read
     * @param expectedFormat charset name used when UTF-8 detection is disabled or falls back
     * @param acceptUTF8 whether to detect UTF-8 before choosing a charset
     * @return reader owned by the caller
     * @throws IOException if detection or opening fails or the selected charset is unsupported
     */
    public static InputStreamReader createUniversalFileReader(final File file, final String expectedFormat, final boolean acceptUTF8) throws IOException {
        Charset charset = acceptUTF8 && shouldReadAsUtf8(file) ? StandardCharsets.UTF_8 : encoding(expectedFormat);
        var input = new BufferedInputStream(new FileInputStream(file));
        try {
            if (charset.equals(StandardCharsets.UTF_8)) {
                consumeUtf8Bom(input);
            }
            return new InputStreamReader(input, charset);
        } catch (IOException | RuntimeException | Error failure) {
            try {
                input.close();
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    /**
     * Retrieves the parent directory of the given file or directory path.
     * <p>
     * If the given path does not have a parent directory, it defaults to returning the
     * current directory represented by ".".
     *
     * @param filename The file or directory path for which the parent directory is to be retrieved.
     * @return The parent directory of the given path, or "." if no parent directory exists.
     */
    public static String getParentDirectory(final String filename) {
        File file = new File(filename);
        return file.getParent() != null ? file.getParent() : ".";
    }

    /**
     * Extracts the name of a file from the given file path.
     *
     * @param filename The full path or name of the file. Must not be null.
     * @return The name of the file without any directory path.
     */
    public static String getFilename(final String filename) {
        File file = new File(filename);
        return file.getName();
    }

    /**
     * Reads the content of a file and returns it as a string, joining all lines with the system line separator.
     *
     * @param filename The name of the file to be read.
     * @return A string containing the content of the file with all lines joined by the system line separator.
     * @throws IOException If an I/O error occurs while reading the file.
     */
    public static String readFileContent(final String filename) throws IOException {
        try (BufferedReader reader = new BufferedReader(createUniversalFileReader(filename))) {
            return reader.lines().collect(Collectors.joining(System.lineSeparator()));
        }
    }

    /**
     * Creates a universal file reader for the specified file name.
     * This method initializes and returns an InputStreamReader to read
     * the content of the given file.
     *
     * @param filename The name or path of the file to be read.
     * @return An InputStreamReader for reading the specified file.
     * @throws IOException If an I/O error occurs while creating the file reader.
     */
    public static InputStreamReader createUniversalFileReader(final String filename) throws IOException {
        return createUniversalFileReader(new File(filename));
    }

    /**
     * Creates a universal file reader for the specified file using the default encoding and configuration.
     *
     * @param file The file to be read. Must not be null.
     * @return An InputStreamReader configured to read the specified file.
     * @throws IOException If an I/O error occurs while creating the reader.
     */
    public static InputStreamReader createUniversalFileReader(final File file) throws IOException {
        return createUniversalFileReader(file, DEFAULT_CHECK_ENCODING, true);
    }

    /**
     * Writes the given content to the specified file path. If the file already exists, it will be overwritten.
     *
     * @param path    The path of the file to write to. Must not be null and must be writable.
     * @param content The content to be written to the file. Must not be null.
     * @throws IOException If an I/O error occurs during writing to the file.
     */
    public static void writeFile(final Path path, final String content) throws IOException {
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(path.toFile()))) {
            writer.write(content);
        }
    }

    /**
     * Deletes the specified file or directory. If the target is a directory, all its contents,
     * including subdirectories and files, will be deleted recursively.
     * If the target file or directory does not exist, the method immediately returns {@code true}.
     *
     * @param targetFile the {@code Path} of the file or directory to be deleted
     * @return {@code true} if the target file or directory was successfully deleted,
     * or if it does not exist; {@code false} if an error occurred during deletion
     */
    public static boolean remove(Path targetFile) {
        if (!Files.exists(targetFile)) {
            return true;
        }

        if (Files.isDirectory(targetFile)) {
            return removeDirectory(targetFile);
        }

        return targetFile.toFile().delete();
    }

    /**
     * Deletes the specified directory and all its contents, including subdirectories and files.
     * The method performs a recursive deletion, starting with the deepest entries in the directory tree.
     * If the directory does not exist, the method immediately returns true.
     *
     * @param targetDir the {@code Path} of the directory to be deleted
     * @return {@code true} if the directory and all its contents were successfully deleted
     * or if the directory does not exist; {@code false} if an error occurred during deletion
     */
    public static boolean removeDirectory(Path targetDir) {
        if (!Files.exists(targetDir)) {
            return true;
        }

        if (!Files.isDirectory(targetDir)) {
            return false;
        }

        try {
            Files.walk(targetDir)
                    .sorted((a, b) -> b.compareTo(a))
                    .forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (Exception ignored) {
                        }
                    });
        } catch (IOException ignored) {
            return false;
        }

        return true;
    }

}
