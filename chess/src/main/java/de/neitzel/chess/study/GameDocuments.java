package de.neitzel.chess.study;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import de.neitzel.chess.game.GameClock;
import de.neitzel.chess.game.GameResult;
import de.neitzel.chess.Side;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.notation.UciMove;

/** Reads and atomically writes versioned native chess game documents. */
public final class GameDocuments {

    /** File suffix recognized by the local archive. */
    public static final String EXTENSION = ".nchess";
    /** Current native format version. */
    private static final String VERSION = "1";
    /** Limits the working set when opening malformed or unexpectedly large data. */
    private static final long FILE_LIMIT = 64 * 1024 * 1024;
    /** Maximum entry count for a serialized map or list. */
    private static final int ENTRY_LIMIT = 100_000;

    /** Utility class. */
    private GameDocuments() {
    }

    /**
     * Writes a complete document and atomically replaces the requested target.
     *
     * @param target destination file
     * @param document independent snapshot to save
     * @throws IOException if the file exceeds the format limit or cannot be replaced safely
     */
    public static void write(Path target, GameDocument document) throws IOException {
        var fields = new Properties();
        var tree = document.tree();
        fields.setProperty("version", VERSION);
        fields.setProperty("id", document.id().toString());
        fields.setProperty("cursor", Long.toString(document.cursor()));
        fields.setProperty("start", Fen.format(tree.node(VariationTree.ROOT).position()));
        writeMap(fields, "tag.", tree.tags());
        var pending = new ArrayDeque<Long>();
        pending.add(VariationTree.ROOT);
        int visited = 0;
        while (!pending.isEmpty()) {
            requireCount(++visited);
            var node = tree.node(pending.remove());
            String key = "node." + node.id() + ".";
            node.move().ifPresent(move -> fields.setProperty(key + "move", UciMove.format(move)));
            fields.setProperty(key + "children", join(node.children()));
            writeList(fields, key + "before.", node.annotations().beforeMove());
            writeList(fields, key + "after.", node.annotations().afterMove());
            fields.setProperty(key + "nags", join(node.annotations().nags()));
            var evidence = document.analysis().get(node.id());
            if (evidence != null) {
                fields.setProperty(key + "analysis.engine", evidence.engine());
                fields.setProperty(key + "analysis.depth", Integer.toString(evidence.depth()));
                fields.setProperty(key + "analysis.data", evidence.dataVersion());
                fields.setProperty(key + "analysis.summary", evidence.summary());
                writeMap(fields, key + "analysis.parameter.", evidence.parameters());
            }
            pending.addAll(node.children());
        }
        document.played().ifPresent(played -> writePlayed(fields, played));
        Path absolute = target.toAbsolutePath();
        Path pendingFile = Files.createTempFile(absolute.getParent(), "nchess-doc-", ".pending");
        try {
            try (var writer = Files.newBufferedWriter(pendingFile)) {
                fields.store(writer, "Native NChess game document");
            }
            if (Files.size(pendingFile) > FILE_LIMIT) {
                throw new IOException("Game document exceeds the native file size limit");
            }
            try (var channel = FileChannel.open(pendingFile, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            Files.move(pendingFile, absolute, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(pendingFile);
        }
    }

    /**
     * Replays every serialized edge and restores its annotations, ID and ordering.
     *
     * @param source file to open
     * @return complete validated game document
     * @throws IOException if the file is unreadable, malformed or unsupported
     */
    public static GameDocument read(Path source) throws IOException {
        Properties fields = load(source);
        try {
            var info = header(fields);
            var tree = new VariationTree(Fen.parse(field(fields, "start")));
            tree.setTags(info.tags());
            var analysis = new LinkedHashMap<Long, GameDocument.AnalysisNote>();
            var pending = new ArrayDeque<Long>();
            pending.add(VariationTree.ROOT);
            int visited = 0;
            while (!pending.isEmpty()) {
                long id = pending.remove();
                if (++visited > ENTRY_LIMIT) {
                    throw new IllegalArgumentException("Too many variation nodes");
                }
                String key = "node." + id + ".";
                var nags = tokens(field(fields, key + "nags")).stream().map(Integer::parseInt).toList();
                tree.annotate(id, new NodeAnnotations(readList(fields, key + "before."), readList(fields, key + "after."), nags));
                if (fields.containsKey(key + "analysis.engine")) {
                    analysis.put(id, new GameDocument.AnalysisNote(field(fields, key + "analysis.engine"),
                            readMap(fields, key + "analysis.parameter."), Integer.parseInt(field(fields, key + "analysis.depth")),
                            field(fields, key + "analysis.data"), field(fields, key + "analysis.summary")));
                }
                for (String token : tokens(field(fields, key + "children"))) {
                    long child = Long.parseLong(token);
                    tree.restoreEdge(id, UciMove.parse(field(fields, "node." + child + ".move")), child);
                    pending.add(child);
                }
            }
            return new GameDocument(info.id(), tree, Long.parseLong(field(fields, "cursor")), readPlayed(fields), analysis);
        } catch (IllegalArgumentException | ArithmeticException | IllegalStateException | NoSuchElementException invalid) {
            throw new IOException("Invalid chess document " + source.getFileName() + ": " + invalid.getMessage(), invalid);
        }
    }

    /**
     * Reads the archive identity and tags without building the position tree.
     *
     * @param source native document
     * @return metadata for collection indexing
     * @throws IOException if the header cannot be read or uses another version
     */
    static Header readHeader(Path source) throws IOException {
        try {
            return header(load(source));
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid chess document header " + source.getFileName(), invalid);
        }
    }

    /**
     * Loads a bounded properties document using UTF-8.
     *
     * @param source file to open
     * @return complete validated property syntax
     * @throws IOException if loading or syntax validation fails
     */
    private static Properties load(Path source) throws IOException {
        if (Files.size(source) > FILE_LIMIT) {
            throw new IOException("Chess document exceeds the native file size limit");
        }
        var fields = new Properties();
        try (var reader = Files.newBufferedReader(source)) {
            fields.load(reader);
        } catch (IllegalArgumentException malformed) {
            throw new IOException("Invalid chess document syntax", malformed);
        }
        return fields;
    }

    /**
     * Decodes the format version and archive index fields.
     *
     * @param fields native document fields
     * @return document ID and tags
     */
    private static Header header(Properties fields) {
        if (!VERSION.equals(field(fields, "version"))) {
            throw new IllegalArgumentException("Unsupported chess document version");
        }
        return new Header(UUID.fromString(field(fields, "id")), readMap(fields, "tag."));
    }

    /**
     * Encodes the played chronology and a portable clock snapshot.
     *
     * @param fields destination properties
     * @param played played line, result and clock context
     */
    private static void writePlayed(Properties fields, GameDocument.PlayedGame played) {
        var time = played.clock();
        fields.setProperty("played.moves", played.moves().stream().map(UciMove::format).collect(Collectors.joining(" ")));
        fields.setProperty("played.reason", played.outcome().map(result -> result.reason().name()).orElse(""));
        fields.setProperty("played.winner", played.outcome().flatMap(GameResult::winner).map(Side::name).orElse(""));
        fields.setProperty("time.initial", Long.toString(time.settings().initial().toNanos()));
        fields.setProperty("time.increment", Long.toString(time.settings().increment().toNanos()));
        fields.setProperty("time.white", Long.toString(time.white().toNanos()));
        fields.setProperty("time.black", Long.toString(time.black().toNanos()));
        fields.setProperty("time.active", time.active().name());
        fields.setProperty("time.running", Boolean.toString(time.running()));
        fields.setProperty("time.expired", Boolean.toString(time.expired()));
    }

    /**
     * Decodes optional played-game and clock data.
     *
     * @param fields native document fields
     * @return portable played line, when saved
     */
    private static Optional<GameDocument.PlayedGame> readPlayed(Properties fields) {
        if (!fields.containsKey("played.moves")) {
            return Optional.empty();
        }
        var moves = tokens(field(fields, "played.moves")).stream().map(UciMove::parse).toList();
        String reason = field(fields, "played.reason");
        String winner = field(fields, "played.winner");
        if (reason.isEmpty() && !winner.isEmpty()) {
            throw new IllegalArgumentException("A saved winner requires a result");
        }
        Optional<GameResult> result = reason.isEmpty() ? Optional.empty() : Optional.of(new GameResult(
                winner.isEmpty() ? Optional.empty() : Optional.of(Side.valueOf(winner)), GameResult.Reason.valueOf(reason)));
        var control = new GameClock.Settings(duration(fields, "time.initial"), duration(fields, "time.increment"));
        var time = new GameClock.Snapshot(control, Side.valueOf(field(fields, "time.active")),
                duration(fields, "time.white"), duration(fields, "time.black"),
                flag(fields, "time.running"), flag(fields, "time.expired"));
        return Optional.of(new GameDocument.PlayedGame(moves, result, time));
    }

    /**
     * Decodes a nanosecond duration.
     *
     * @param fields native document fields
     * @param key required duration name
     * @return decoded portable duration
     */
    private static Duration duration(Properties fields, String key) {
        return Duration.ofNanos(Long.parseLong(field(fields, key)));
    }

    /**
     * Joins integral IDs or glyphs with one ASCII space.
     *
     * @param values numeric items
     * @return compact string with stable ordering
     */
    private static String join(List<? extends Number> values) {
        return values.stream().map(Object::toString).collect(Collectors.joining(" "));
    }

    /**
     * Separates a bounded sequence of encoded numeric IDs or coordinate moves.
     *
     * @param value encoded token list
     * @return ordered values
     */
    private static List<String> tokens(String value) {
        if (value.isEmpty()) {
            return List.of();
        }
        var tokens = Arrays.asList(value.split(" ", ENTRY_LIMIT + 1));
        if (tokens.size() > ENTRY_LIMIT) {
            throw new IllegalArgumentException("Too many values in a chess document field");
        }
        return tokens;
    }

    /**
     * Writes a string list under indexed keys.
     *
     * @param fields destination properties
     * @param key unique list prefix
     * @param values ordered values
     */
    private static void writeList(Properties fields, String key, List<String> values) {
        requireCount(values.size());
        fields.setProperty(key + "size", Integer.toString(values.size()));
        for (int index = 0; index < values.size(); index++) {
            fields.setProperty(key + index, values.get(index));
        }
    }

    /**
     * Reads a list in the saved index order.
     *
     * @param fields native document fields
     * @param key list prefix
     * @return ordered values
     */
    private static List<String> readList(Properties fields, String key) {
        return IntStream.range(0, size(fields, key)).mapToObj(index -> field(fields, key + index)).toList();
    }

    /**
     * Writes an ordered string map without reserving any key spelling.
     *
     * @param fields destination properties
     * @param key unique map prefix
     * @param values ordered entries
     */
    private static void writeMap(Properties fields, String key, Map<String, String> values) {
        requireCount(values.size());
        fields.setProperty(key + "size", Integer.toString(values.size()));
        int index = 0;
        for (var entry : values.entrySet()) {
            fields.setProperty(key + index + ".key", entry.getKey());
            fields.setProperty(key + index + ".value", entry.getValue());
            index++;
        }
    }

    /**
     * Reads a string map from indexed entries.
     *
     * @param fields native document fields
     * @param key map prefix
     * @return ordered entries
     */
    private static Map<String, String> readMap(Properties fields, String key) {
        var values = new LinkedHashMap<String, String>();
        int count = size(fields, key);
        for (int index = 0; index < count; index++) {
            if (values.putIfAbsent(field(fields, key + index + ".key"), field(fields, key + index + ".value")) != null) {
                throw new IllegalArgumentException("Duplicate map key in " + key);
            }
        }
        return values;
    }

    /**
     * Validates a list or map size.
     *
     * @param fields native document fields
     * @param key collection prefix
     * @return count within the format limit
     */
    private static int size(Properties fields, String key) {
        int count = Integer.parseInt(field(fields, key + "size"));
        requireCount(count);
        return count;
    }

    /**
     * Checks a collection count against the supported document range.
     *
     * @param count entry count
     */
    private static void requireCount(int count) {
        if (count < 0 || count > ENTRY_LIMIT) {
            throw new IllegalArgumentException("Invalid entry count in chess document");
        }
    }

    /**
     * Reads a Boolean value with strict spelling.
     *
     * @param fields native document fields
     * @param key required Boolean field
     * @return encoded flag
     */
    private static boolean flag(Properties fields, String key) {
        return switch (field(fields, key)) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalArgumentException("Invalid Boolean field " + key);
        };
    }

    /**
     * Reads a mandatory field.
     *
     * @param fields native document fields
     * @param key required field name
     * @return stored value
     */
    private static String field(Properties fields, String key) {
        String value = fields.getProperty(key);
        if (value == null) {
            throw new IllegalArgumentException("Missing " + key);
        }
        return value;
    }

    /**
     * Archive identity and metadata fields.
     *
     * @param id persistent game identity
     * @param tags document metadata
     */
    record Header(UUID id, Map<String, String> tags) {
    }
}
