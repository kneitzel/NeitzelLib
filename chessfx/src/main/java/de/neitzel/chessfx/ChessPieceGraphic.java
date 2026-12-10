package de.neitzel.chessfx;

import de.neitzel.chess.Piece;
import de.neitzel.chess.PieceType;
import de.neitzel.chess.Side;
import javafx.scene.Group;
import javafx.scene.layout.Pane;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Shape;
import javafx.scene.transform.Scale;

/** Scales original shape-based piece artwork in a forty-unit coordinate space. */
final class ChessPieceGraphic extends Pane {

    /** Size of the artwork coordinate space. */
    private static final double VIEW_SIZE = 40;
    /** Artwork group kept independent of its layout bounds. */
    private final Group artwork = new Group();
    /** Scale relative to the origin of the artwork coordinates. */
    private final Scale scale = new Scale();

    /**
     * Creates a piece illustration using the board stylesheet for its colors.
     *
     * @param piece side and type
     */
    ChessPieceGraphic(Piece piece) {
        getStyleClass().addAll("chess-piece", piece.side() == Side.WHITE ? "white-piece" : "black-piece");
        artwork.getTransforms().add(scale);
        artwork.setManaged(false);
        for (Shape shape : shapes(piece.type())) {
            shape.getStyleClass().add("piece-shape");
            artwork.getChildren().add(shape);
        }
        getChildren().add(artwork);
        setMouseTransparent(true);
    }

    /**
     * Lays out the original artwork centered and scaled to this cell.
     */
    @Override
    protected void layoutChildren() {
        double size = Math.min(getWidth(), getHeight()) * 0.79;
        scale.setX(size / VIEW_SIZE);
        scale.setY(size / VIEW_SIZE);
        artwork.setLayoutX((getWidth() - size) / 2);
        artwork.setLayoutY((getHeight() - size) / 2);
    }

    /**
     * Builds contrasting silhouettes with familiar piece features.
     *
     * @param type piece type
     * @return artwork shapes in back-to-front order
     */
    private static Shape[] shapes(PieceType type) {
        var base = new Polygon(8, 29, 32, 29, 35, 35, 5, 35);
        return switch (type) {
            case KING -> new Shape[] {
                new Polygon(18, 3, 22, 3, 22, 7, 27, 7, 27, 11, 22, 11, 22, 19, 18, 19, 18, 11, 13, 11, 13, 7, 18, 7),
                new Polygon(7, 15, 15, 15, 20, 20, 25, 15, 33, 15, 29, 29, 11, 29), base
            };
            case QUEEN -> new Shape[] {
                new Polygon(5, 12, 12, 20, 14, 8, 20, 19, 26, 8, 28, 20, 35, 12, 29, 29, 11, 29),
                new Circle(5, 10, 2.4), new Circle(14, 6, 2.4), new Circle(26, 6, 2.4), new Circle(35, 10, 2.4), base
            };
            case ROOK -> new Shape[] {
                new Polygon(8, 7, 14, 7, 14, 12, 17, 12, 17, 7, 23, 7, 23, 12, 26, 12, 26, 7, 32, 7,
                        32, 17, 27, 22, 28, 29, 12, 29, 13, 22, 8, 17), base
            };
            case BISHOP -> new Shape[] {
                new Circle(20, 5, 2.6),
                new Polygon(20, 7, 24, 11, 19, 17, 25, 14, 29, 20, 26, 25, 24, 25, 28, 29,
                        12, 29, 16, 25, 14, 25, 11, 20, 13, 15), base
            };
            case KNIGHT -> new Shape[] {
                new Polygon(12, 29, 15, 23, 22, 18, 14, 19, 8, 23, 5, 19, 12, 11, 12, 5, 18, 8,
                        24, 6, 31, 12, 33, 18, 31, 29), base
            };
            case PAWN -> new Shape[] {
                new Polygon(15, 15, 25, 15, 25, 23, 29, 29, 11, 29, 15, 23), new Circle(20, 12, 6.2), base
            };
        };
    }
}
