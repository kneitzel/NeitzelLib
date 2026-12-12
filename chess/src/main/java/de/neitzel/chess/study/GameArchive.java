package de.neitzel.chess.study;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Local collection with a rebuildable metadata index over native game documents. */
public final class GameArchive {

    /** Directory containing one native file per persistent document identity. */
    private final Path directory;

    /**
     * Configures a collection directory, which may be created on first save.
     *
     * @param directory local archive location
     */
    public GameArchive(Path directory) {
        this.directory = directory.toAbsolutePath();
    }

    /**
     * Atomically saves a document under its identity.
     *
     * @param document independent snapshot to save
     * @throws IOException if the archive cannot be created or the write fails
     */
    public void save(GameDocument document) throws IOException {
        Files.createDirectories(directory);
        GameDocuments.write(path(document.id()), document);
    }

    /**
     * Opens a matching native document by identity.
     *
     * @param id archive identity
     * @return complete game with that identity
     * @throws IOException if missing, unreadable or identified incorrectly
     */
    public GameDocument open(UUID id) throws IOException {
        GameDocument result = GameDocuments.read(path(id));
        if (!id.equals(result.id())) {
            throw new IOException("Archive filename and document identity do not match");
        }
        return result;
    }

    /**
     * Scans current headers and rebuilds the in-memory metadata index.
     *
     * @return searchable index and failures for individual files
     * @throws IOException if the archive directory itself cannot be read
     */
    public Index rebuild() throws IOException {
        var entries = new ArrayList<Entry>();
        var failures = new ArrayList<Unreadable>();
        if (Files.notExists(directory)) {
            return new Index(entries, failures);
        }
        try (var paths = Files.list(directory)) {
            for (var source : paths.filter(file -> file.getFileName().toString().endsWith(GameDocuments.EXTENSION)).toList()) {
                try {
                    var header = GameDocuments.readHeader(source);
                    if (!path(header.id()).equals(source)) {
                        throw new IOException("Archive filename and document identity do not match");
                    }
                    entries.add(new Entry(header.id(), header.tags()));
                } catch (IOException failure) {
                    failures.add(new Unreadable(source, failure.getMessage()));
                }
            }
        }
        entries.sort(Comparator.comparing(Entry::date).reversed().thenComparing(entry -> entry.id().toString()));
        return new Index(entries, failures);
    }

    /**
     * Resolves the canonical filename for an archive identity.
     *
     * @param id persistent document ID
     * @return path within the configured directory
     */
    private Path path(UUID id) {
        return directory.resolve(Objects.requireNonNull(id, "id").toString() + GameDocuments.EXTENSION);
    }

    /**
     * One document's identifying metadata.
     *
     * @param id document identity, independent of player names
     * @param tags PGN metadata fields without loading the game tree
     */
    public record Entry(UUID id, Map<String, String> tags) {

        /** Copies the metadata for independent index queries.
         * @param id document identity, independent of player names
         * @param tags PGN metadata fields without loading the game tree
         */
        public Entry {
            tags = Map.copyOf(tags);
        }

        /**
         * Returns the recorded date.
         *
         * @return date tag, or an empty string
         */
        public String date() {
            return tags.getOrDefault("Date", "");
        }
    }

    /**
     * Case-insensitive substring filters with an empty value matching all entries.
     *
     * @param player either player's name
     * @param date full date or partial date
     * @param result full or partial result code
     * @param opening opening name or ECO code
     */
    public record Query(String player, String date, String result, String opening) {

        /** Selects all entries. */
        public static final Query ALL = new Query("", "", "", "");

        /**
         * Tests the query against an indexed set of tags.
         *
         * @param entry searchable metadata
         * @return whether the entry matches all filters
         */
        boolean matches(Entry entry) {
            var tags = entry.tags();
            return (matches(tags.get("White"), player) || matches(tags.get("Black"), player))
                    && matches(entry.date(), date) && matches(tags.get("Result"), result)
                    && (matches(tags.get("ECO"), opening) || matches(tags.get("Opening"), opening));
        }

        /**
         * Compares user-entered and stored metadata case insensitively.
         *
         * @param value indexed field, possibly null
         * @param query requested substring
         * @return whether the filter is empty or contained in the field
         */
        private static boolean matches(String value, String query) {
            String needle = query.strip().toLowerCase(Locale.ROOT);
            return needle.isEmpty() || value != null && value.toLowerCase(Locale.ROOT).contains(needle);
        }
    }

    /**
     * An archive rebuild result that remains useful when some entries failed.
     *
     * @param entries verified metadata
     * @param unreadable malformed or inaccessible archive files
     */
    public record Index(List<Entry> entries, List<Unreadable> unreadable) {

        /** Captures the rebuild result in immutable lists.
         * @param entries verified metadata
         * @param unreadable malformed or inaccessible archive files
         */
        public Index {
            entries = List.copyOf(entries);
            unreadable = List.copyOf(unreadable);
        }

        /**
         * Searches the rebuilt index using its deterministic order.
         *
         * @param query filters requested by the caller
         * @return matching entries, with archive identity retained
         */
        public List<Entry> search(Query query) {
            return entries.stream().filter(query::matches).toList();
        }
    }

    /**
     * Diagnostic for a file that could not be indexed.
     *
     * @param path affected file
     * @param reason failure text
     */
    public record Unreadable(Path path, String reason) {
    }
}
