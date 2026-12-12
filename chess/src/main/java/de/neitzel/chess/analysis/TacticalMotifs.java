package de.neitzel.chess.analysis;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.MoveGenerator;
import de.neitzel.chess.Piece;
import de.neitzel.chess.PieceType;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.Square;
import de.neitzel.chess.search.StaticExchange;

/** Extracts directly explainable tactical patterns from validated principal variations. */
public final class TacticalMotifs {

    /** Ray directions in file and rank offsets. */
    private static final int[][] RAYS = {
        {1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
    };

    /** Utility class. */
    private TacticalMotifs() {
    }

    /**
     * Checks every supplied move and reports supported patterns at its original ply.
     *
     * @param root position at the start of the supplied line
     * @param line legal analyzed continuation
     * @return structured evidence in chronological order
     */
    public static List<Evidence> explain(Position root, List<Move> line) {
        var result = new ArrayList<Evidence>();
        Position position = root;
        for (int ply = 0; ply < line.size(); ply++) {
            Move move = line.get(ply);
            Position child = ChessRules.play(position, move);
            var context = new Step(ply, position, child, move);
            fork(context).ifPresent(result::add);
            rays(context, result);
            discovery(context, result);
            mate(context).ifPresent(result::add);
            position = child;
        }
        return List.copyOf(result);
    }

    /**
     * Explains one candidate while keeping alternative replies legal and replayable.
     *
     * @param root position before the candidate
     * @param move legal candidate
     * @return motifs created by the candidate
     */
    public static List<Evidence> explain(Position root, Move move) {
        return explain(root, List.of(move));
    }

    /**
     * Looks for an attacker that reaches two significant targets.
     *
     * @param step one played candidate
     * @return evidence for a fork, if any
     */
    private static Optional<Evidence> fork(Step step) {
        Square origin = step.move().to();
        var targets = MoveGenerator.attackedSquares(step.after(), origin).stream()
                .filter(square -> isTarget(step.after().pieces().get(square), step.attacker())).toList();
        if (targets.size() < 2) {
            return Optional.empty();
        }
        var squares = new ArrayList<Square>();
        squares.add(origin);
        squares.addAll(targets);
        return Optional.of(verifyReplies(step, Kind.FORK, squares, reply -> ChessRules.legalMoves(reply).stream()
                .filter(move -> move.from().equals(origin) && targets.contains(move.to()))
                .filter(move -> isTarget(reply.pieces().get(move.to()), step.attacker()))
                .filter(move -> StaticExchange.score(reply, move) > 0).findFirst()));
    }

    /**
     * Searches slider rays for line pressure through an opposing front piece.
     *
     * @param step one played candidate
     * @param result destination for newly found motifs
     */
    private static void rays(Step step, List<Evidence> result) {
        Square origin = step.move().to();
        Piece slider = step.after().pieces().get(origin);
        for (int index = 0; index < RAYS.length; index++) {
            boolean diagonal = index >= 4;
            if (slider.type() != PieceType.QUEEN && slider.type() != (diagonal ? PieceType.BISHOP : PieceType.ROOK)) {
                continue;
            }
            int[] ray = RAYS[index];
            var pair = firstTwo(step.after(), origin, ray[0], ray[1]);
            if (pair.size() < 2) {
                continue;
            }
            Piece front = step.after().pieces().get(pair.getFirst());
            Piece rear = step.after().pieces().get(pair.getLast());
            if (front.side() != step.attacker() && rear.side() != step.attacker()) {
                var squares = List.of(origin, pair.getFirst(), pair.getLast());
                if (rear.type() == PieceType.KING) {
                    result.add(step.geometry(Kind.PIN, squares));
                } else if (front.type() == PieceType.KING) {
                    result.add(step.geometry(Kind.SKEWER, squares));
                }
            }
        }
    }

    /**
     * Gets the first two occupied squares along a single ray.
     *
     * @param position snapshot containing the occupants
     * @param origin ray origin
     * @param df file direction
     * @param dr rank direction
     * @return up to two occupied squares
     */
    private static List<Square> firstTwo(Position position, Square origin, int df, int dr) {
        var result = new ArrayList<Square>();
        int file = origin.file() + df;
        int rank = origin.rank() + dr;
        while (file >= 0 && file < 8 && rank >= 0 && rank < 8 && result.size() < 2) {
            var square = new Square(file, rank);
            if (position.pieces().containsKey(square)) {
                result.add(square);
            }
            file += df;
            rank += dr;
        }
        return result;
    }

    /**
     * Finds an existing slider opened by removing the moved piece from its ray.
     *
     * @param step one played candidate
     * @param result destination for discovered attack evidence
     */
    private static void discovery(Step step, List<Evidence> result) {
        var pieces = step.after().pieces().entrySet().stream()
                .sorted(Map.Entry.comparingByKey(java.util.Comparator.comparing(Square::notation))).toList();
        for (var entry : pieces) {
            Square source = entry.getKey();
            Piece slider = entry.getValue();
            if (slider.side() != step.attacker() || !slider.equals(step.before().pieces().get(source))
                    || (slider.type() != PieceType.ROOK && slider.type() != PieceType.BISHOP && slider.type() != PieceType.QUEEN)) {
                continue;
            }
            var previously = MoveGenerator.attackedSquares(step.before(), source);
            if (!previously.contains(step.move().from())) {
                continue;
            }
            for (Square target : MoveGenerator.attackedSquares(step.after(), source)) {
                if (!previously.contains(target) && isTarget(step.after().pieces().get(target), step.attacker())
                        && between(source, step.move().from(), target)) {
                    result.add(step.geometry(Kind.DISCOVERED_ATTACK, List.of(source, step.move().from(), target)));
                }
            }
        }
    }

    /**
     * Checks that the former blocker lies on the newly opened segment.
     *
     * @param start slider square
     * @param middle previous blocker
     * @param end attacked square
     * @return whether the blocker was strictly between source and target
     */
    private static boolean between(Square start, Square middle, Square end) {
        int df = end.file() - start.file();
        int dr = end.rank() - start.rank();
        int mf = middle.file() - start.file();
        int mr = middle.rank() - start.rank();
        return df * mr == dr * mf && df * mf + dr * mr > 0 && df * mf + dr * mr < df * df + dr * dr;
    }

    /**
     * Recognizes mate or a quiet move threatening a one-move mate.
     *
     * @param step one played candidate
     * @return mate-threat evidence if a legal continuation supports it
     */
    private static Optional<Evidence> mate(Step step) {
        var board = step.after();
        boolean check = ChessRules.isInCheck(board, board.sideToMove());
        if (check) {
            if (ChessRules.legalMoves(board).isEmpty()) {
                return Optional.of(new Evidence(step.ply(), Kind.MATE_THREAT, Certainty.CONFIRMED,
                        step.attacker(), List.of(step.move().to()), List.of(step.move())));
            }
            return Optional.empty();
        }
        if (ChessRules.legalMoves(board).isEmpty()) {
            return Optional.empty();
        }
        var waiting = new Position(board.pieces(), step.attacker(), board.castlingRights(), Optional.empty(),
                board.halfmoveClock(), board.fullmoveNumber());
        var continuation = mateInOne(waiting);
        if (continuation.isEmpty()) {
            return Optional.empty();
        }
        var threat = continuation.orElseThrow();
        return Optional.of(verifyReplies(step, Kind.MATE_THREAT, List.of(threat.from(), threat.to()), TacticalMotifs::mateInOne));
    }

    /**
     * Finds one actual checkmating move.
     *
     * @param position attacker to move
     * @return legal checkmate when available
     */
    private static Optional<Move> mateInOne(Position position) {
        for (Move move : ChessRules.legalMoves(position)) {
            Position reply = ChessRules.play(position, move);
            if (ChessRules.isInCheck(reply, reply.sideToMove()) && ChessRules.legalMoves(reply).isEmpty()) {
                return Optional.of(move);
            }
        }
        return Optional.empty();
    }

    /**
     * Checks all legal defenses and retains a replayable success or counterexample.
     *
     * @param step examined candidate
     * @param kind detected pattern
     * @param squares participating model squares
     * @param followup verification of an immediate follow-up after the defense
     * @return verified or defeatable pattern
     */
    private static Evidence verifyReplies(Step step, Kind kind, List<Square> squares,
                                          Function<Position, Optional<Move>> followup) {
        List<Move> witness = List.of(step.move());
        List<Move> defenses = ChessRules.legalMoves(step.after());
        for (Move defense : defenses) {
            Position answer = ChessRules.play(step.after(), defense);
            Optional<Move> continuation = followup.apply(answer);
            if (continuation.isEmpty()) {
                return new Evidence(step.ply(), kind, Certainty.THREAT, step.attacker(), squares,
                        List.of(step.move(), defense));
            }
            witness = List.of(step.move(), defense, continuation.orElseThrow());
        }
        return new Evidence(step.ply(), kind, defenses.isEmpty() ? Certainty.GEOMETRY : Certainty.CONFIRMED,
                step.attacker(), squares, witness);
    }

    /**
     * Checks whether a square contains a significant opposing target.
     *
     * @param piece occupant or null
     * @param attacker side creating the pattern
     * @return whether the piece is an opposing king or non-pawn piece
     */
    private static boolean isTarget(Piece piece, Side attacker) {
        return piece != null && piece.side() != attacker && piece.type() != PieceType.PAWN;
    }

    /** Teaching patterns recognized by the geometric and legal checks. */
    public enum Kind {
        /** One piece attacks two significant targets. */
        FORK,
        /** A piece shields its king from a slider. */
        PIN,
        /** A checked king shields an opposing piece behind it. */
        SKEWER,
        /** A move removes the blocker from a friendly slider's attack. */
        DISCOVERED_ATTACK,
        /** Immediate mate or a threat of mate in one on the next turn. */
        MATE_THREAT
    }

    /** Scope of the evidence provided by an explanation. */
    public enum Certainty {
        /** The geometry establishes the pattern. */
        GEOMETRY,
        /** A legal defense prevents the checked immediate follow-up. */
        THREAT,
        /** Every legal defense allows the checked immediate follow-up, or mate is already on the board. */
        CONFIRMED
    }

    /**
     * Structured motif explanation and a legal demonstration.
     *
     * @param ply zero-based offset into the input variation
     * @param kind recognized pattern
     * @param certainty geometry, threat or bounded proof
     * @param attacker side creating the motif
     * @param squares participating squares, in pattern order
     * @param variation evidence moves beginning at the indicated ply
     */
    public record Evidence(int ply, Kind kind, Certainty certainty, Side attacker, List<Square> squares,
                           List<Move> variation) {

        /** Captures geometry and evidence in immutable lists.
         * @param ply zero-based offset into the input variation
         * @param kind recognized pattern
         * @param certainty geometry, threat or bounded proof
         * @param attacker side creating the motif
         * @param squares participating squares, in pattern order
         * @param variation evidence moves beginning at the indicated ply
         */
        public Evidence {
            squares = List.copyOf(squares);
            variation = List.copyOf(variation);
        }
    }

    /**
     * Analysis context for one legal candidate.
     *
     * @param ply zero-based offset in the supplied line
     * @param before position before the candidate
     * @param after position after it
     * @param move candidate move
     */
    private record Step(int ply, Position before, Position after, Move move) {

        /**
         * Returns the side that played the candidate.
         *
         * @return attacker color
         */
        Side attacker() {
            return before.sideToMove();
        }

        /**
         * Documents a geometric pattern without claiming a forced material gain.
         *
         * @param kind pattern identified
         * @param squares participating squares
         * @return geometric explanation and legal first move
         */
        Evidence geometry(Kind kind, List<Square> squares) {
            return new Evidence(ply, kind, Certainty.GEOMETRY, attacker(), squares, List.of(move));
        }
    }
}
