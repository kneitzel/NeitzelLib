package de.neitzel.fx.control;

import java.util.Locale;
import javafx.beans.InvalidationListener;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.collections.WeakListChangeListener;
import javafx.event.ActionEvent;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.stage.Popup;

/** A free-form field offering case-insensitive prefix matches from an observable list. */
public final class AutoCompleteTextField extends TextField {
    /** Estimated completion-row height used to size the suggestions popup. */
    private static final int ROW_HEIGHT = 26;
    /** Completion choices available to the input control. */
    private final ObservableList<String> suggestions = FXCollections.observableArrayList();
    /**
     * Optional live catalogue. Without a source the fixed FXML suggestions are used.
     * <p>
     * Observable source of completion candidates.
     * The public property is writable and is observed on the JavaFX application thread.
     */
    private final ObjectProperty<ObservableList<String>> suggestionsSource =
            new SimpleObjectProperty<>(this, "suggestionsSource") {
                /** {@inheritDoc} */
                @Override public void unbind() {
                    if (isBound()) {
                        super.unbind();
                        set(null);
                    }
                }
            };
    /** Listener refreshing candidates when the source list changes. */
    private final ListChangeListener<String> contentChanged = change -> updateSuggestions();
    /** Weak wrapper used while observing the suggestion source. */
    private final WeakListChangeListener<String> weakContentChanged = new WeakListChangeListener<>(contentChanged);
    /** Current list carrying the completion listener. */
    private ObservableList<String> observedSuggestions;
    /** List control presenting matching completion candidates. */
    private final ListView<String> choices = new ListView<>();
    /** Popup owned by the active UI interaction. */
    private final Popup popup = new Popup();
    /** Guards input and suggestion updates while applying a choice. */
    private boolean accepting;

    /** Creates the auto complete text field with its initial state. */
    public AutoCompleteTextField() {
        popup.setAutoHide(true);
        popup.getContent().add(choices);
        choices.setFocusTraversable(false);
        choices.setFixedCellSize(ROW_HEIGHT);
        choices.setOnMouseClicked(event -> {
            var value = choices.getSelectionModel().getSelectedItem();
            if (event.getButton() == MouseButton.PRIMARY && value != null) accept(value);
        });
        suggestionsSource.addListener((InvalidationListener) ignored -> observeSuggestions());
        textProperty().addListener((property, before, after) -> updateSuggestions());
        sceneProperty().addListener((property, before, after) -> {
            popup.hide();
            observeSuggestions();
        });
        disabledProperty().addListener((property, before, disabled) -> {
            if (disabled) popup.hide();
        });
        addEventFilter(KeyEvent.KEY_PRESSED, this::handleKey);
    }

    /**
     * Exposes the list used by the completion popup.
     *
     * @return completion choices available to the input control
     */
    public ObservableList<String> getSuggestions() {
        return suggestions;
    }

    public ObjectProperty<ObservableList<String>> suggestionsSourceProperty() { return suggestionsSource; }
    /**
     * Reads observable source of completion candidates.
     *
     * @return observable source of completion candidates
     */
    public ObservableList<String> getSuggestionsSource() { return suggestionsSource.get(); }
    /**
     * Updates observable source of completion candidates.
     *
     * @param value observable candidates used to propose completions
     */
    public void setSuggestionsSource(ObservableList<String> value) { suggestionsSource.set(value); }

    /** Updates observation when the completion list changes. */
    private void observeSuggestions() {
        var source = getSuggestionsSource();
        var next = getScene() == null ? null : source == null ? suggestions : source;
        if (observedSuggestions == next) return;
        if (observedSuggestions != null) observedSuggestions.removeListener(weakContentChanged);
        observedSuggestions = next;
        if (next != null) next.addListener(weakContentChanged);
        updateSuggestions();
    }

    /**
     * Handles keyboard navigation and acceptance while choosing a suggestion.
     *
     * @param event input or lifecycle event delivered to the handler
     */
    private void handleKey(KeyEvent event) {
        var selection = choices.getSelectionModel();
        if (event.getCode() == KeyCode.DOWN || event.getCode() == KeyCode.UP && popup.isShowing()) {
            if (!popup.isShowing()) updateSuggestions();
            if (!popup.isShowing()) return;
            if (event.getCode() == KeyCode.DOWN) selection.selectNext();
            else selection.selectPrevious();
            choices.scrollTo(selection.getSelectedIndex());
            event.consume();
        } else if (popup.isShowing() && event.getCode() == KeyCode.ESCAPE) {
            popup.hide();
            event.consume();
        } else if (popup.isShowing() && event.getCode() == KeyCode.ENTER) {
            var value = selection.getSelectedItem();
            popup.hide();
            if (value != null) {
                accept(value);
                event.consume();
            }
        } else if (event.getCode() == KeyCode.TAB) {
            popup.hide();
        }
    }

    /** Recomputes the candidates displayed for the current input text. */
    private void updateSuggestions() {
        if (observedSuggestions == null || accepting || !isFocused() || isDisabled() || getScene() == null
                || getScene().getWindow() == null || !getScene().getWindow().isShowing()) return;
        String prefix = getText() == null ? "" : getText().strip().toLowerCase(Locale.ROOT);
        var matches = prefix.isEmpty() ? java.util.List.<String>of()
                : observedSuggestions.stream().filter(value -> value != null && !value.isBlank())
                        .filter(value -> value.toLowerCase(Locale.ROOT).startsWith(prefix)).distinct().limit(10).toList();
        choices.getItems().setAll(matches);
        choices.getSelectionModel().clearSelection();
        if (matches.isEmpty()) {
            popup.hide();
            return;
        }
        var bounds = localToScreen(getBoundsInLocal());
        if (bounds == null) return;
        choices.setPrefSize(Math.max(170, bounds.getWidth()), ROW_HEIGHT * matches.size() + 2);
        if (!popup.isShowing()) popup.show(this, bounds.getMinX(), bounds.getMaxY());
    }

    /**
     * Writes the chosen suggestion into the text field and closes the popup.
     *
     * @param value suggestion selected to replace the editor text
     */
    private void accept(String value) {
        accepting = true;
        try {
            popup.hide();
            setText(value);
            positionCaret(value.length());
            fireEvent(new ActionEvent());
        } finally {
            accepting = false;
        }
    }
}
