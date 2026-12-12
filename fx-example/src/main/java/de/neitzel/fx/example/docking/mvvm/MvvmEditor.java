package de.neitzel.fx.example.docking.mvvm;

import de.neitzel.fx.docking.Dockable;
import de.neitzel.fx.docking.DockableId;
import de.neitzel.fx.example.model.Note;
import de.neitzel.fx.injection.NeitzelViewDependencies;
import de.neitzel.fx.view.LoadedView;
import de.neitzel.fx.view.ViewLoader;
import de.neitzel.fx.view.ViewModelContext;
import de.neitzel.injection.ApplicationContext;
import java.util.Set;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.StringBinding;
import javafx.beans.property.Property;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.value.ChangeListener;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToolBar;
import lombok.Getter;

/** Application adapter: one loaded View becomes ordinary Dockable content. */
public final class MvvmEditor implements AutoCloseable {
    /**
     * Application object represented by the view or result row.
     * @return application object represented by the view or result row
     */
    @Getter private final Note model = new Note("Edit this note, then move or float its tab.");
    /** Context providing the view models used by these views. */
    private final ViewModelContext models = new ViewModelContext();
    /**
     * Presentation node or object associated with the model.
     * @return presentation node or object associated with the model
     */
    @Getter private final LoadedView view;
    /**
     * Content registered with the docking workspace.
     * @return content registered with the docking workspace
     */
    @Getter private final Dockable dockable;
    /** Characters read or displayed by the operation. */
    private final Property<String> text;
    /** Observable outcome displayed for this operation. */
    private final Label status;
    /** Clear action or flag selected by the caller. */
    private final Button clear;
    /** Binding kept for the lifetime of the open editor. */
    private final StringBinding titleBinding;
    /** Binding kept for the lifetime of the open editor. */
    private final StringBinding statusBinding;
    /** Editor contents captured by the last successful save. */
    private String checkpoint;
    /** Prevents releasing the same view resources twice. */
    private boolean released;
    /**
     * Exposes observable changes to the editor's unsaved state.
     * <p>
     * Whether local changes still need to be saved.
     * The public property is read-only and is observed on the JavaFX application thread.
     */
    private final ReadOnlyBooleanWrapper dirty = new ReadOnlyBooleanWrapper(this, "dirty");
    /** Listener observing edits to the active document. */
    private final ChangeListener<String> changed = (observable, old, current) -> dirty.set(!java.util.Objects.equals(checkpoint, current));

    /**
     * Creates the mvvm editor with identifier used to look up this entry.
     *
     * @param id identifier used to look up this entry
     */
    @SuppressWarnings("unchecked")
    public MvvmEditor(String id) {
        var dependencies = new NeitzelViewDependencies(new ApplicationContext(MvvmEditor.class), Set.of());
        view = ViewLoader.loadWithDependencies(
                MvvmEditor.class.getResource("MvvmEditor.fxml"), model, dependencies, models);
        text = (Property<String>) view.property("text");
        TextArea input = (TextArea) view.getRoot().lookup("#text");
        dockable = new Dockable(new DockableId(id), view.getRoot());
        dockable.setFocusTarget(() -> input);
        checkpoint = model.getText();
        text.addListener(changed);
        titleBinding = Bindings.createStringBinding(() -> "Notes" + (dirty.get() ? " *" : ""), dirty);
        dockable.titleProperty().bind(titleBinding);
        status = (Label) view.getRoot().lookup("#localMessage");
        statusBinding = Bindings.createStringBinding(() -> java.util.Objects.toString(text.getValue(), "").length() + " characters", text);
        status.textProperty().bind(statusBinding);
        ToolBar tools = (ToolBar) view.getRoot().lookup("#localTools");
        clear = (Button) tools.getItems().getFirst();
        clear.setOnAction(event -> input.clear());
        dockable.setOnClosed(this::close);
        dockable.setOnDiscarded(this::close);
    }

    public ReadOnlyBooleanProperty dirtyProperty() { return dirty.getReadOnlyProperty(); }

    /** Records an in-memory checkpoint; this example does not write a file. */
    public void checkpoint() {
        if (released) return;
        checkpoint = text.getValue();
        dirty.set(false);
    }

    /** Releases the editor's bindings and its managed View. */
    @Override public void close() {
        if (released) return;
        released = true;
        text.removeListener(changed);
        dockable.titleProperty().unbind();
        titleBinding.dispose();
        status.textProperty().unbind();
        statusBinding.dispose();
        status.setText("Released application listeners");
        clear.setOnAction(null);
        clear.setDisable(true);
        models.close();
    }
}
