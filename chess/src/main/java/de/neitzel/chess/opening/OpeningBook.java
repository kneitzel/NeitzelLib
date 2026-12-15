package de.neitzel.chess.opening;

import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.Square;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.notation.UciMove;
import de.neitzel.chess.study.VariationTree;

/** Position-indexed opening names and observations of played moves. */
public final class OpeningBook {

    /** Dataset revision and source of the observed games. */
    private final Metadata metadata;
    /** Records indexed by canonical opening-position state. */
    private final Map<String, Entry> positions;

    /**
     * Captures a complete opening dataset.
     *
     * @param metadata revision and statistics source
     * @param positions opening records keyed by canonical position
     */
    OpeningBook(Metadata metadata, Map<String, Entry> positions) {
        this.metadata = Objects.requireNonNull(metadata, "metadata");
        this.positions = Map.copyOf(positions);
    }

    /**
     * Returns the coverage version and statistics source.
     *
     * @return dataset metadata
     */
    public Metadata metadata() {
        return metadata;
    }

    /**
     * Looks up the names and observed moves of an exact position.
     *
     * @param position snapshot to look up
     * @return position record when present
     */
    public Optional<Entry> lookup(Position position) {
        return Optional.ofNullable(positions.get(key(position)));
    }

    /**
     * Finds the most recent named position on a known path.
     *
     * @param path positions in chronological order
     * @return preferred name at the deepest named position
     */
    public Optional<Name> identify(List<Position> path) {
        return match(path, List.of(this)).map(hit -> hit.names().getFirst());
    }

    /**
     * Finds all aliases at the most recent named position across independent indexes.
     * Earlier positions cannot override a closer hit. No statistics are combined.
     *
     * @param path chronological positions ending at the cursor
     * @param indexes name sources in display priority order
     * @return matching labels with distance to the cursor, empty for an unknown line
     */
    public static Optional<Match> match(List<Position> path, List<OpeningBook> indexes) {
        int distance = 0;
        for (var position : path.reversed()) {
            String key = key(position);
            var names = new java.util.LinkedHashSet<Name>();
            for (var book : indexes) {
                var entry = book.positions.get(key);
                if (entry != null) {
                    names.addAll(entry.names());
                }
            }
            if (!names.isEmpty()) {
                return Optional.of(new Match(distance, List.copyOf(names)));
            }
            distance++;
        }
        return Optional.empty();
    }

    /**
     * Most recent named point along a known path.
     *
     * @param distance number of half-moves since the hit, zero for the current position
     * @param names all distinct labels including provenance in index priority order
     */
    public record Match(int distance, List<Name> names) {
        /**
         * Freezes the nonempty list.
         * @throws IllegalArgumentException on a negative distance or missing labels
         */
        public Match {
            names = List.copyOf(names);
            if (distance < 0 || names.isEmpty()) {
                throw new IllegalArgumentException("Expected a named position on the path");
            }
        }
    }

    /**
     * Counts indexed position keys including those with only names or only moves.
     *
     * @return size of this dataset
     */
    public int size() {
        return positions.size();
    }

    /**
     * Returns the immutable position index for serialization.
     *
     * @return canonical keys and records
     */
    Map<String, Entry> entries() {
        return positions;
    }

    /**
     * Creates a position key independent of the path and move counters.
     *
     * @param position snapshot to canonicalize
     * @return placement, active side, rights and legally usable en passant target
     */
    static String key(Position position) {
        String[] parts = Fen.format(position).split(" ");
        return String.join(" ", parts[0], parts[1], parts[2],
                ChessRules.legalEnPassantTarget(position).map(Square::notation).orElse("-"));
    }

    /**
     * Provenance of one dataset.
     *
     * @param version dataset revision
     * @param statisticsSource origin of the aggregated games
     */
    public record Metadata(String version, URI statisticsSource) {

        /**
         * Validates the dataset identifier and source.
         *
         * @param version dataset revision
         * @param statisticsSource origin of the aggregated games
         * @throws IllegalArgumentException if the revision is blank or the source is relative
         */
        public Metadata {
            if (version.isBlank() || !statisticsSource.isAbsolute()) {
                throw new IllegalArgumentException("Expected a revision and an absolute statistics source");
            }
        }
    }

    /**
     * One opening name and its separate provenance.
     *
     * @param eco ECO code
     * @param title displayed name
     * @param source origin of the name
     */
    public record Name(String eco, String title, URI source) {

        /**
         * Checks the standardized ECO identifier and required metadata.
         *
         * @param eco ECO code
         * @param title displayed name
         * @param source origin of the name
         * @throws IllegalArgumentException if the identifier, title or source is invalid
         */
        public Name {
            if (!eco.matches("[A-E][0-9]{2}") || title.isBlank() || !source.isAbsolute()) {
                throw new IllegalArgumentException("Expected an ECO code, title and absolute naming source");
            }
        }
    }

    /**
     * Observed results for a candidate from the moving side's perspective.
     *
     * @param move legal continuation seen in the corpus
     * @param wins games won by the moving side
     * @param draws games drawn
     * @param losses games lost by the moving side
     */
    public record Statistics(Move move, long wins, long draws, long losses) {

        /**
         * Checks counts and the supported total.
         *
         * @param move legal continuation seen in the corpus
         * @param wins games won by the moving side
         * @param draws games drawn
         * @param losses games lost by the moving side
         * @throws IllegalArgumentException if a count is negative or the move is null
         * @throws ArithmeticException if the total exceeds the long range
         */
        public Statistics {
            if (move == null || wins < 0 || draws < 0 || losses < 0) {
                throw new IllegalArgumentException("Expected a move and nonnegative result counts");
            }
            Math.addExact(Math.addExact(wins, draws), losses);
        }

        /**
         * Returns the size of the sample.
         *
         * @return number of observed games
         */
        public long samples() {
            return wins + draws + losses;
        }
    }

    /**
     * Named lines and observed candidates of one position.
     *
     * @param names matching names in preferred order
     * @param candidates observed moves in descending sample order
     */
    public record Entry(List<Name> names, List<Statistics> candidates) {

        /** Captures the published ordering independently of the input lists.
         * @param names matching names in preferred order
         * @param candidates observed moves in descending sample order
         */
        public Entry {
            names = names.stream().distinct().sorted(Comparator.comparing(Name::eco)
                    .thenComparing(Name::title).thenComparing(name -> name.source().toASCIIString())).toList();
            candidates = candidates.stream().sorted(Comparator.comparingLong(Statistics::samples).reversed()
                    .thenComparing(stat -> UciMove.format(stat.move()))).toList();
        }
    }

    /** Collects observations and names before publishing a dataset. */
    public static final class Builder {

        /** The dataset metadata. */
        private final Metadata metadata;
        /** Number of early half-moves to count per game. */
        private final int maximumPly;
        /** Positions with statistics accumulated so far. */
        private final Map<String, Map<Move, Statistics>> stats = new HashMap<>();
        /** Positions with named opening lines. */
        private final Map<String, List<Name>> names = new HashMap<>();

        /**
         * Creates an empty builder.
         *
         * @param metadata dataset revision and statistics origin
         * @param maximumPly number of half-moves to include from each game
         * @throws IllegalArgumentException if the half-move limit is negative
         */
        public Builder(Metadata metadata, int maximumPly) {
            if (maximumPly < 0) {
                throw new IllegalArgumentException("Expected a nonnegative book depth");
            }
            this.metadata = Objects.requireNonNull(metadata, "metadata");
            this.maximumPly = maximumPly;
        }

        /**
         * Counts the main line of a finished game once per position and candidate.
         *
         * @param game game from a filtered corpus
         */
        public void addGame(VariationTree game) {
            String result = game.tags().getOrDefault("Result", "*");
            if (!result.equals("1-0") && !result.equals("0-1") && !result.equals("1/2-1/2")) {
                return;
            }
            VariationTree.Node node = game.node(VariationTree.ROOT);
            var visited = new HashSet<Observation>();
            for (int ply = 0; ply < maximumPly && !node.children().isEmpty(); ply++) {
                Position before = node.position();
                String key = key(before);
                node = game.node(node.children().getFirst());
                Move move = node.move().orElseThrow();
                if (visited.add(new Observation(key, move))) {
                    Map<Move, Statistics> candidates = stats.computeIfAbsent(key, ignored -> new HashMap<>());
                    Statistics previous = candidates.getOrDefault(move, new Statistics(move, 0, 0, 0));
                    boolean draw = result.equals("1/2-1/2");
                    boolean win = !draw && result.equals(before.sideToMove() == Side.WHITE ? "1-0" : "0-1");
                    candidates.put(move, new Statistics(move, previous.wins() + (win ? 1 : 0),
                            previous.draws() + (draw ? 1 : 0), previous.losses() + (!draw && !win ? 1 : 0)));
                }
            }
        }

        /**
         * Registers an opening name at the position reached by its annotated line.
         *
         * @param name opening code and title
         * @param line legal opening moves from the standard starting position
         */
        public void addName(Name name, List<Move> line) {
            Position position = Position.initial();
            for (Move move : line) {
                position = ChessRules.play(position, move);
            }
            names.computeIfAbsent(key(position), ignored -> new ArrayList<>()).add(name);
        }

        /**
         * Produces an immutable snapshot of the accumulated opening data.
         *
         * @return position index and sources
         */
        public OpeningBook build() {
            Set<String> keys = new HashSet<>(stats.keySet());
            keys.addAll(names.keySet());
            Map<String, Entry> result = new HashMap<>();
            for (String key : keys) {
                result.put(key, new Entry(names.getOrDefault(key, List.of()),
                        List.copyOf(stats.getOrDefault(key, Map.of()).values())));
            }
            return new OpeningBook(metadata, result);
        }

        /**
         * A single candidate observation for duplicate suppression within a game.
         *
         * @param key canonical starting position
         * @param move move observed from it
         */
        private record Observation(String key, Move move) {
        }
    }
}
