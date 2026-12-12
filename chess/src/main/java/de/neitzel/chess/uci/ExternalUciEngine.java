package de.neitzel.chess.uci;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.analysis.MoveAnalysis;
import de.neitzel.chess.game.GameRules;
import de.neitzel.chess.notation.UciMove;
import de.neitzel.chess.search.SearchLimits;
import de.neitzel.chess.search.SearchReport;
import de.neitzel.chess.search.SearchResult;

/** Adapts a local external UCI executable to the shared candidate-analysis model. */
public final class ExternalUciEngine {

    /** Standard UCI option declaration with a possibly multiword name. */
    private static final Pattern OPTION = Pattern.compile(
            "option\\s+name\\s+(.+?)\\s+type\\s+(check|spin|combo|button|string)(?:\\s+(.*))?",
            Pattern.CASE_INSENSITIVE);
    /** Minimum spin control value. */
    private static final Pattern MIN = Pattern.compile("\\bmin\\s+(-?[0-9]+)");
    /** Maximum spin control value. */
    private static final Pattern MAX = Pattern.compile("\\bmax\\s+(-?[0-9]+)");
    /** One declared combo option value, possibly containing spaces. */
    private static final Pattern VARIANT = Pattern.compile("\\bvar\\s+(.+?)(?=\\s+var\\s+|$)");
    /** Literal process argument list. */
    private final List<String> command;
    /** Time limit for a complete process session. */
    private final Duration timeout;
    /** User preferences to apply only to supported engine options. */
    private final Map<String, String> configuredOptions;

    /**
     * Configures a local engine. A fresh process is used for each analysis.
     *
     * @param command executable followed by any literal arguments
     * @param timeout time bound for handshake, transfer and search
     */
    public ExternalUciEngine(List<String> command, Duration timeout) {
        this(command, timeout, Map.of());
    }

    /**
     * Configures a local engine and its optional UCI settings.
     *
     * @param command executable followed by any literal arguments
     * @param timeout time bound for handshake, transfer and search
     * @param options values keyed by advertised option name
     */
    public ExternalUciEngine(List<String> command, Duration timeout, Map<String, String> options) {
        configuredOptions = Map.copyOf(options);
        this.command = List.copyOf(command);
        this.timeout = timeout;
        if (command.isEmpty() || timeout.toNanos() <= 0) {
            throw new IllegalArgumentException("Expected a UCI command and positive timeout");
        }
    }

    /**
     * Searches legal candidates using the engine's declared MultiPV capability.
     *
     * @param start starting position
     * @param moves chronological moves to the position being analyzed
     * @param depth requested search depth in half-moves
     * @param maximum maximum ranked candidates requested
     * @param played previously played move to identify if reported among the candidates
     * @return engine identity, validated final move and candidate analysis
     * @throws IOException if the engine fails, exceeds the deadline or sends an invalid move
     * @throws InterruptedException if the caller cancels the request
     */
    public Analysis analyze(Position start, List<Move> moves, int depth, int maximum, Optional<Move> played)
            throws IOException, InterruptedException {
        return analyze(start, moves, SearchLimits.depth(depth), maximum, played);
    }

    /**
     * Searches legal candidates using configured node, depth and time allowances.
     *
     * @param start starting position
     * @param moves chronological moves to the analyzed position
     * @param limits search limits to send to the external process
     * @param maximum maximum ranked candidates requested
     * @param played previously played move to identify if it is reported
     * @return engine identity, validated final move and candidate analysis
     * @throws IOException if the engine fails, exceeds the deadline or sends an invalid move
     * @throws InterruptedException if the caller cancels the request
     */
    public Analysis analyze(Position start, List<Move> moves, SearchLimits limits, int maximum, Optional<Move> played)
            throws IOException, InterruptedException {
        if (maximum < 1) {
            throw new IllegalArgumentException("Expected a positive candidate count");
        }
        moves = List.copyOf(moves);
        var path = new ArrayList<Position>();
        path.add(start);
        for (Move move : moves) {
            path.add(ChessRules.play(path.getLast(), move));
        }
        Position root = path.getLast();
        ChessRules.LegalMoves legal = ChessRules.legalMoveSet(root);
        if (played.isPresent() && !legal.moves().contains(played.orElseThrow())) {
            throw new IllegalArgumentException("The selected played move is illegal at the analyzed root");
        }
        try (var process = new UciProcess(command, timeout)) {
            Capabilities capabilities = handshake(process);
            applyOptions(process, capabilities.options());
            int requested = Math.max(1, Math.min(maximum, legal.moves().size()));
            int active = Math.clamp(requested, capabilities.minVariations(), capabilities.maxVariations());
            if (capabilities.maxVariations() > 1 || active > 1) {
                process.send("setoption name MultiPV value " + active);
            }
            process.send("isready");
            while (!"readyok".equals(process.receive())) {
                // Engines may emit startup diagnostics before readiness.
            }
            process.send(UciProtocol.positionCommand(start, moves), goCommand(limits));
            return readAnalysis(process, capabilities, path, legal, Math.min(requested, active), played);
        }
    }

    /**
     * Creates a finite UCI search using the supported common limit fields.
     *
     * @param limits engine-independent budget
     * @return UCI command
     */
    private static String goCommand(SearchLimits limits) {
        var command = new StringBuilder("go depth ").append(limits.maxDepth());
        if (limits.maxNodes() < Long.MAX_VALUE) {
            command.append(" nodes ").append(Math.max(1, limits.maxNodes()));
        }
        long millis = limits.time().minus(limits.reserve()).toMillis();
        if (millis < Long.MAX_VALUE / 1_000_000) {
            command.append(" movetime ").append(Math.max(1, millis));
        }
        return command.toString();
    }

    /**
     * Sends only advertised option names with valid values.
     *
     * @param process current session
     * @param options options supported by the engine
     * @throws IOException if an option command could not be sent
     * @throws InterruptedException if the caller cancels
     */
    private void applyOptions(UciProcess process, Map<String, Option> options) throws IOException, InterruptedException {
        for (var entry : configuredOptions.entrySet()) {
            var option = options.get(entry.getKey().toLowerCase(Locale.ROOT));
            if (option != null && !option.name().equalsIgnoreCase("MultiPV") && option.accepts(entry.getValue())) {
                String value = entry.getValue().isEmpty() ? "<empty>" : entry.getValue();
                process.send("setoption name " + option.name() + " value " + value);
            }
        }
    }

    /**
     * Reads engine identification and negotiable MultiPV limits.
     *
     * @param process running UCI session
     * @return engine identity and supported candidate range
     * @throws IOException if the response is malformed, late or truncated
     * @throws InterruptedException if the caller cancels
     */
    private static Capabilities handshake(UciProcess process) throws IOException, InterruptedException {
        process.send("uci");
        String name = "External UCI engine";
        String author = "";
        int min = 1;
        int max = 1;
        var options = new LinkedHashMap<String, Option>();
        String line;
        while (!"uciok".equals(line = process.receive())) {
            if (line.startsWith("id name ")) {
                name = line.substring("id name ".length());
            } else if (line.startsWith("id author ")) {
                author = line.substring("id author ".length());
            } else {
                var descriptor = OPTION.matcher(line);
                if (descriptor.matches()) {
                    String option = descriptor.group(1).strip();
                    String type = descriptor.group(2).toLowerCase(Locale.ROOT);
                    String properties = Optional.ofNullable(descriptor.group(3)).orElse("");
                    var minimum = MIN.matcher(properties);
                    var maximum = MAX.matcher(properties);
                    try {
                        int from = type.equals("spin") && minimum.find() ? Integer.parseInt(minimum.group(1)) : 0;
                        int to = type.equals("spin") && maximum.find() ? Integer.parseInt(maximum.group(1)) : 0;
                        var variants = VARIANT.matcher(properties).results().map(match -> match.group(1).strip()).toList();
                        options.put(option.toLowerCase(Locale.ROOT), new Option(option, type, from, to, variants));
                        if (option.equalsIgnoreCase("MultiPV") && type.equals("spin")) {
                            min = Math.max(1, from);
                            max = Math.max(min, to);
                        }
                    } catch (NumberFormatException invalid) {
                        throw new IOException("UCI engine declared invalid limits for " + option, invalid);
                    }
                }
            }
        }
        return new Capabilities(name, author, min, max, options);
    }

    /**
     * Assembles a consistently scored group of candidates and validates the final move.
     *
     * @param process running engine session
     * @param capabilities engine identity and option range
     * @param path known history including the root
     * @param legal legal root moves
     * @param maximum number of candidate ranks to retain
     * @param played move to identify in the report
     * @return completed engine response
     * @throws IOException if a reply is unavailable or invalid
     * @throws InterruptedException if the caller cancels
     */
    private static Analysis readAnalysis(UciProcess process, Capabilities capabilities, List<Position> path,
                                         ChessRules.LegalMoves legal, int maximum, Optional<Move> played)
            throws IOException, InterruptedException {
        Position root = path.getLast();
        var current = new LinkedHashMap<Integer, MoveAnalysis.Line>();
        List<MoveAnalysis.Line> complete = List.of();
        int depth = -1;
        String response;
        while (!(response = process.receive()).startsWith("bestmove ")) {
            Optional<RankedLine> update = decodeLine(root, response);
            if (update.isEmpty() || update.get().rank() > maximum) {
                continue;
            }
            RankedLine ranked = update.get();
            if (ranked.line().depth() < depth) {
                continue;
            }
            if (ranked.line().depth() > depth) {
                current.clear();
                depth = ranked.line().depth();
            }
            current.put(ranked.rank(), ranked.line());
            if (current.size() == maximum) {
                complete = inRankOrder(current);
            }
        }
        Optional<Move> best = bestMove(path, legal, response);
        List<MoveAnalysis.Line> lines = complete.isEmpty() ? inRankOrder(current) : complete;
        var candidates = new LinkedHashMap<Move, MoveAnalysis.Candidate>();
        for (MoveAnalysis.Line line : lines) {
            Move move = line.variation().getFirst();
            candidates.putIfAbsent(move, candidate(move, Optional.of(line)));
        }
        if (best.isPresent() && candidates.isEmpty()) {
            candidates.put(best.get(), candidate(best.get(), Optional.empty()));
        }
        var report = new MoveAnalysis.Report(root.sideToMove(), List.copyOf(candidates.values()),
                played.map(candidates::get), candidates.size() == legal.moves().size());
        return new Analysis(capabilities, best, report);
    }

    /**
     * Creates a candidate for an engine that reports only scores and variations.
     *
     * @param move legal candidate
     * @param line optional scored continuation
     * @return shared candidate without feature evidence
     */
    private static MoveAnalysis.Candidate candidate(Move move, Optional<MoveAnalysis.Line> line) {
        return new MoveAnalysis.Candidate(move, line, List.of(), SearchReport.Reason.EXTERNAL_COMPLETION, false);
    }

    /**
     * Returns one depth group sorted by increasing MultiPV rank.
     *
     * @param group lines indexed by MultiPV rank
     * @return immutable ordered group
     */
    private static List<MoveAnalysis.Line> inRankOrder(LinkedHashMap<Integer, MoveAnalysis.Line> group) {
        return group.entrySet().stream().sorted(Comparator.comparingInt(entry -> entry.getKey()))
                .map(entry -> entry.getValue()).toList();
    }

    /**
     * Parses a bestmove reply and validates it against the root.
     *
     * @param path known history including the root
     * @param legal root legal moves
     * @param response full bestmove reply
     * @return legally playable move, or empty after automatic game termination
     * @throws IOException for illegal moves or a missing move in a playable root
     */
    private static Optional<Move> bestMove(List<Position> path, ChessRules.LegalMoves legal, String response) throws IOException {
        String token = response.split("\\s+")[1];
        if (("0000".equals(token) || "(none)".equals(token)) && GameRules.automaticResult(path, legal).isPresent()) {
            return Optional.empty();
        }
        try {
            return Optional.of(UciMove.parseLegal(path.getLast(), token));
        } catch (IllegalArgumentException invalid) {
            throw new IOException("UCI engine returned an illegal bestmove " + token, invalid);
        }
    }

    /**
     * Decodes the fields used for candidate analysis and verifies the entire continuation.
     *
     * @param root position before the first reported move
     * @param line line from standard output
     * @return verified ranked analysis, or empty for an incomplete or invalid update
     */
    private static Optional<RankedLine> decodeLine(Position root, String line) {
        if (!line.startsWith("info ")) {
            return Optional.empty();
        }
        List<String> tokens = List.of(line.split("\\s+"));
        int rank = 1;
        int depth = -1;
        MoveAnalysis.Score score = null;
        var bound = SearchResult.Bound.EXACT;
        try {
            for (int index = 1; index < tokens.size(); index++) {
                switch (tokens.get(index)) {
                    case "string", "refutation", "currline" -> {
                        return Optional.empty();
                    }
                    case "depth" -> depth = Integer.parseInt(tokens.get(++index));
                    case "multipv" -> rank = Integer.parseInt(tokens.get(++index));
                    case "score" -> {
                        String kind = tokens.get(++index);
                        int value = Integer.parseInt(tokens.get(++index));
                        score = switch (kind) {
                            case "cp" -> new MoveAnalysis.Centipawns(value);
                            case "mate" -> new MoveAnalysis.Mate(Math.subtractExact(Math.multiplyExact(2, value),
                                    value > 0 ? 1 : 0));
                            default -> throw new IllegalArgumentException("Unrecognized score " + kind);
                        };
                    }
                    case "upperbound" -> bound = SearchResult.Bound.UPPER;
                    case "lowerbound" -> bound = SearchResult.Bound.LOWER;
                    case "pv" -> {
                        if (rank < 1 || depth < 0 || score == null || index + 1 == tokens.size()) {
                            return Optional.empty();
                        }
                        var moves = new ArrayList<Move>();
                        Position position = root;
                        for (String token : tokens.subList(index + 1, tokens.size())) {
                            Move move = UciMove.parseLegal(position, token);
                            moves.add(move);
                            position = ChessRules.play(position, move);
                        }
                        return Optional.of(new RankedLine(rank,
                                new MoveAnalysis.Line(score, bound, depth, moves, Optional.empty())));
                    }
                    default -> { }
                }
            }
            return Optional.empty();
        } catch (IllegalArgumentException | ArithmeticException | IndexOutOfBoundsException invalid) {
            return Optional.empty();
        }
    }

    /**
     * Engine identity and MultiPV range announced during the handshake.
     *
     * @param name displayed engine name
     * @param author engine author, possibly empty
     * @param minVariations minimum setting
     * @param maxVariations maximum setting, one for single-line engines
     * @param options option declarations keyed by case-folded names
     */
    public record Capabilities(String name, String author, int minVariations, int maxVariations,
                               Map<String, Option> options) {

        /** Copies the advertised options into an immutable map.
         * @param name displayed engine name
         * @param author engine author, possibly empty
         * @param minVariations minimum setting
         * @param maxVariations maximum setting, one for single-line engines
         * @param options option declarations keyed by case-folded names
         */
        public Capabilities {
            options = Map.copyOf(options);
        }
    }

    /**
     * An advertised UCI setting.
     *
     * @param name exact engine spelling
     * @param type standard option type
     * @param min lower spin limit, zero for other types
     * @param max upper spin limit, zero for other types
     * @param variants supported combo values
     */
    public record Option(String name, String type, int min, int max, List<String> variants) {

        /** Copies any declared combo variants.
         * @param name exact engine spelling
         * @param type standard option type
         * @param min lower spin limit, zero for other types
         * @param max upper spin limit, zero for other types
         * @param variants supported combo values
         */
        public Option {
            variants = List.copyOf(variants);
        }

        /**
         * Validates a potential value before using it as a UCI line.
         *
         * @param value caller-supplied setting
         * @return whether the advertised option can use the value
         */
        public boolean accepts(String value) {
            if (value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) {
                return false;
            }
            return switch (type) {
                case "check" -> value.equals("true") || value.equals("false");
                case "spin" -> acceptsSpin(value);
                case "combo" -> variants.contains(value);
                case "string" -> true;
                default -> false;
            };
        }

        /**
         * Checks a spin value against the advertised inclusive bounds.
         *
         * @param value integer text
         * @return whether the value lies inside the bounds
         */
        private boolean acceptsSpin(String value) {
            try {
                int number = Integer.parseInt(value);
                return number >= min && number <= max;
            } catch (NumberFormatException invalid) {
                return false;
            }
        }
    }

    /**
     * Final response with capability context and analysis.
     *
     * @param engine identity and options announced by the process
     * @param bestMove final legal move, if any
     * @param report root-perspective candidate analysis
     */
    public record Analysis(Capabilities engine, Optional<Move> bestMove, MoveAnalysis.Report report) {
    }

    /**
     * Completed line from the external engine.
     *
     * @param rank one-based MultiPV rank
     * @param line validated continuation and score
     */
    private record RankedLine(int rank, MoveAnalysis.Line line) {
    }
}
