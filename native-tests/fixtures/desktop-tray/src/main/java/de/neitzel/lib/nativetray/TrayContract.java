package de.neitzel.lib.nativetray;

import de.neitzel.fx.tray.TraySupport;
import java.awt.EventQueue;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;
import javafx.util.Duration;

/** Runs the public tray integration against the platform's default AWT backend. */
public final class TrayContract {
    /** Prevents construction of the launcher. */
    private TrayContract() {}

    /**
     * Starts the desktop qualification in its own application process.
     * @param args one mode: headless, unavailable, tray or mac-quit
     */
    public static void main(String[] args) {
        Application.launch(TrayApp.class, args);
    }

    /** Hosts a real stage and an explicit fallback quit button. */
    public static final class TrayApp extends Application {
        /** The application's only window. */
        private Stage stage;
        /** Owns the tray integration shared with the fallback button. */
        private TraySupport tray;
        /** Counts quit requests seen by the application guard. */
        private int quitRequests;
        /** Marks the first close-to-tray transition after installation. */
        private boolean hiddenToTray;
        /** Bounds the wait for external actions. */
        private PauseTransition deadline;
        /** Selected invocation mode. */
        private String mode;

        /** Creates the application for JavaFX. */
        public TrayApp() {}

        /**
         * Shows the window and starts one tray contract.
         * @param primaryStage main window to attach
         */
        @Override public void start(Stage primaryStage) {
            mode = getParameters().getRaw().getFirst();
            stage = primaryStage;
            stage.setTitle("NeitzelLib Tray Qualification");
            var quitButton = new Button("Quit");
            quitButton.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
            quitButton.setOnAction(event -> tray.requestQuit());
            stage.setScene(new Scene(new StackPane(quitButton), 280, 100));
            stage.show();

            var icon = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) icon.setRGB(x, y, 0xff27a56d);
            }
            tray = TraySupport.attach(stage, icon, "NeitzelLib Tray Qualification", this::mayQuit, this::finish);
            deadline = new PauseTransition(Duration.seconds(25));
            deadline.setOnFinished(event -> fail("Timed out in mode " + mode));
            deadline.play();

            switch (mode) {
                case "headless", "unavailable" -> EventQueue.invokeLater(() -> Platform.runLater(this::checkFallback));
                case "tray" -> {
                    stage.showingProperty().addListener((observable, previous, showing) -> {
                        if (hiddenToTray && showing) System.out.println("Tray opened");
                    });
                    tray.availableProperty().addListener((observable, previous, available) -> {
                        if (available) hideToTray();
                    });
                    if (tray.isAvailable()) hideToTray();
                }
                case "mac-quit" -> EventQueue.invokeLater(() -> Platform.runLater(() -> {
                    Platform.setImplicitExit(false);
                    stage.hide();
                    System.out.println("Mac Quit ready");
                }));
                default -> fail("Unknown mode " + mode);
            }
        }

        /** Waits for the regular fallback backend and verifies close and explicit quit policy. */
        private void checkFallback() {
            if (GraphicsEnvironment.isHeadless() != mode.equals("headless")) fail("Unexpected AWT headless mode");
            if (tray.isAvailable()) fail("A tray was installed in the fallback scenario");
            stage.fireEvent(new WindowEvent(stage, WindowEvent.WINDOW_CLOSE_REQUEST));
            if (!stage.isShowing() || quitRequests != 0) fail("Closing lost the only window");
            tray.requestQuit();
            if (!stage.isShowing() || quitRequests != 1) fail("Cancelled quit lost the window");
            tray.requestQuit();
        }

        /** Verifies that an available tray receives the primary window when it is closed. */
        private void hideToTray() {
            if (hiddenToTray) return;
            if (Platform.isImplicitExit()) fail("Tray became available before disabling implicit exit");
            stage.fireEvent(new WindowEvent(stage, WindowEvent.WINDOW_CLOSE_REQUEST));
            if (stage.isShowing()) fail("Close-to-tray did not hide the window");
            hiddenToTray = true;
            System.out.println("Tray ready");
        }

        /**
         * Verifies that an explicit or native quit restores the window before querying the guard.
         * @return whether the second and final request may proceed
         */
        private boolean mayQuit() {
            if (!Platform.isFxApplicationThread() || !stage.isShowing()) fail("Quit did not restore the FX window");
            quitRequests++;
            if (quitRequests == 1) System.out.println("Quit cancelled");
            return quitRequests == 2;
        }

        /** Verifies that accepted quit removed the tray registration and exits. */
        private void finish() {
            if (quitRequests != 2 || tray.isAvailable()) fail("Accepted quit did not release tray support");
            deadline.stop();
            System.out.println("Desktop tray " + mode + " passed");
            Platform.exit();
        }

        /** Closes the fixture through the ordinary JavaFX application lifecycle. */
        @Override public void stop() {
            if (tray != null) tray.close();
        }

        /**
         * Terminates this standalone verifier with a failing outcome.
         * @param message condition that failed
         */
        private static void fail(String message) {
            System.err.println(message);
            System.exit(1);
        }
    }
}
