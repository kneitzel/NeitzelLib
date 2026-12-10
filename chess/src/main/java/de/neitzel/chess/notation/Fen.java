package de.neitzel.chess.notation;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import de.neitzel.chess.CastlingRight;
import de.neitzel.chess.Piece;
import de.neitzel.chess.PieceType;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.Square;

/** Parses and writes the six fields of standard Forsyth–Edwards notation. */
public final class Fen {

    /** FEN tokens indexed by piece category. */
    private static final Map<PieceType, Character> PIECE_TOKENS = Map.of(
            PieceType.PAWN, 'p', PieceType.KNIGHT, 'n', PieceType.BISHOP, 'b',
            PieceType.ROOK, 'r', PieceType.QUEEN, 'q', PieceType.KING, 'k');

    /** Utility class. */
    private Fen() {
    }

    /**
     * Parses a snapshot and checks the syntax and local rule state.
     *
     * @param text complete FEN string
     * @return the parsed position
     * @throws IllegalArgumentException if a field is invalid or contradicts another field
     * @throws NullPointerException if the text is null
     */
    public static Position parse(String text) {
        String[] fields = Objects.requireNonNull(text, "text").strip().split("\\s+");
        if (fields.length != 6) {
            throw new IllegalArgumentException("FEN requires six fields");
        }
        Map<Square, Piece> board = parseBoard(fields[0]);
        Side side = switch (fields[1]) {
            case "w" -> Side.WHITE;
            case "b" -> Side.BLACK;
            default -> throw new IllegalArgumentException("FEN active color must be w or b");
        };
        Set<CastlingRight> rights = parseCastling(fields[2], board);
        int halfmove = parseCounter(fields[4], "half-move clock", 0);
        int fullmove = parseCounter(fields[5], "full-move number", 1);
        return new Position(board, side, rights, parseEnPassant(fields[3], side, board, halfmove), halfmove, fullmove);
    }

    /**
     * Writes a snapshot in rank order, with canonical castling token order.
     *
     * @param position snapshot to write
     * @return the six FEN fields
     * @throws NullPointerException if the position is null
     */
    public static String format(Position position) {
        Objects.requireNonNull(position, "position");
        var board = new StringBuilder();
        for (int rank = 7; rank >= 0; rank--) {
            if (rank != 7) {
                board.append('/');
            }
            int empty = 0;
            for (int file = 0; file < 8; file++) {
                Piece piece = position.pieces().get(new Square(file, rank));
                if (piece == null) {
                    empty++;
                    continue;
                }
                if (empty > 0) {
                    board.append(empty);
                    empty = 0;
                }
                char token = PIECE_TOKENS.get(piece.type());
                board.append(piece.side() == Side.WHITE ? Character.toUpperCase(token) : token);
            }
            if (empty > 0) {
                board.append(empty);
            }
        }
        StringBuilder rights = new StringBuilder();
        for (CastlingRight right : CastlingRight.values()) {
            if (position.castlingRights().contains(right)) {
                rights.append(castlingToken(right));
            }
        }
        return String.join(" ", board.toString(), position.sideToMove() == Side.WHITE ? "w" : "b",
                rights.isEmpty() ? "-" : rights.toString(),
                position.enPassantTarget().map(Square::notation).orElse("-"),
                Integer.toString(position.halfmoveClock()), Integer.toString(position.fullmoveNumber()));
    }

    /**
     * Expands the placement field and verifies material needed for a usable position.
     *
     * @param field rank tokens from eight down to one
     * @return the expanded board
     * @throws IllegalArgumentException if ranks, pieces or kings are invalid
     */
    private static Map<Square, Piece> parseBoard(String field) {
        String[] ranks = field.split("/", -1);
        if (ranks.length != 8) {
            throw new IllegalArgumentException("FEN board requires eight ranks");
        }
        Map<Square, Piece> board = new HashMap<>();
        for (int rank = 7; rank >= 0; rank--) {
            int file = 0;
            for (char token : ranks[7 - rank].toCharArray()) {
                if (token >= '1' && token <= '8') {
                    file += token - '0';
                } else {
                    if (file >= 8) {
                        throw new IllegalArgumentException("FEN board rank " + (rank + 1) + " is too long");
                    }
                    Piece piece = parsePiece(token);
                    if (piece.type() == PieceType.PAWN && (rank == 0 || rank == 7)) {
                        throw new IllegalArgumentException("FEN board has an unpromoted pawn on a back rank");
                    }
                    board.put(new Square(file++, rank), piece);
                }
            }
            if (file != 8) {
                throw new IllegalArgumentException("FEN board rank " + (rank + 1) + " must describe eight squares");
            }
        }
        for (Side side : Side.values()) {
            Piece king = new Piece(side, PieceType.KING);
            if (board.values().stream().filter(king::equals).count() != 1) {
                throw new IllegalArgumentException("FEN board requires one " + side.name().toLowerCase(Locale.ROOT) + " king");
            }
        }
        return board;
    }

    /**
     * Reads one placement token.
     *
     * @param token ASCII piece letter
     * @return its side and type
     * @throws IllegalArgumentException if the token is unknown
     */
    private static Piece parsePiece(char token) {
        for (var entry : PIECE_TOKENS.entrySet()) {
            if (token == entry.getValue()) {
                return new Piece(Side.BLACK, entry.getKey());
            }
            if (token == Character.toUpperCase(entry.getValue())) {
                return new Piece(Side.WHITE, entry.getKey());
            }
        }
        throw new IllegalArgumentException("FEN board has an unknown piece: " + token);
    }

    /**
     * Reads the castling flags and checks the relevant home squares.
     *
     * @param field castling tokens or a dash
     * @param board occupied squares
     * @return rights present in the field
     * @throws IllegalArgumentException if a token is repeated, unknown or incompatible with the board
     */
    private static Set<CastlingRight> parseCastling(String field, Map<Square, Piece> board) {
        var rights = EnumSet.noneOf(CastlingRight.class);
        if (field.equals("-")) {
            return rights;
        }
        for (char token : field.toCharArray()) {
            CastlingRight right = switch (token) {
                case 'K' -> CastlingRight.WHITE_KINGSIDE;
                case 'Q' -> CastlingRight.WHITE_QUEENSIDE;
                case 'k' -> CastlingRight.BLACK_KINGSIDE;
                case 'q' -> CastlingRight.BLACK_QUEENSIDE;
                default -> throw new IllegalArgumentException("FEN castling right is unknown: " + token);
            };
            Side side = Character.isUpperCase(token) ? Side.WHITE : Side.BLACK;
            int rank = side == Side.WHITE ? 0 : 7;
            int rookFile = Character.toLowerCase(token) == 'k' ? 7 : 0;
            if (!rights.add(right)
                    || !new Piece(side, PieceType.KING).equals(board.get(new Square(4, rank)))
                    || !new Piece(side, PieceType.ROOK).equals(board.get(new Square(rookFile, rank)))) {
                throw new IllegalArgumentException("FEN castling right conflicts with another right or the board: " + token);
            }
        }
        return rights;
    }

    /**
     * Returns the interchange token for a castling right.
     *
     * @param right one of the four standard rights
     * @return its case-sensitive FEN token
     */
    private static char castlingToken(CastlingRight right) {
        return switch (right) {
            case WHITE_KINGSIDE -> 'K';
            case WHITE_QUEENSIDE -> 'Q';
            case BLACK_KINGSIDE -> 'k';
            case BLACK_QUEENSIDE -> 'q';
        };
    }

    /**
     * Reads the raw target left by a pawn double step.
     *
     * @param field coordinate or a dash
     * @param side next side to move
     * @param board occupied squares
     * @param halfmove half-move clock
     * @return the raw target when given
     * @throws IllegalArgumentException if the field is incompatible with a preceding double step
     */
    private static Optional<Square> parseEnPassant(String field, Side side, Map<Square, Piece> board, int halfmove) {
        if (field.equals("-")) {
            return Optional.empty();
        }
        int rank = side == Side.WHITE ? 5 : 2;
        if (field.length() != 2 || field.charAt(0) < 'a' || field.charAt(0) > 'h' || field.charAt(1) != '1' + rank) {
            throw new IllegalArgumentException("FEN en passant target has an invalid coordinate for the active color");
        }
        int file = field.charAt(0) - 'a';
        Square target = new Square(file, rank);
        int step = side == Side.WHITE ? -1 : 1;
        if (halfmove != 0 || board.containsKey(target) || board.containsKey(new Square(file, rank - step))
                || !new Piece(side.opposite(), PieceType.PAWN).equals(board.get(new Square(file, rank + step)))) {
            throw new IllegalArgumentException("FEN en passant target conflicts with the board or half-move clock");
        }
        return Optional.of(target);
    }

    /**
     * Parses a decimal counter and checks its lower bound.
     *
     * @param field decimal digits
     * @param name field name for error messages
     * @param minimum smallest allowed value
     * @return parsed counter
     * @throws IllegalArgumentException if the value is outside the supported range or uses another syntax
     */
    private static int parseCounter(String field, String name, int minimum) {
        if (field.matches("[0-9]+")) {
            try {
                int value = Integer.parseInt(field);
                if (value >= minimum) {
                    return value;
                }
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException("FEN " + name + " exceeds the supported integer range", exception);
            }
        }
        throw new IllegalArgumentException("FEN " + name + " requires a decimal integer of at least " + minimum);
    }
}
