package de.neitzel.fx.example.docking.workspace;

import de.neitzel.fx.control.StatusBar;
import de.neitzel.fx.docking.Dockable;
import de.neitzel.fx.docking.DockableId;
import de.neitzel.fx.example.docking.mvvm.MvvmEditor;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.StringBinding;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToolBar;
import javafx.scene.layout.BorderPane;
import lombok.Getter;

/** Application-owned editor resources. Moving content never rebuilds this adapter. */
final class WorkspaceEditor implements AutoCloseable {
    /**
     * Content registered with the docking workspace.
     * @return content registered with the docking workspace
     */
    @Getter private final Dockable dockable;
    /**
     * Control holding the editor's current text.
     * @return control holding the editor's current text
     */
    @Getter private final TextArea input;
    /** Human-readable label displayed for the content. */
    private final String title;
    /** View-model integration used by the reference workspace. */
    private final MvvmEditor mvvm;
    /** Binding kept for the lifetime of the open editor. */
    private final StringBinding titleBinding;
    /** Binding kept for the lifetime of the open editor. */
    private final StringBinding countBinding;
    /** Number of matching or collected entries. */
    private final Label count;
    /** Clear action or flag selected by the caller. */
    private final Button clear;
    /** Last state retained by the example for comparison or restore. */
    private String saved;
    /** Prevents releasing the same view resources twice. */
    private boolean released;

    /**
     * Creates the workspace editor with identifier used to look up this entry, document state supplied for presentation or persistence.
     *
     * @param id identifier used to look up this entry
     * @param document document state supplied for presentation or persistence
     * @param useMvvm whether to construct the editor using the view-model example
     */
    WorkspaceEditor(String id, StoredWorkspace.Document document, boolean useMvvm) {
        title = document.title(); saved = document.text();
        if (useMvvm) {
            mvvm = new MvvmEditor(id); dockable = mvvm.getDockable();
            input = (TextArea) mvvm.getView().getRoot().lookup("#text");
            input.setText(saved); mvvm.checkpoint();
            mvvm.getView().getRoot().lookup("#localTools").setId(id + "LocalTools");
            mvvm.getView().getRoot().lookup("#localStatus").setId(id + "LocalStatus");
            titleBinding = null; countBinding = null; count = null; clear = null;
        } else {
            mvvm = null; input = new TextArea(saved);
            clear = new Button("Clear " + title); clear.setOnAction(event -> input.clear());
            ToolBar local = new ToolBar(clear); local.setId(id + "LocalTools");
            count = new Label(); countBinding = Bindings.createStringBinding(() -> input.getLength() + " characters", input.textProperty());
            count.textProperty().bind(countBinding);
            StatusBar status = new StatusBar(); status.setId(id + "LocalStatus"); status.getLeftItems().add(count);
            BorderPane root = new BorderPane(input); root.setTop(local); root.setBottom(status);
            dockable = new Dockable(new DockableId(id), root);
            titleBinding = Bindings.createStringBinding(() -> title + (input.getText().equals(saved) ? "" : " *"), input.textProperty());
            dockable.titleProperty().bind(titleBinding);
        }
        input.setId(id + "Text"); dockable.setFocusTarget(() -> input);
    }
    /**
     * Captures the editable document for persistence.
     *
     * @return the editable document for persistence
     */
    StoredWorkspace.Document document() { return new StoredWorkspace.Document(title, input.getText()); }
    /** Captures the editor state used to detect unsaved changes. */
    void checkpoint() {
        saved = input.getText();
        if (mvvm != null) mvvm.checkpoint(); else titleBinding.invalidate();
    }
    /** {@inheritDoc} */
    @Override public void close() {
        if (released) return; released = true;
        if (mvvm != null) mvvm.close();
        else {
            dockable.titleProperty().unbind(); titleBinding.dispose();
            count.textProperty().unbind(); countBinding.dispose(); clear.setOnAction(null);
        }
    }
}
