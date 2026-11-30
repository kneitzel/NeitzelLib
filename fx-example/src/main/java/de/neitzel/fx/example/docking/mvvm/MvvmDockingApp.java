package de.neitzel.fx.example.docking.mvvm;

import javafx.application.Application;
import javafx.stage.Stage;

/** Visible example of optional MVVM content hosted by the plain docking API. */
public final class MvvmDockingApp extends Application {

    /** Creates an instance of {@code MvvmDockingApp}. */
    public MvvmDockingApp() {}

    /** Example workspace whose UI and lifecycle are owned by the application. */
    private MvvmDockingWorkspace workspace;

    /** {@inheritDoc} */
    @Override public void start(Stage stage) {
        workspace = new MvvmDockingWorkspace(stage);
        stage.setTitle("NeitzelLib — MVVM editor and local/global bars");
        stage.show();
    }

    /** {@inheritDoc} */
    @Override public void stop() {
        if (workspace != null) workspace.close();
    }
}
