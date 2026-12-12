package de.neitzel.chess.study;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.notation.UciMove;

/** Builds a reproducible offline corpus from one licensed PGN input stream. */
public final class PgnCorpus {

    /** Archive entry containing the accepted canonical movetext. */
    private static final String GAMES_ENTRY = "games.pgn";
    /** Archive entry containing provenance and validation totals. */
    private static final String MANIFEST_ENTRY = "manifest.properties";
    /** Fixed entry timestamp for reproducible archive output. */
    private static final LocalDateTime ZIP_TIME = LocalDateTime.of(1980, 1, 1, 0, 0);
    /** Identity inputs that distinguish independent games with the same line. */
    private static final List<String> IDENTITY_TAGS = List.of("White", "Black", "Date", "Round", "Result");

    /** Utility class. */
    private PgnCorpus() {
    }

    /**
     * Source and filter settings used to build the corpus.
     *
     * @param source public origin of the input
     * @param license explicit license identifier, such as CC0-1.0
     * @param minimumElo required rating for both sides, or zero to ignore rating
     */
    public record Options(URI source, String license, int minimumElo) {

        /**
         * Validates reproducible, single-line provenance values.
         *
         * @param source public origin of the input
         * @param license explicit license identifier, such as CC0-1.0
         * @param minimumElo required rating for both sides, or zero to ignore rating
         * @throws IllegalArgumentException if the origin is relative, the license is invalid or Elo is negative
         */
        public Options {
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(license, "license");
            if (!source.isAbsolute() || !license.matches("[A-Za-z0-9.+-]+") || minimumElo < 0) {
                throw new IllegalArgumentException("Expected an absolute source, license identifier and nonnegative Elo");
            }
        }
    }

    /**
     * Provenance and counters for a successful import.
     *
     * @param options source and filters
     * @param accepted games written
     * @param duplicates repeated games skipped
     * @param filtered games excluded by the configured quality filters
     * @param sourceSha256 digest of the original input bytes
     * @param gamesSha256 digest of the canonical games entry
     */
    public record Manifest(Options options, long accepted, long duplicates, long filtered, String sourceSha256,
                           String gamesSha256) {

        /**
         * Emits the stable manifest order used in the corpus file.
         *
         * @return plain-text manifest
         */
        private String contents() {
            return "formatVersion=1\nsource=" + options.source().toASCIIString() + "\nlicense=" + options.license()
                    + "\nminimumElo=" + options.minimumElo() + "\naccepted=" + accepted + "\nduplicates=" + duplicates
                    + "\nfiltered=" + filtered + "\nsourceSha256=" + sourceSha256 + "\ngamesSha256=" + gamesSha256 + "\n";
        }
    }

    /**
     * Builds a corpus and publishes it as one atomic archive.
     *
     * @param input UTF-8 PGN input file
     * @param output archive file to replace after a complete import
     * @param options metadata and quality filters
     * @param cancelled checked between records and before publication
     * @return manifest of the committed archive
     * @throws IOException if the input, output or atomic publication fails
     * @throws IllegalArgumentException if a game is malformed
     * @throws CancellationException if the import was cancelled
     */
    public static Manifest build(Path input, Path output, Options options, BooleanSupplier cancelled) throws IOException {
        Path destination = output.toAbsolutePath().normalize();
        if (input.toAbsolutePath().normalize().equals(destination)
                || Files.exists(destination) && Files.isSameFile(input, destination)) {
            throw new IllegalArgumentException("The corpus cannot replace its own PGN input");
        }
        checkCancellation(cancelled);
        Path temporary = Files.createTempFile(destination.getParent(), "pgn-corpus-", ".tmp");
        try {
            Manifest manifest = writeCorpus(input, temporary, options, cancelled);
            checkCancellation(cancelled);
            Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return manifest;
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /**
     * Reads accepted games from an existing corpus without loading the complete archive.
     *
     * @param corpus archive produced by this class
     * @param consumer recipient of each parsed game
     * @throws IOException if the archive or game stream cannot be read
     */
    public static void readGames(Path corpus, Consumer<VariationTree> consumer) throws IOException {
        try (ZipFile zip = new ZipFile(corpus.toFile())) {
            ZipEntry entry = zip.getEntry(GAMES_ENTRY);
            if (entry == null || zip.getEntry(MANIFEST_ENTRY) == null) {
                throw new IOException("Missing corpus games or manifest entry");
            }
            try (var reader = new InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8.newDecoder())) {
                Pgn.readGames(reader, consumer);
            }
        }
    }

    /**
     * Streams the source through the filter and writes both archive entries.
     *
     * @param input source PGN file
     * @param output temporary archive
     * @param options filter and provenance
     * @param cancelled cancellation check
     * @return manifest of the generated content
     * @throws IOException if either stream fails
     */
    private static Manifest writeCorpus(Path input, Path output, Options options, BooleanSupplier cancelled) throws IOException {
        var sourceDigest = sha256();
        try (var inputBytes = new DigestInputStream(Files.newInputStream(input), sourceDigest);
             var reader = new InputStreamReader(inputBytes, StandardCharsets.UTF_8.newDecoder());
             var zip = new ZipOutputStream(Files.newOutputStream(output))) {
            zip.putNextEntry(entry(GAMES_ENTRY));
            var writer = new CorpusWriter(zip, options, cancelled);
            try {
                Pgn.readGames(reader, writer::accept);
            } catch (UncheckedIOException failure) {
                throw failure.getCause();
            }
            zip.closeEntry();
            Manifest manifest = writer.manifest(hex(sourceDigest));
            zip.putNextEntry(entry(MANIFEST_ENTRY));
            zip.write(manifest.contents().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            return manifest;
        }
    }

    /**
     * Creates an archive entry with reproducible metadata.
     *
     * @param name entry name
     * @return entry ready to write
     */
    private static ZipEntry entry(String name) {
        ZipEntry entry = new ZipEntry(name);
        entry.setTimeLocal(ZIP_TIME);
        return entry;
    }

    /**
     * Checks for a cancellation before publishing additional work.
     *
     * @param cancelled cancellation signal
     */
    private static void checkCancellation(BooleanSupplier cancelled) {
        if (cancelled.getAsBoolean()) {
            throw new CancellationException("Corpus import cancelled");
        }
    }

    /**
     * Creates a new SHA-256 digest.
     *
     * @return digest for one file or logical record
     */
    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required by the Java runtime", exception);
        }
    }

    /**
     * Finalizes a digest in lowercase hexadecimal.
     *
     * @param digest digest ready to finalize
     * @return hexadecimal checksum
     */
    private static String hex(MessageDigest digest) {
        return HexFormat.of().formatHex(digest.digest());
    }

    /**
     * Derives a deduplication identity from the start, main line and stable identifying tags.
     *
     * @param game parsed game
     * @return SHA-256 identity digest
     */
    private static String identity(VariationTree game) {
        var fields = new ArrayList<String>();
        VariationTree.Node node = game.node(VariationTree.ROOT);
        fields.add(Fen.format(node.position()));
        while (!node.children().isEmpty()) {
            node = game.node(node.children().getFirst());
            fields.add(UciMove.format(node.move().orElseThrow()));
        }
        for (String tag : IDENTITY_TAGS) {
            fields.add(game.tags().getOrDefault(tag, ""));
        }
        var digest = sha256();
        for (String field : fields) {
            digest.update((field.length() + ":").getBytes(StandardCharsets.UTF_8));
            digest.update(field.getBytes(StandardCharsets.UTF_8));
        }
        return hex(digest);
    }

    /** Writes accepted records and retains only deduplication identities and counters. */
    private static final class CorpusWriter {

        /** Current games archive entry. */
        private final ZipOutputStream output;
        /** Filters and provenance. */
        private final Options options;
        /** Request cancellation signal. */
        private final BooleanSupplier cancelled;
        /** Identities of previously accepted games. */
        private final Set<String> seen = new HashSet<>();
        /** Digest of canonical record bytes. */
        private final MessageDigest gamesDigest = sha256();
        /** Number of written games. */
        private long accepted;
        /** Number of repeated games skipped. */
        private long duplicates;
        /** Number of filtered games skipped. */
        private long filtered;

        /**
         * Starts writing records to the current archive entry.
         *
         * @param output open archive
         * @param options filtering options
         * @param cancelled cancellation signal
         */
        private CorpusWriter(ZipOutputStream output, Options options, BooleanSupplier cancelled) {
            this.output = output;
            this.options = options;
            this.cancelled = cancelled;
        }

        /**
         * Writes one parsed game if it is finished, rated as requested and distinct.
         *
         * @param game game to process
         */
        private void accept(VariationTree game) {
            checkCancellation(cancelled);
            if (game.tags().get("Result").equals("*")
                    || !game.tags().getOrDefault("Variant", "Standard").equalsIgnoreCase("Standard")
                    || !hasRequiredRating(game.tags().get("WhiteElo"))
                    || !hasRequiredRating(game.tags().get("BlackElo"))) {
                filtered++;
                return;
            }
            if (!seen.add(identity(game))) {
                duplicates++;
                return;
            }
            byte[] content = (Pgn.format(game) + "\n").getBytes(StandardCharsets.UTF_8);
            try {
                output.write(content);
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
            gamesDigest.update(content);
            accepted++;
        }

        /**
         * Checks a rating against the optional minimum.
         *
         * @param rating tag value, possibly absent or nonnumeric
         * @return whether the rating filter accepts the value
         */
        private boolean hasRequiredRating(String rating) {
            if (options.minimumElo() == 0) {
                return true;
            }
            try {
                return Integer.parseInt(rating) >= options.minimumElo();
            } catch (NumberFormatException exception) {
                return false;
            }
        }

        /**
         * Finalizes the manifest at the end of the source.
         *
         * @param sourceSha256 digest of the input bytes
         * @return verification metadata for the archive
         */
        private Manifest manifest(String sourceSha256) {
            return new Manifest(options, accepted, duplicates, filtered, sourceSha256, hex(gamesDigest));
        }
    }
}
