package de.neitzel.chessfx;

import java.util.LinkedHashMap;
import java.util.List;

import de.neitzel.chess.Move;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.input.KeyEvent;
import javafx.stage.Modality;
import javafx.stage.Window;

/** Allows keyboard and pointer selection of an available promotion move. */
final class PromotionDialog extends Dialog<Move> {

    /**
     * Creates one button per legal choice, with accelerators Q, R, B and N.
     *
     * @param owner board window
     * @param choices legal promotion moves for the requested endpoints
     */
    PromotionDialog(Window owner, List<Move> choices) {
        initOwner(owner);
        initModality(Modality.WINDOW_MODAL);
        setTitle("Promotion");
        setHeaderText("Choose a promotion piece");
        getDialogPane().setContentText("Press Q for queen, R for rook, B for bishop, or N for knight.");
        var buttons = new LinkedHashMap<ButtonType, Move>();
        for (Move move : choices) {
            String name = switch (move.promotion().orElseThrow()) {
                case QUEEN -> "Queen";
                case ROOK -> "Rook";
                case BISHOP -> "Bishop";
                case KNIGHT -> "Knight";
                default -> throw new IllegalArgumentException("Expected a legal promotion piece");
            };
            buttons.put(new ButtonType(name, name.equals("Queen") ? ButtonBar.ButtonData.OK_DONE
                    : ButtonBar.ButtonData.OTHER), move);
        }
        getDialogPane().getButtonTypes().addAll(buttons.keySet());
        getDialogPane().getButtonTypes().add(ButtonType.CANCEL);
        setResultConverter(buttons::get);
        getDialogPane().addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            String name = switch (event.getCode()) {
                case Q -> "Queen";
                case R -> "Rook";
                case B -> "Bishop";
                case N -> "Knight";
                default -> "";
            };
            buttons.entrySet().stream().filter(entry -> entry.getKey().getText().equals(name)).findFirst()
                    .ifPresent(entry -> {
                        setResult(entry.getValue());
                        close();
                        event.consume();
                    });
        });
    }
}
