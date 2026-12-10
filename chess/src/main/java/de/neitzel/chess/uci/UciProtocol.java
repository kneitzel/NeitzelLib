package de.neitzel.chess.uci;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.notation.UciMove;
import de.neitzel.chess.search.SearchReport;
import de.neitzel.chess.search.SearchResult;

/** Shared conversions between the UCI wire format and the domain model. */
final class UciProtocol {

    /** Utility class. */
    private UciProtocol() {
    }

    /**
     * Replays a position command atomically, retaining the full known chronology.
     *
     * @param tokens tokens starting with the position command
     * @return starting position followed by all positions reached from legal moves
     */
    static List<Position> parsePosition(List<String> tokens) {
        if (tokens.size() < 2) {
            throw new IllegalArgumentException("Expected startpos or fen");
        }
        Position start;
        int offset;
        if ("startpos".equals(tokens.get(1))) {
            start = Position.initial();
            offset = 2;
        } else if ("fen".equals(tokens.get(1)) && tokens.size() >= 8) {
            start = Fen.parse(String.join(" ", tokens.subList(2, 8)));
            offset = 8;
        } else {
            throw new IllegalArgumentException("Expected startpos or a six-field FEN");
        }
        var path = new ArrayList<Position>();
        path.add(start);
        if (offset < tokens.size()) {
            if (!"moves".equals(tokens.get(offset))) {
                throw new IllegalArgumentException("Expected moves after the starting position");
            }
            for (int index = offset + 1; index < tokens.size(); index++) {
                Position previous = path.getLast();
                path.add(ChessRules.play(previous, UciMove.parseLegal(previous, tokens.get(index))));
            }
        }
        return List.copyOf(path);
    }

    /**
     * Encodes a legal move history beginning at the given position.
     *
     * @param start starting position
     * @param moves chronological moves
     * @return a position command with the entire path
     */
    static String positionCommand(Position start, List<Move> moves) {
        String origin = start.equals(Position.initial()) ? "startpos" : "fen " + Fen.format(start);
        var command = new StringJoiner(" ").add("position").add(origin);
        if (!moves.isEmpty()) {
            command.add("moves");
            moves.forEach(move -> command.add(UciMove.format(move)));
        }
        return command.toString();
    }

    /**
     * Formats a complete search iteration with score and principal variation.
     *
     * @param report iteration with a completed result
     * @return UCI status line
     */
    static String info(SearchReport report) {
        SearchResult result = report.completed().orElseThrow();
        var output = new StringJoiner(" ").add("info depth").add(Integer.toString(report.depth()))
                .add("nodes").add(Long.toString(report.visitedNodes()))
                .add("time").add(Long.toString(report.elapsedNanos() / 1_000_000))
                .add("score").add(score(result));
        if (!result.principalVariation().isEmpty()) {
            output.add("pv");
            result.principalVariation().forEach(move -> output.add(UciMove.format(move)));
        }
        return output.toString();
    }

    /**
     * Formats a root-relative score with the appropriate UCI search-bound suffix.
     *
     * @param result search result encoded in centipawns or signed mate-in-ply values
     * @return UCI score payload
     */
    static String score(SearchResult result) {
        int value = result.score();
        var distance = result.mateDistance();
        String score = distance.isPresent()
                ? "mate " + Integer.signum(value) * ((distance.getAsInt() + 1) / 2)
                : "cp " + value;
        return score + switch (result.bound()) {
            case EXACT -> "";
            case LOWER -> " lowerbound";
            case UPPER -> " upperbound";
        };
    }
}
