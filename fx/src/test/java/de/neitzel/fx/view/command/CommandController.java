package de.neitzel.fx.view.command;

import de.neitzel.fx.view.Command;
import de.neitzel.fx.view.ViewModel;
import de.neitzel.fx.view.ViewModelClass;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import lombok.Getter;


/** Supplies the command controller fixture for {@code CommandController}. */
@ViewModelClass(CommandController.Model.class)
public final class CommandController {

    /** Creates the CommandController fixture. */
    public CommandController() {}

    /** Supplies the subject fixture for {@code CommandController}. */
    public static final class Subject {

        /** Creates the Subject fixture. */
        public Subject() {}
    }

    /** Supplies the model fixture for {@code CommandController}. */
    @Getter
    public static final class Model extends ViewModel {
        /** Whether to activate this behavior. */
        private final BooleanProperty enabled = new SimpleBooleanProperty();
        /** Invocations recorded by the test controller. */
        private int calls;
        /** Clear action or flag selected by the caller. */
        private final Command clear = new Command(enabled, () -> calls++);

        /**
         * Initializes the model fixture for {@code CommandController}.
         *
         * @param bean object exposing the named model property
         */
        public Model(Subject bean) {
            super(bean);
        }
    }
}
