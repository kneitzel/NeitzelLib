package de.neitzel.fx.view;

import lombok.Getter;
import lombok.Setter;

/** Connects an FXML button or menu item to a command supplied by its ViewModel. */
@Getter
@Setter
public final class CommandBinding {

    /** Creates an instance of {@code CommandBinding}. */
    public CommandBinding() {}

    /**
     * The target control's {@code fx:id}.
     * @return target control identifier or node used by the binding
     * @param control target control identifier or node used by the binding
     */
    private String control;

    /**
     * The simple bean property name of the command on the ViewModel.
     * @return location or hierarchy used to identify the target
     * @param path location or hierarchy used to identify the target
     */
    private String path;
}
