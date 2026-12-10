package de.neitzel.chess.notation;

import java.util.Optional;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.PieceType;
import de.neitzel.chess.Position;
import de.neitzel.chess.Square;

/** Encodes moves using the UCI coordinate format for standard chess. */
public final class UciMove {

    /** Utility class. */
    private UciMove() {
    }

    /**
     * Reads origin, destination and optional promotion from one UCI token.
     *
     * @param token the four or five character move token
     * @return the proposed move
     * @throws IllegalArgumentException if the token is malformed
     */
    public static Move parse(String token) {
        if (token.length() != 4 && token.length() != 5) {
            throw new IllegalArgumentException("Expected a UCI move with four coordinates and optional promotion: " + token);
        }
        Square from = Square.parse(token.substring(0, 2));
        Square to = Square.parse(token.substring(2, 4));
        if (token.length() == 4) {
            return new Move(from, to);
        }
        PieceType promotion = switch (token.charAt(4)) {
            case 'q' -> PieceType.QUEEN;
            case 'r' -> PieceType.ROOK;
            case 'b' -> PieceType.BISHOP;
            case 'n' -> PieceType.KNIGHT;
            default -> throw new IllegalArgumentException("Unknown UCI promotion piece: " + token.charAt(4));
        };
        return new Move(from, to, Optional.of(promotion));
    }

    /**
     * Parses a move and validates it against the given board.
     *
     * @param position snapshot the move applies to
     * @param token the coordinate move token
     * @return a legal move
     * @throws IllegalArgumentException if the token or move is invalid
     */
    public static Move parseLegal(Position position, String token) {
        Move move = parse(token);
        if (!ChessRules.isLegal(position, move)) {
            throw new IllegalArgumentException("Illegal UCI move in this position: " + token);
        }
        return move;
    }

    /**
     * Writes a move in UCI notation.
     *
     * @param move move to encode
     * @return the coordinate token
     */
    public static String format(Move move) {
        String coordinates = move.from().notation() + move.to().notation();
        if (move.promotion().isEmpty()) {
            return coordinates;
        }
        return coordinates + switch (move.promotion().orElseThrow()) {
            case QUEEN -> "q";
            case ROOK -> "r";
            case BISHOP -> "b";
            case KNIGHT -> "n";
            default -> throw new IllegalArgumentException("Invalid promotion piece");
        };
    }
}
