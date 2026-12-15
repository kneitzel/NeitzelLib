package de.neitzel.chess.opening;

import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Position;
import de.neitzel.chess.notation.UciMove;
import de.neitzel.chess.study.Pgn;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies position-indexed statistics, naming and data provenance. */
class OpeningBookTest {

    /** Origin of the synthetic statistical observations. */
    private static final URI GAMES = URI.create("urn:chess:synthetic-observations");
    /** Origin of the independently authored naming fixture. */
    private static final URI NAMES = URI.create("urn:chess:synthetic-names");

    /** Creates the test instance. */
    OpeningBookTest() {
    }

    /**
     * Verifies shared counts across transpositions and reversed result perspective.
     *
     * @param temporary directory allocated for this test
     * @throws IOException if the name input or output index fails
     */
    @Test
    void aggregatesTranspositionsAndReadsItsVersionedIndex(@TempDir Path temporary) throws IOException {
        var builder = new OpeningBook.Builder(new OpeningBook.Metadata("fixture-1", GAMES), 12);
        Pgn.parse("1. Nf3 d5 2. d4 Nf6 1-0\n1. d4 d5 2. Nf3 Nf6 0-1").forEach(builder::addGame);
        try (var source = new StringReader("eco\tname\tpgn\nD00\tQueen’s Pawn\t1. d4 d5 2. Nf3\n"
                + "A00\tTransposition fixture\t1. Nf3 d5 2. d4\n")) {
            OpeningBookFiles.addNames(source, NAMES, builder);
        }

        var book = builder.build();
        Path path = temporary.resolve("openings.tsv");
        OpeningBookFiles.write(path, book);
        OpeningBook decoded = OpeningBookFiles.read(path);

        Position a = play("g1f3", "d7d5", "d2d4");
        Position b = play("d2d4", "d7d5", "g1f3");
        var entry = decoded.lookup(a).orElseThrow();
        assertEquals(entry, decoded.lookup(b).orElseThrow());
        assertEquals(2, entry.names().size());
        var indexes = List.of(decoded, book);
        assertEquals(entry.names(), OpeningBook.match(List.of(b), indexes).orElseThrow().names());
        assertEquals(0, OpeningBook.match(List.of(a), indexes).orElseThrow().distance());
        assertEquals(1, OpeningBook.match(List.of(a, play("g1f3", "d7d5", "d2d4", "g8f6")), indexes)
                .orElseThrow().distance());
        assertTrue(OpeningBook.match(List.of(Position.initial()), indexes).isEmpty());
        assertEquals("A00", decoded.identify(List.of(a)).orElseThrow().eco());
        assertEquals(NAMES, entry.names().getFirst().source());
        assertEquals(GAMES, decoded.metadata().statisticsSource());
        assertEquals(book.metadata(), decoded.metadata());
        assertEquals(new OpeningBook.Statistics(UciMove.parse("g8f6"), 1, 0, 1),
                entry.candidates().getFirst());

        assertEquals(1, decoded.lookup(Position.initial()).orElseThrow().candidates().stream()
                .filter(row -> row.move().equals(UciMove.parse("g1f3"))).findFirst().orElseThrow().wins());
        assertEquals(1, decoded.lookup(play("g1f3")).orElseThrow().candidates().getFirst().losses());
    }

    /** Rejects records that cannot safely be used as an indexed observation. */
    @Test
    void rejectsBrokenKeysAndAmbiguousOrIllegalMoves() {
        String header = "nchess-opening-book-1\tdjE=\turn:synthetic\n";
        String row = "S\t" + OpeningBook.key(Position.initial()) + "\te2e4\t1\t0\t0\n";
        for (String invalid : List.of(row + row, row.replace("e2e4", "e2e5"),
                row.replace(" w ", " x "), row.replace("1\t0", "0\t0"))) {
            assertThrows(IOException.class, () -> OpeningBookFiles.read(new StringReader(header + invalid)));
        }
    }

    /**
     * Replays coordinates from the standard starting position.
     *
     * @param coordinates legal moves in order
     * @return their resulting snapshot
     */
    private static Position play(String... coordinates) {
        Position position = Position.initial();
        for (String coordinate : coordinates) {
            position = ChessRules.play(position, UciMove.parse(coordinate));
        }
        return position;
    }
}
