package de.neitzel.chess.opening;

import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.notation.San;
import de.neitzel.chess.study.Pgn;

/** Rebuilds the bundled small opening book from original illustrative PGN data. */
public final class TeachingOpenings {

    /** Version of the synthetic counts and the selected factual names. */
    public static final String VERSION = "teaching-openings-v1";

    /** Source identifying the tiny original illustrative corpus. */
    private static final URI CORPUS = URI.create("urn:neitzellib:teaching-openings:v1");
    /** Source of conventional ECO labels used for these positions. */
    private static final URI NAMES = URI.create("https://github.com/lichess-org/chess-openings");

    /** Utility class. */
    private TeachingOpenings() {
    }

    /**
     * Rebuilds the packaged book with the documented input and opening depth.
     *
     * @return reproducible small opening index
     * @throws IOException if the packaged teaching sample cannot be read
     */
    public static OpeningBook build() throws IOException {
        var builder = new OpeningBook.Builder(new OpeningBook.Metadata(VERSION, CORPUS), 12);
        var source = TeachingOpenings.class.getResourceAsStream("teaching-openings.pgn");
        if (source == null) {
            throw new IOException("Packaged illustrative openings are unavailable");
        }
        try (var reader = new InputStreamReader(source, StandardCharsets.UTF_8)) {
            Pgn.readGames(reader, builder::addGame);
        }
        name(builder, "B20", "Sicilian Defense", "e4", "c5");
        name(builder, "C20", "King’s Pawn Game", "e4", "e5");
        name(builder, "D00", "Queen’s Pawn Game", "d4", "d5");
        return builder.build();
    }

    /**
     * Writes the reconstructed sample book in the standard local index format.
     *
     * @param arguments single output file path
     * @throws IOException if the book cannot be rebuilt or saved
     */
    public static void main(String[] arguments) throws IOException {
        if (arguments.length != 1) {
            throw new IllegalArgumentException("Expected one opening index output file");
        }
        OpeningBookFiles.write(Path.of(arguments[0]), build());
    }

    /**
     * Annotates a named position using validated SAN moves.
     *
     * @param builder book under construction
     * @param eco classification code
     * @param title conventional name
     * @param moves SAN tokens from the normal start
     */
    private static void name(OpeningBook.Builder builder, String eco, String title, String... moves) {
        Position position = Position.initial();
        var parsed = new ArrayList<Move>();
        for (String token : moves) {
            Move move = San.parse(position, token);
            parsed.add(move);
            position = ChessRules.play(position, move);
        }
        builder.addName(new OpeningBook.Name(eco, title, NAMES), parsed);
    }
}
