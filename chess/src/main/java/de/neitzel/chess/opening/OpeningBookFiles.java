package de.neitzel.chess.opening;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.Reader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.notation.UciMove;
import de.neitzel.chess.study.Pgn;
import de.neitzel.chess.study.VariationTree;

/** Reads opening names and stores the combined index in a versioned offline file. */
public final class OpeningBookFiles {

    /** Schema identifier for this index format. */
    private static final String SCHEMA = "nchess-opening-book-1";

    /** Utility class. */
    private OpeningBookFiles() {
    }

    /**
     * Adds named openings from the Lichess eco, name and PGN TSV export.
     *
     * @param input TSV character stream owned by the caller
     * @param source public origin to keep with each name
     * @param builder dataset under construction
     * @throws IOException if the stream or a data row is invalid
     */
    public static void addNames(Reader input, URI source, OpeningBook.Builder builder) throws IOException {
        var reader = input instanceof BufferedReader buffered ? buffered : new BufferedReader(input);
        if (!"eco\tname\tpgn".equals(reader.readLine())) {
            throw new IOException("Expected Lichess opening columns eco, name and pgn");
        }
        int number = 1;
        for (String line; (line = reader.readLine()) != null; ) {
            number++;
            if (line.isBlank()) {
                continue;
            }
            String[] fields = line.split("\t", -1);
            try {
                if (fields.length != 3) {
                    throw new IllegalArgumentException("Expected three opening fields");
                }
                List<VariationTree> parsed = Pgn.parse(fields[2] + " *");
                VariationTree game = parsed.getFirst();
                var moves = new ArrayList<Move>();
                VariationTree.Node node = game.node(VariationTree.ROOT);
                while (!node.children().isEmpty()) {
                    node = game.node(node.children().getFirst());
                    moves.add(node.move().orElseThrow());
                }
                builder.addName(new OpeningBook.Name(fields[0], fields[1], source), moves);
            } catch (IllegalArgumentException | java.util.NoSuchElementException failure) {
                throw new IOException("Invalid opening name row " + number, failure);
            }
        }
    }

    /**
     * Writes an offline opening dataset, replacing the destination atomically.
     *
     * @param destination output index path
     * @param book dataset to serialize
     * @throws IOException if writing or the atomic rename fails
     */
    public static void write(Path destination, OpeningBook book) throws IOException {
        Path output = destination.toAbsolutePath().normalize();
        Path temporary = Files.createTempFile(output.getParent(), "opening-book-", ".tmp");
        try {
            try (BufferedWriter writer = Files.newBufferedWriter(temporary)) {
                writer.write(SCHEMA + "\t" + escape(book.metadata().version()) + "\t"
                        + book.metadata().statisticsSource().toASCIIString() + "\n");
                for (var item : new TreeMap<>(book.entries()).entrySet()) {
                    for (OpeningBook.Name name : item.getValue().names()) {
                        writer.write(String.join("\t", "N", item.getKey(), name.eco(), escape(name.title()),
                                name.source().toASCIIString()) + "\n");
                    }
                    for (OpeningBook.Statistics move : item.getValue().candidates()) {
                        writer.write(String.join("\t", "S", item.getKey(), UciMove.format(move.move()),
                                Long.toString(move.wins()), Long.toString(move.draws()), Long.toString(move.losses()))
                                + "\n");
                    }
                }
            }
            Files.move(temporary, output, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /**
     * Loads the named and statistical records from a supported dataset.
     *
     * @param input opening file to load
     * @return the reconstructed data
     * @throws IOException if the format or its contents are invalid
     */
    public static OpeningBook read(Path input) throws IOException {
        try (BufferedReader reader = Files.newBufferedReader(input)) {
            return read(reader);
        }
    }

    /**
     * Decodes the same index from a caller-owned reader, including packaged resources.
     *
     * @param input decoded UTF-8 data
     * @return immutable, validated index
     * @throws IOException for malformed records, duplicate candidates or illegal moves
     */
    public static OpeningBook read(Reader input) throws IOException {
        var reader = input instanceof BufferedReader buffered ? buffered : new BufferedReader(input);
        String first = reader.readLine();
        String[] header = first == null ? new String[0] : first.split("\t", -1);
        if (header.length != 3 || !header[0].equals(SCHEMA)) {
            throw new IOException("Unsupported opening book format");
        }
        int number = 1;
        try {
            var metadata = new OpeningBook.Metadata(unescape(header[1]), URI.create(header[2]));
            Map<String, List<OpeningBook.Name>> names = new HashMap<>();
            Map<String, List<OpeningBook.Statistics>> stats = new HashMap<>();
            for (String line; (line = reader.readLine()) != null; ) {
                number++;
                String[] fields = line.split("\t", -1);
                if (fields.length == 5 && fields[0].equals("N")) {
                    names.computeIfAbsent(fields[1], ignored -> new ArrayList<>())
                            .add(new OpeningBook.Name(fields[2], unescape(fields[3]), URI.create(fields[4])));
                } else if (fields.length == 6 && fields[0].equals("S")) {
                    stats.computeIfAbsent(fields[1], ignored -> new ArrayList<>())
                            .add(new OpeningBook.Statistics(UciMove.parse(fields[2]), Long.parseLong(fields[3]),
                                    Long.parseLong(fields[4]), Long.parseLong(fields[5])));
                } else {
                    throw new IllegalArgumentException("Invalid opening record");
                }
            }
            Map<String, OpeningBook.Entry> entries = new HashMap<>();
            names.forEach((key, items) -> entries.put(key, new OpeningBook.Entry(items, stats.getOrDefault(key, List.of()))));
            stats.forEach((key, items) -> entries.putIfAbsent(key, new OpeningBook.Entry(List.of(), items)));
            for (var entry : entries.entrySet()) {
                validate(entry.getKey(), entry.getValue());
            }
            return new OpeningBook(metadata, entries);
        } catch (IllegalArgumentException | ArithmeticException failure) {
            throw new IOException("Invalid opening book near line " + number, failure);
        }
    }

    /**
     * Rejects unreachable keys in the index format and ambiguous or illegal observations.
     *
     * @param key four canonical position fields
     * @param entry data indexed under that key
     * @throws IllegalArgumentException if the key or a candidate is invalid
     */
    private static void validate(String key, OpeningBook.Entry entry) {
        var position = Fen.parse(key + " 0 1");
        if (!key.equals(OpeningBook.key(position))) {
            throw new IllegalArgumentException("Noncanonical opening position");
        }
        var moves = new java.util.HashSet<Move>();
        for (var candidate : entry.candidates()) {
            if (candidate.samples() == 0 || !moves.add(candidate.move()) || !ChessRules.isLegal(position, candidate.move())) {
                throw new IllegalArgumentException("Expected a unique, legal, observed move");
            }
        }
    }

    /**
     * Encodes text containing arbitrary spacing without disturbing TSV separators.
     *
     * @param value text field
     * @return Base64 representation of the UTF-8 bytes
     */
    private static String escape(String value) {
        return Base64.getUrlEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Decodes the file's text representation.
     *
     * @param value Base64 field from the index
     * @return original UTF-8 text
     */
    private static String unescape(String value) {
        return new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
    }
}
