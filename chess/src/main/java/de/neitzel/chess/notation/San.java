package de.neitzel.chess.notation;

import java.util.List;
import java.util.regex.Pattern;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.PieceType;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.Square;

import static de.neitzel.chess.PieceType.PAWN;

/** Reads and writes English Standard Algebraic Notation for standard chess. */
public final class San {

    /** Legal token components before king-safety and ambiguity checks. */
    private static final Pattern REGULAR = Pattern.compile(
            "([KQRBN]?)([a-h]?)([1-8]?)(x?)([a-h][1-8])(?:=([QRBN]))?");

    /** Utility class. */
    private San() {
    }

    /**
     * Resolves one algebraic token against the legal moves of the position.
     * Castling zeros and omitted check suffixes are accepted on import.
     *
     * @param position starting snapshot
     * @param token notation for one move
     * @return the unique matching legal move
     * @throws IllegalArgumentException if the token is malformed, ambiguous or illegal
     */
    public static Move parse(Position position, String token) {
        String text = token.strip();
        String suffix = text.endsWith("+") || text.endsWith("#") ? text.substring(text.length() - 1) : "";
        String body = text.substring(0, text.length() - suffix.length()).replace('0', 'O');
        List<Move> legal = ChessRules.legalMoves(position);
        List<Move> matches;
        if (body.equals("O-O") || body.equals("O-O-O")) {
            int rank = position.sideToMove() == Side.WHITE ? 0 : 7;
            Move castle = new Move(new Square(4, rank), new Square(body.equals("O-O") ? 6 : 2, rank));
            matches = legal.contains(castle) && ChessRules.isCastlingMove(position, castle)
                    ? List.of(castle) : List.of();
        } else {
            var matcher = REGULAR.matcher(body);
            if (!matcher.matches()) {
                throw new IllegalArgumentException("Invalid SAN syntax: " + token);
            }
            String piece = matcher.group(1);
            String file = matcher.group(2);
            String rank = matcher.group(3);
            boolean capture = !matcher.group(4).isEmpty();
            Square to = Square.parse(matcher.group(5));
            String promotion = matcher.group(6);
            if (piece.isEmpty() && (!rank.isEmpty() || capture != !file.isEmpty())) {
                throw new IllegalArgumentException("Invalid SAN pawn origin: " + token);
            }
            matches = legal.stream().filter(move -> move.to().equals(to)
                    && letter(position.pieces().get(move.from()).type()).equals(piece)
                    && (file.isEmpty() || move.from().notation().startsWith(file))
                    && (rank.isEmpty() || move.from().notation().endsWith(rank))
                    && isCapture(position, move) == capture
                    && move.promotion().map(San::letter).orElse("").equals(promotion == null ? "" : promotion)).toList();
        }
        if (matches.size() > 1) {
            throw new IllegalArgumentException("Ambiguous SAN move: " + token);
        }
        if (matches.isEmpty()) {
            throw new IllegalArgumentException("Illegal SAN move in this position: " + token);
        }
        Move move = matches.getFirst();
        if (!suffix.isEmpty() && !checkSuffix(position, move).equals(suffix)) {
            throw new IllegalArgumentException("Incorrect SAN check or mate suffix: " + token);
        }
        return move;
    }

    /**
     * Formats one legal move with canonical disambiguation and check or mate suffix.
     *
     * @param position starting snapshot
     * @param move legal move from the snapshot
     * @return canonical SAN token
     * @throws IllegalArgumentException if the move is illegal
     */
    public static String format(Position position, Move move) {
        List<Move> legal = ChessRules.legalMoves(position);
        if (!legal.contains(move)) {
            throw new IllegalArgumentException("Cannot format an illegal move in SAN: " + UciMove.format(move));
        }
        PieceType type = position.pieces().get(move.from()).type();
        String suffix = checkSuffix(position, move);
        if (ChessRules.isCastlingMove(position, move)) {
            return (move.to().file() == 6 ? "O-O" : "O-O-O") + suffix;
        }
        boolean capture = isCapture(position, move);
        String origin = type == PAWN && capture ? move.from().notation().substring(0, 1)
                : disambiguation(position, legal, move, type);
        String promotion = move.promotion().map(value -> "=" + letter(value)).orElse("");
        return letter(type) + origin + (capture ? "x" : "") + move.to().notation() + promotion + suffix;
    }

    /**
     * Chooses the shortest origin qualifier that identifies one legal piece.
     *
     * @param position board before the move
     * @param legal legal alternatives
     * @param move selected move
     * @param type selected piece type
     * @return empty qualifier, file, rank or complete origin
     */
    private static String disambiguation(Position position, List<Move> legal, Move move, PieceType type) {
        if (type == PAWN) {
            return "";
        }
        List<Move> siblings = legal.stream().filter(other -> !other.from().equals(move.from())
                && other.to().equals(move.to()) && position.pieces().get(other.from()).type() == type).toList();
        if (siblings.isEmpty()) {
            return "";
        }
        String from = move.from().notation();
        if (siblings.stream().noneMatch(other -> other.from().file() == move.from().file())) {
            return from.substring(0, 1);
        }
        if (siblings.stream().noneMatch(other -> other.from().rank() == move.from().rank())) {
            return from.substring(1);
        }
        return from;
    }

    /**
     * Detects a regular capture or a pawn capture on the raw en passant target.
     *
     * @param position board before the move
     * @param move legal move from that board
     * @return whether the move captures
     */
    private static boolean isCapture(Position position, Move move) {
        return position.pieces().containsKey(move.to())
                || position.pieces().get(move.from()).type() == PAWN && move.from().file() != move.to().file();
    }

    /**
     * Evaluates the position after a legal move for check notation.
     *
     * @param position board before the move
     * @param move legal move
     * @return empty text, plus for check or hash for mate
     */
    private static String checkSuffix(Position position, Move move) {
        Position next = ChessRules.play(position, move);
        if (!ChessRules.isInCheck(next, next.sideToMove())) {
            return "";
        }
        return ChessRules.legalMoves(next).isEmpty() ? "#" : "+";
    }

    /**
     * Returns the English notation prefix for a piece.
     *
     * @param type piece category
     * @return uppercase piece letter, or empty for a pawn
     */
    private static String letter(PieceType type) {
        return switch (type) {
            case PAWN -> "";
            case KNIGHT -> "N";
            case BISHOP -> "B";
            case ROOK -> "R";
            case QUEEN -> "Q";
            case KING -> "K";
        };
    }
}
