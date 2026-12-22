package de.neitzel.chess.study;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.PieceType;
import de.neitzel.chess.Position;
import de.neitzel.chess.opening.Repertoire;

/**
 * Disposable index over a single authorized collection of native studies.
 * See docs/modules/chess/position-index.md and PositionIndexTest.
 * @param source directory of original documents
 * @param cache dedicated, private index path outside the source directory
 */
public record PositionIndex(Path source, Path cache) {
    /** Reject accidental use of documents as cache targets. */
    public PositionIndex {
        source = source.toAbsolutePath().normalize();
        cache = cache.toAbsolutePath().normalize();
        if (!cache.getFileName().toString().endsWith(".positions") || cache.startsWith(source)) {
            throw new IllegalArgumentException("Expected a separate private index");
        }
    }

    /** Evidence about the incoming move or resulting position. */
    public enum Motif {
        /** No tactical filter. */
        ANY,
        /** Active king in check. */
        CHECK,
        /** A piece was removed, including en passant. */
        CAPTURE,
        /** King moved two files. */
        CASTLE,
        /** Pawn promoted. */
        PROMOTION
    }

    /**
     * Independent filters, with the supplied reference board used by the checked dimensions.
     * @param board reference
     * @param exact compare all rule fields except counters
     * @param color same active color
     * @param material same counts per side and piece
     * @param pawns same pawn squares by color
     * @param date PGN date prefix, empty matches any
     * @param control exact TimeControl, empty matches any
     * @param motif concrete event filter
     */
    public record Query(Position board, boolean exact, boolean color, boolean material, boolean pawns,
                        String date, String control, Motif motif) {}

    /**
     * A result bound to the exact source bytes. Never stores arbitrary paths from the index.
     * @param file original from the selected directory
     * @param ply completed half-moves
     * @param checksum document fingerprint
     */
    public record Hit(Path file, int ply, String checksum) {
        /**
         * Reopens a private editable copy at the main-line hit.
         * @return complete game including other variations and annotations
         * @throws IOException if the file changed or is unreadable
         */
        public GameDocument open() throws IOException {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || !fingerprint(file).equals(checksum)) {
                throw new IOException("Changed game");
            }
            var doc = GameDocuments.read(file);
            var tree = doc.tree();
            var node = tree.node(VariationTree.ROOT);
            for (int i = 0; i < ply; i++) {
                node = tree.node(node.children().getFirst());
            }
            return new GameDocument(doc.id(), tree, node.id(), doc.played(), doc.analysis());
        }
    }

    /**
     * Boundaries of a sorted input snapshot.
     * @param file verified regular file
     * @param sha content digest
     */
    private record Input(Path file, String sha) {}

    /**
     * Search keys without annotations or player names.
     * @param key rule position
     * @param color active player
     * @param pieces sorted material
     * @param pawns colored pawn locations
     */
    private record Shape(String key, String color, String pieces, String pawns) {
        /**
         * Constructs signatures.
         * @param p legal position
         */
        Shape(Position p) {
            this(Repertoire.key(p), p.sideToMove().name(),
                    p.pieces().values().stream().map(piece -> piece.side() + "." + piece.type()).sorted()
                            .collect(Collectors.joining(",")),
                    p.pieces().entrySet().stream().filter(e -> e.getValue().type() == PieceType.PAWN)
                            .map(e -> e.getValue().side() + e.getKey().notation()).sorted().collect(Collectors.joining(",")));
        }

        /**
         * Applies only enabled dimensions.
         * @param query requested dimensions
         * @param target projected reference
         * @return whether the row matches
         */
        boolean matches(Query query, Shape target) {
            return (!query.exact() || key.equals(target.key)) && (!query.color() || color.equals(target.color))
                    && (!query.material() || pieces.equals(target.pieces)) && (!query.pawns() || pawns.equals(target.pawns));
        }
    }

    /**
     * Searches by replay or by validated cache. Stale or damaged caches are replaceable.
     * @param query requested filters
     * @param indexed use local index
     * @param rebuild ignore previous cache
     * @param stop cancellation request
     * @return matching document positions in stable order
     * @throws IOException if a document cannot be read or a new cache cannot be installed
     * @throws CancellationException on cancellation
     */
    public List<Hit> search(Query query, boolean indexed, boolean rebuild, BooleanSupplier stop) throws IOException {
        var inputs = inputs(stop);
        if (!indexed) {
            return scan(inputs, query, null, stop);
        }
        if (!rebuild && Files.isRegularFile(cache, LinkOption.NOFOLLOW_LINKS)) {
            try {
                return read(inputs, query, stop);
            } catch (IOException damaged) {
                // A failed validation discards all partial hits. Rebuild below.
            }
        }
        Files.createDirectories(cache.getParent());
        var temp = Files.createTempFile(cache.getParent(), "positions-", ".pending");
        try {
            var hash = digest();
            List<Hit> hits;
            try (var stream = new DigestOutputStream(new BufferedOutputStream(Files.newOutputStream(temp)), hash);
                 var out = new DataOutputStream(stream)) {
                out.writeUTF("NChess/positions/1");
                out.writeInt(inputs.size());
                hits = scan(inputs, query, out, stop);
                stream.on(false);
                out.write(hash.digest());
            }
            if (!inputs.equals(inputs(stop))) {
                throw new IOException("Changed collection");
            }
            check(stop);
            Files.move(temp, cache, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return hits;
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /**
     * Fingerprints originals in filename order without storing their names in the cache.
     * @param stop cancellation signal
     * @return input snapshot
     * @throws IOException on directory or document failure
     */
    private List<Input> inputs(BooleanSupplier stop) throws IOException {
        var result = new ArrayList<Input>();
        check(stop);
        try (var files = Files.list(source)) {
            for (var file : files.filter(p -> p.toString().endsWith(GameDocuments.EXTENSION)).sorted().toList()) {
                check(stop);
                if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                    throw new IOException("Unsupported archive entry");
                }
                result.add(new Input(file, fingerprint(file)));
            }
        }
        return result;
    }

    /**
     * Replays native main lines while optionally writing the same rows to a new cache.
     * @param inputs local snapshot
     * @param q requested filters
     * @param out optional new cache
     * @param stop cancellation signal
     * @return direct hits
     * @throws IOException on read or write failure
     */
    private static List<Hit> scan(List<Input> inputs, Query q, DataOutputStream out, BooleanSupplier stop) throws IOException {
        var target = new Shape(q.board());
        var hits = new ArrayList<Hit>();
        for (var input : inputs) {
            check(stop);
            var tree = GameDocuments.read(input.file()).tree();
            String date = tree.tags().getOrDefault("Date", "");
            String control = tree.tags().getOrDefault("TimeControl", "");
            if (out != null) {
                out.writeUTF(input.sha());
                out.writeUTF(date);
                out.writeUTF(control);
            }
            var node = tree.node(VariationTree.ROOT);
            Position previous = null;
            int ply = 0;
            while (true) {
                check(stop);
                var shape = new Shape(node.position());
                int flags = motifs(previous, node);
                if (out != null) {
                    out.writeBoolean(true);
                    out.writeUTF(shape.key);
                    out.writeUTF(shape.color);
                    out.writeUTF(shape.pieces);
                    out.writeUTF(shape.pawns);
                    out.writeInt(flags);
                }
                if (accepts(q, date, control, flags) && shape.matches(q, target)) {
                    hits.add(new Hit(input.file(), ply, input.sha()));
                }
                if (node.children().isEmpty()) {
                    break;
                }
                previous = node.position();
                node = tree.node(node.children().getFirst());
                ply++;
            }
            if (out != null) {
                out.writeBoolean(false);
            }
        }
        return List.copyOf(hits);
    }

    /**
     * Reads rows without loading a second game tree.
     * @param inputs snapshot
     * @param q filters
     * @param stop cancellation signal
     * @return complete verified hit set
     * @throws IOException on damaged or stale input
     */
    private List<Hit> read(List<Input> inputs, Query q, BooleanSupplier stop) throws IOException {
        var hits = new ArrayList<Hit>();
        var target = new Shape(q.board());
        var hash = digest();
        try (var stream = new DigestInputStream(new BufferedInputStream(Files.newInputStream(cache)), hash);
             var in = new DataInputStream(stream)) {
            if (!in.readUTF().equals("NChess/positions/1") || in.readInt() != inputs.size()) {
                throw new IOException("Incompatible cache");
            }
            for (var input : inputs) {
                check(stop);
                if (!in.readUTF().equals(input.sha())) {
                    throw new IOException("Changed source");
                }
                String date = in.readUTF();
                String control = in.readUTF();
                for (int ply = 0; in.readBoolean(); ply++) {
                    check(stop);
                    var shape = new Shape(in.readUTF(), in.readUTF(), in.readUTF(), in.readUTF());
                    if (accepts(q, date, control, in.readInt()) && shape.matches(q, target)) {
                        hits.add(new Hit(input.file(), ply, input.sha()));
                    }
                }
            }
            stream.on(false);
            if (!Arrays.equals(hash.digest(), in.readNBytes(32)) || in.read() != -1) {
                throw new IOException("Bad index checksum");
            }
        }
        return List.copyOf(hits);
    }

    /**
     * Checks optional metadata and motif.
     * @param q filters
     * @param date raw PGN date
     * @param control raw PGN time control
     * @param flags event bits
     * @return whether all requested filters match
     */
    private static boolean accepts(Query q, String date, String control, int flags) {
        return date.startsWith(q.date()) && (q.control().isEmpty() || control.equals(q.control()))
                && (flags & (1 << q.motif().ordinal())) != 0;
    }

    /**
     * Records observable events without attributing a tactical win.
     * @param before prior board or null at root
     * @param node resulting board
     * @return event mask
     */
    private static int motifs(Position before, VariationTree.Node node) {
        var p = node.position();
        int flags = 1 << Motif.ANY.ordinal();
        if (ChessRules.isInCheck(p, p.sideToMove())) {
            flags |= 1 << Motif.CHECK.ordinal();
        }
        if (before != null) {
            var move = node.move().orElseThrow();
            if (before.pieces().size() > p.pieces().size()) {
                flags |= 1 << Motif.CAPTURE.ordinal();
            }
            if (before.pieces().get(move.from()).type() == PieceType.KING
                    && Math.abs(move.from().file() - move.to().file()) == 2) {
                flags |= 1 << Motif.CASTLE.ordinal();
            }
            if (move.promotion().isPresent()) {
                flags |= 1 << Motif.PROMOTION.ordinal();
            }
        }
        return flags;
    }

    /**
     * Computes a strong content fingerprint.
     * @param path native document
     * @return SHA-256 in hexadecimal
     * @throws IOException if the document is unreadable
     */
    static String fingerprint(Path path) throws IOException {
        var hash = digest();
        try (var in = new DigestInputStream(Files.newInputStream(path), hash)) {
            in.transferTo(OutputStream.nullOutputStream());
        }
        return java.util.HexFormat.of().formatHex(hash.digest());
    }

    /**
     * Constructs the mandatory standard digest.
     * @return fresh SHA-256 instance
     */
    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException(missing);
        }
    }

    /**
     * Stops without installing partially generated files.
     * @param stop signal
     */
    private static void check(BooleanSupplier stop) {
        if (stop.getAsBoolean()) {
            throw new CancellationException();
        }
    }
}
