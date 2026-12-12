package de.neitzel.chess.study;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.notation.San;

/** Imports and exports Portable Game Notation documents with nested variations. */
public final class Pgn {

    /** Termination markers allowed in standard PGN. */
    private static final Set<String> RESULTS = Set.of("1-0", "0-1", "1/2-1/2", "*");
    /** Conventional punctuation used as shorthand for the first six numeric glyphs. */
    private static final List<String> GLYPHS = List.of("", "!", "?", "!!", "??", "!?", "?!");
    /** Tag pair with escaped quote and backslash support. */
    private static final Pattern TAG = Pattern.compile("\\[\\s*([A-Za-z0-9_]+)\\s+\"((?:\\\\[\"\\\\]|[^\"\\\\\\r\\n])*)\"\\s*]");
    /** Move number, including the three dots identifying a black move. */
    private static final Pattern NUMBER = Pattern.compile("[0-9]+\\.+");
    /** Numeric glyph token. */
    private static final Pattern NAG = Pattern.compile("\\$[0-9]+");
    /** Name of a PGN tag. */
    private static final Pattern TAG_NAME = Pattern.compile("[A-Za-z0-9_]+");

    /** Utility class. */
    private Pgn() {
    }

    /**
     * Parses all games in a PGN string as independent variation documents.
     *
     * @param text source PGN text
     * @return all parsed documents in source order
     * @throws IllegalArgumentException if the input contains an invalid game
     */
    public static List<VariationTree> parse(String text) {
        List<VariationTree> games = new ArrayList<>();
        try {
            readGames(new StringReader(text), games::add);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        return List.copyOf(games);
    }

    /**
     * Reads one game at a time without retaining earlier records.
     * The caller owns the reader. A malformed record stops the scan with a diagnostic.
     *
     * @param reader PGN character stream
     * @param consumer recipient of each complete game
     * @throws IOException if the input cannot be read
     * @throws IllegalArgumentException if the input contains an invalid game
     */
    public static void readGames(Reader reader, Consumer<VariationTree> consumer) throws IOException {
        readRecords(reader, game -> consumer.accept(game.tree()), null);
    }

    /**
     * Imports independent PGN records and reports damaged games separately.
     * Recovery resumes at a recognizable result marker or the next tag block.
     *
     * @param reader caller-owned PGN stream
     * @return valid games in source order and diagnostics for damaged games
     * @throws IOException if the stream cannot be read
     */
    public static ImportReport importGames(Reader reader) throws IOException {
        var games = new ArrayList<ImportedGame>();
        var errors = new ArrayList<ImportProblem>();
        readRecords(reader, games::add, errors::add);
        return new ImportReport(games, errors);
    }

    /**
     * Shares strict and recoverable stream processing.
     *
     * @param reader caller-owned PGN stream
     * @param games recipient of each successfully parsed game
     * @param problems recipient of damaged-record diagnostics, or null for strict reading
     * @throws IOException if the stream fails
     */
    private static void readRecords(Reader reader, Consumer<ImportedGame> games, Consumer<ImportProblem> problems)
            throws IOException {
        var lexer = new Lexer(reader);
        Token token = lexer.next();
        for (int number = 1; token.kind() != Kind.END; number++) {
            ParsedGame parsed;
            try {
                parsed = readGame(lexer, token, number);
            } catch (ReadFailure failure) {
                if (problems == null) {
                    throw failure;
                }
                problems.accept(new ImportProblem(number, failure.getMessage()));
                token = recover(lexer, failure);
                continue;
            }
            token = parsed.next();
            if (parsed.tree() != null) {
                games.accept(new ImportedGame(number, parsed.tree()));
            }
        }
    }

    /**
     * Decodes one header and its complete movetext.
     *
     * @param lexer token stream after the initial lookahead
     * @param first starting token
     * @param number one-based record number
     * @return complete game and next lookahead
     * @throws IOException if the stream fails
     */
    private static ParsedGame readGame(Lexer lexer, Token first, int number) throws IOException {
        var tags = new LinkedHashMap<String, String>();
        var openingComments = new ArrayList<String>();
        Token token = first;
        try {
            while (token.kind() == Kind.COMMENT) {
                openingComments.add(token.text());
                token = lexer.next();
            }
            if (token.kind() == Kind.END) {
                return new ParsedGame(null, token);
            }
            while (token.kind() == Kind.TAG) {
                var pair = TAG.matcher(token.text());
                if (!pair.matches()) {
                    throw new IllegalArgumentException("Invalid tag pair");
                }
                String value = pair.group(2).replaceAll("\\\\([\"\\\\])", "$1");
                if (tags.putIfAbsent(pair.group(1), value) != null) {
                    throw new IllegalArgumentException("Repeated PGN tag");
                }
                token = lexer.next();
            }
            var game = new VariationTree(startPosition(tags));
            game.annotate(VariationTree.ROOT, new NodeAnnotations(List.of(), openingComments, List.of()));
            Token next = readMoves(game, lexer, token, tags, number);
            game.setTags(tags);
            return new ParsedGame(game, next);
        } catch (ReadFailure failure) {
            throw failure;
        } catch (IllegalArgumentException failure) {
            throw new ReadFailure(number, token, failure, true);
        }
    }

    /**
     * Advances from a damaged record to a recognizable record boundary.
     *
     * @param lexer current token source
     * @param failure original parse failure
     * @return first token of the next recoverable record or end of stream
     * @throws IOException if the stream fails
     */
    private static Token recover(Lexer lexer, ReadFailure failure) throws IOException {
        boolean movetext = !failure.header;
        for (Token token = failure.token; ; token = lexer.next()) {
            switch (token.kind()) {
                case END -> {
                    return token;
                }
                case RESULT -> {
                    return lexer.next();
                }
                case TAG -> {
                    if (movetext) {
                        return token;
                    }
                }
                case COMMENT -> { }
                default -> movetext = true;
            }
        }
    }

    /**
     * A successfully imported game and its source index.
     *
     * @param number one-based sequence number, including damaged games before it
     * @param tree parsed variation document
     */
    public record ImportedGame(int number, VariationTree tree) {
    }

    /**
     * Failure on one imported game.
     *
     * @param number one-based record number
     * @param diagnostic failing token, position and message
     */
    public record ImportProblem(int number, String diagnostic) {
    }

    /**
     * Tolerant PGN import result.
     *
     * @param games valid games in input order
     * @param problems separate errors for unrecognized records
     */
    public record ImportReport(List<ImportedGame> games, List<ImportProblem> problems) {

        /** Copies both lists before publishing the report.
         * @param games valid games in input order
         * @param problems separate errors for unrecognized records
         */
        public ImportReport {
            games = List.copyOf(games);
            problems = List.copyOf(problems);
        }
    }

    /**
     * Parsed game with the next token already read by the lexer.
     *
     * @param tree parsed game, or null after trailing whitespace and comments
     * @param next token starting the next record, or end of stream
     */
    private record ParsedGame(VariationTree tree, Token next) {
    }

    /**
     * Serializes a game and its alternatives in legal move order.
     *
     * @param game variation document
     * @return PGN text including tag pairs and a termination marker
     * @throws IllegalArgumentException if a tag or comment cannot be represented in PGN
     */
    public static String format(VariationTree game) {
        var tags = new LinkedHashMap<>(game.tags());
        Position root = game.node(VariationTree.ROOT).position();
        String result = tags.getOrDefault("Result", "*");
        if (!RESULTS.contains(result)) {
            throw new IllegalArgumentException("Invalid PGN result: " + result);
        }
        tags.put("Result", result);
        if (!root.equals(Position.initial()) || tags.containsKey("FEN")) {
            tags.put("SetUp", "1");
            tags.put("FEN", Fen.format(root));
        }
        var output = new StringBuilder();
        tags.forEach((name, value) -> appendTag(output, name, value));
        output.append('\n');
        game.node(VariationTree.ROOT).annotations().afterMove().forEach(comment -> appendComment(output, comment));

        var pending = new ArrayDeque<WriteStep>();
        scheduleFirstChild(game.node(VariationTree.ROOT), pending);
        while (!pending.isEmpty()) {
            switch (pending.pop()) {
                case Punctuation(var text) -> output.append(text);
                case Continuation(var id, var withSiblings) -> writeMove(game, id, withSiblings, output, pending);
            }
        }
        return output.append(result).append('\n').toString();
    }

    /**
     * Resolves the initial board from the optional setup headers.
     *
     * @param tags decoded header pairs
     * @return standard or custom starting position
     */
    private static Position startPosition(Map<String, String> tags) {
        String fen = tags.get("FEN");
        if ("1".equals(tags.get("SetUp")) && fen == null) {
            throw new IllegalArgumentException("SetUp requires a FEN tag");
        }
        if ("0".equals(tags.get("SetUp")) && fen != null) {
            throw new IllegalArgumentException("SetUp 0 conflicts with FEN");
        }
        return fen == null ? Position.initial() : Fen.parse(fen);
    }

    /**
     * Reads movetext with an explicit stack for recursive annotation variations.
     *
     * @param game document under construction
     * @param lexer source of tokens
     * @param first first movetext token
     * @param tags decoded header pairs
     * @param gameNumber current one-based game index
     * @return the first token of the next record
     * @throws IOException if the input cannot be read
     */
    private static Token readMoves(VariationTree game, Lexer lexer, Token first, Map<String, String> tags, int gameNumber) throws IOException {
        var branches = new ArrayDeque<Long>();
        var before = new ArrayList<String>();
        long current = VariationTree.ROOT;
        boolean expectsMove = false;

        for (Token token = first; ; token = lexer.next()) {
            try {
                switch (token.kind()) {
                    case NUMBER -> expectsMove = true;
                    case COMMENT -> {
                        if (expectsMove) {
                            before.add(token.text());
                        } else {
                            addAfter(game, current, token.text());
                        }
                    }
                    case MOVE -> {
                        String san = token.text().replaceFirst("[!?]+$", "");
                        String punctuation = token.text().substring(san.length());
                        Move move = San.parse(game.node(current).position(), san);
                        VariationTree.Node node = game.append(current, move);
                        current = node.id();
                        NodeAnnotations old = node.annotations();
                        var leading = new ArrayList<>(old.beforeMove());
                        leading.addAll(before);
                        var glyphs = new ArrayList<>(old.nags());
                        if (!punctuation.isEmpty()) {
                            int glyph = GLYPHS.indexOf(punctuation);
                            if (glyph < 0) {
                                throw new IllegalArgumentException("Invalid annotation punctuation");
                            }
                            glyphs.add(glyph);
                        }
                        game.annotate(current, new NodeAnnotations(leading, old.afterMove(), glyphs));
                        before.clear();
                        expectsMove = false;
                    }
                    case NAG -> {
                        if (current == VariationTree.ROOT || expectsMove) {
                            throw new IllegalArgumentException("Annotation glyph needs a preceding move");
                        }
                        NodeAnnotations old = game.node(current).annotations();
                        var glyphs = new ArrayList<>(old.nags());
                        glyphs.add(Integer.parseInt(token.text().substring(1)));
                        game.annotate(current, new NodeAnnotations(old.beforeMove(), old.afterMove(), glyphs));
                    }
                    case OPEN -> {
                        if (current == VariationTree.ROOT || expectsMove) {
                            throw new IllegalArgumentException("Variation needs a preceding move to replace");
                        }
                        branches.push(current);
                        current = game.node(current).parent().orElseThrow();
                        expectsMove = true;
                    }
                    case CLOSE -> {
                        if (branches.isEmpty() || expectsMove) {
                            throw new IllegalArgumentException("Unmatched or empty variation");
                        }
                        current = branches.pop();
                        expectsMove = false;
                    }
                    case RESULT -> {
                        if (!branches.isEmpty() || expectsMove) {
                            throw new IllegalArgumentException("Unfinished variation or move before result");
                        }
                        String old = tags.putIfAbsent("Result", token.text());
                        if (old != null && !old.equals(token.text())) {
                            throw new IllegalArgumentException("Result tag and movetext disagree");
                        }
                        return lexer.next();
                    }
                    case END, TAG -> throw new IllegalArgumentException("Missing movetext result marker");
                    case INVALID -> throw new IllegalArgumentException("Invalid PGN token");
                }
            } catch (IllegalArgumentException | ArithmeticException failure) {
                throw new ReadFailure(gameNumber, token, failure, false);
            }
        }
    }

    /**
     * Appends a comment after a move or at the starting node.
     *
     * @param game document being parsed
     * @param id node receiving the comment
     * @param text comment text
     */
    private static void addAfter(VariationTree game, long id, String text) {
        NodeAnnotations old = game.node(id).annotations();
        var after = new ArrayList<>(old.afterMove());
        after.add(text);
        game.annotate(id, new NodeAnnotations(old.beforeMove(), after, old.nags()));
    }

    /**
     * Writes one half-move and schedules its alternatives before its next main-line move.
     *
     * @param game document being exported
     * @param id node to write
     * @param withSiblings whether to write the alternatives of the same parent
     * @param output output buffer
     * @param pending remaining write steps in execution order
     */
    private static void writeMove(VariationTree game, long id, boolean withSiblings, StringBuilder output,
                                  ArrayDeque<WriteStep> pending) {
        VariationTree.Node node = game.node(id);
        VariationTree.Node parent = game.node(node.parent().orElseThrow());
        Position before = parent.position();
        output.append(before.fullmoveNumber()).append(before.sideToMove() == Side.WHITE ? ". " : "... ");
        node.annotations().beforeMove().forEach(comment -> appendComment(output, comment));
        output.append(San.format(before, node.move().orElseThrow())).append(' ');
        node.annotations().nags().forEach(glyph -> output.append('$').append(glyph).append(' '));
        node.annotations().afterMove().forEach(comment -> appendComment(output, comment));
        scheduleFirstChild(node, pending);
        if (withSiblings) {
            for (int i = parent.children().size() - 1; i >= 1; i--) {
                pending.push(new Punctuation(") "));
                pending.push(new Continuation(parent.children().get(i), false));
                pending.push(new Punctuation("( "));
            }
        }
    }

    /**
     * Schedules the main continuation beneath a node.
     *
     * @param node node whose line continues
     * @param pending write stack
     */
    private static void scheduleFirstChild(VariationTree.Node node, ArrayDeque<WriteStep> pending) {
        if (!node.children().isEmpty()) {
            pending.push(new Continuation(node.children().getFirst(), true));
        }
    }

    /**
     * Writes one escaped tag pair.
     *
     * @param output output buffer
     * @param name tag key
     * @param value tag value
     */
    private static void appendTag(StringBuilder output, String name, String value) {
        if (!TAG_NAME.matcher(name).matches() || value.contains("\n") || value.contains("\r")) {
            throw new IllegalArgumentException("Unrepresentable PGN tag: " + name);
        }
        output.append('[').append(name).append(" \"")
                .append(value.replace("\\", "\\\\").replace("\"", "\\\"")).append("\"]\n");
    }

    /**
     * Writes a comment using braces or a single line when a closing brace must be preserved.
     *
     * @param output output buffer
     * @param text comment to write
     */
    private static void appendComment(StringBuilder output, String text) {
        if (!text.contains("}")) {
            output.append('{').append(text).append("} ");
        } else if (!text.contains("\n") && !text.contains("\r")) {
            output.append(';').append(text).append('\n');
        } else {
            throw new IllegalArgumentException("A multiline PGN comment cannot contain a closing brace");
        }
    }

    /** The next step of the iterative writer. */
    private sealed interface WriteStep permits Continuation, Punctuation {
    }

    /**
     * A pending move and its sibling expansion mode.
     *
     * @param nodeId move node to write
     * @param withSiblings whether to schedule parallel variations
     */
    private record Continuation(long nodeId, boolean withSiblings) implements WriteStep {
    }

    /**
     * A literal separator.
     *
     * @param text separator to write
     */
    private record Punctuation(String text) implements WriteStep {
    }

    /** Token categories emitted from the text scanner. */
    private enum Kind {
        /** Header pair. */
        TAG,
        /** Brace or line comment. */
        COMMENT,
        /** Opening variation delimiter. */
        OPEN,
        /** Closing variation delimiter. */
        CLOSE,
        /** Move number and dots. */
        NUMBER,
        /** Algebraic move. */
        MOVE,
        /** Numeric annotation glyph. */
        NAG,
        /** Game termination marker. */
        RESULT,
        /** End of input. */
        END,
        /** Unrecognized or unfinished token. */
        INVALID
    }

    /**
     * Original source fragment and position for a parsing diagnostic.
     *
     * @param kind token category
     * @param text token text or decoded comment body
     * @param offset zero-based character offset
     */
    private record Token(Kind kind, String text, long offset) {
    }

    /** Adds game and token information to a malformed record error. */
    private static final class ReadFailure extends IllegalArgumentException {

        /** Serialization version for the exception. */
        private static final long serialVersionUID = 1L;
        /** Token that failed to decode, retained for stream recovery. */
        private final Token token;
        /** Whether the error arose while reading the header. */
        private final boolean header;

        /**
         * Wraps the failing token and underlying error.
         *
         * @param game one-based game index
         * @param token failing source token
         * @param cause original error
         * @param header whether the failure occurred while reading the header
         */
        private ReadFailure(int game, Token token, RuntimeException cause, boolean header) {
            super("PGN game " + game + ", token '" + token.text() + "' at character " + (token.offset() + 1)
                    + ": " + cause.getMessage(), cause);
            this.token = token;
            this.header = header;
        }
    }

    /** Scans one PGN token at a time while preserving character offsets. */
    private static final class Lexer {

        /** Buffered source owned by the caller. */
        private final BufferedReader source;
        /** Number of consumed characters. */
        private long offset;
        /** Character read ahead, or negative at the end of input. */
        private int current;
        /** Move adjacent to a split move number. */
        private Token pending;

        /**
         * Creates a scanner with one-character lookahead.
         *
         * @param reader PGN stream
         * @throws IOException if the stream cannot be read
         */
        private Lexer(Reader reader) throws IOException {
            source = reader instanceof BufferedReader buffered ? buffered : new BufferedReader(reader);
            current = source.read();
            if (current == 0xFEFF) {
                take();
            }
        }

        /**
         * Reads one token from the input.
         *
         * @return token or end of input
         * @throws IOException if the stream cannot be read
         */
        private Token next() throws IOException {
            if (pending != null) {
                Token result = pending;
                pending = null;
                return result;
            }
            while (current >= 0 && Character.isWhitespace(current)) {
                take();
            }
            long start = offset;
            if (current < 0) {
                return new Token(Kind.END, "<end>", start);
            }
            char first = take();
            if (first == '[') {
                return readTag(start);
            }
            if (first == '{' || first == ';') {
                var body = new StringBuilder();
                while (current >= 0 && (first == '{' ? current != '}' : current != '\r' && current != '\n')) {
                    body.append(take());
                }
                if (first == '{') {
                    if (current < 0) {
                        return new Token(Kind.INVALID, "{" + body, start);
                    }
                    take();
                }
                return new Token(Kind.COMMENT, body.toString(), start);
            }
            if (first == '(' || first == ')') {
                return new Token(first == '(' ? Kind.OPEN : Kind.CLOSE, String.valueOf(first), start);
            }
            var value = new StringBuilder().append(first);
            while (current >= 0 && !Character.isWhitespace(current) && "[]{}();$".indexOf(current) < 0) {
                value.append(take());
            }
            String text = value.toString();
            var number = NUMBER.matcher(text);
            if (number.lookingAt()) {
                if (number.end() < text.length()) {
                    pending = new Token(Kind.MOVE, text.substring(number.end()), start + number.end());
                }
                return new Token(Kind.NUMBER, number.group(), start);
            }
            Kind kind = NAG.matcher(text).matches() ? Kind.NAG : RESULTS.contains(text) ? Kind.RESULT
                    : "]}$".indexOf(first) >= 0 ? Kind.INVALID : Kind.MOVE;
            return new Token(kind, text, start);
        }

        /**
         * Reads a bracketed tag, respecting escapes inside its value.
         *
         * @param start starting offset of the tag
         * @return the tag or an invalid token
         * @throws IOException if the stream cannot be read
         */
        private Token readTag(long start) throws IOException {
            var tag = new StringBuilder("[");
            boolean quoted = false;
            while (current >= 0) {
                char next = take();
                tag.append(next);
                if (quoted && next == '\\' && current >= 0) {
                    tag.append(take());
                } else if (next == '"') {
                    quoted = !quoted;
                } else if (next == ']' && !quoted) {
                    return new Token(Kind.TAG, tag.toString(), start);
                }
            }
            return new Token(Kind.INVALID, tag.toString(), start);
        }

        /**
         * Consumes the current character and refreshes the lookahead.
         *
         * @return the consumed character
         * @throws IOException if the stream cannot be read
         */
        private char take() throws IOException {
            char value = (char) current;
            current = source.read();
            offset++;
            return value;
        }
    }
}
