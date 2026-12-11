package de.neitzel.fx.example.rdp;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import de.neitzel.fx.test.FxFixture;
import de.neitzel.fx.test.FxTest;
import de.neitzel.rdp.RdpEvent;
import de.neitzel.rdp.RdpSession;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.prefs.Preferences;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;

/** Checks the example's visible form and session lifecycle without starting a network connection. */
@FxTest
final class RdpExampleTest {

    /** Creates the test suite. */
    RdpExampleTest() {
    }

    /**
     * Validates missing input, simulates activation and checks session shutdown via the form.
     *
     * @param fx JavaFX fixture
     * @throws Exception if a fixture action fails
     */
    @Test
    void validatesTheFormAndDisconnectsAStartedSession(FxFixture fx) throws Exception {
        var session = mock(RdpSession.class);
        var pins = mock(Preferences.class);
        var events = new AtomicReference<Consumer<RdpEvent>>();
        var scene = fx.call(() -> {
            var example = new RdpExample(new CertificatePins(pins), (options, display, observer) -> {
                assertEquals(3389, options.port());
                assertEquals(RdpExample.Display.CLASSIC, display);
                events.set(observer);
                return session;
            });
            var stage = new Stage();
            example.start(stage);
            assertTrue(stage.isShowing());
            var form = stage.getScene();
            button(form, "Connect").fire();
            assertEquals("Enter the Windows account password.", status(form));
            assertNull(events.get());
            ((TextField) form.lookup("#rdp-password")).setText("fixture");
            ((TextField) form.lookup("#rdp-address")).setText("127.0.0.1");
            ((TextField) form.lookup("#rdp-user")).setText("test");
            var port = (TextField) form.lookup("#rdp-port");
            port.setText("invalid");
            button(form, "Connect").fire();
            assertEquals("Enter valid TCP ports.", status(form));
            assertNull(events.get());
            port.setText("3389");
            button(form, "Connect").fire();
            assertEquals("Connecting to Windows…", status(form));
            assertTrue(button(form, "Connect").isDisabled());
            assertEquals("", ((TextField) form.lookup("#rdp-password")).getText());
            return form;
        });

        events.get().accept(new RdpEvent.Activated(new RdpEvent.Desktop(8, 6), false));
        fx.await("active desktop", () -> status(scene).equals("Connected · 8 × 6"));
        fx.run(() -> {
            button(scene, "Disconnect").fire();
            assertEquals("Disconnected.", status(scene));
            assertFalse(button(scene, "Connect").isDisabled());
        });
        verify(session).close();
        verifyNoInteractions(pins);
    }

    /**
     * Reads visible connection feedback.
     *
     * @param scene example scene
     * @return displayed status message
     */
    private static String status(Scene scene) {
        return ((Label) scene.lookup("#rdp-status")).getText();
    }

    /**
     * Finds an action by its visible caption.
     *
     * @param scene example scene
     * @param caption button text
     * @return matching button
     */
    private static Button button(Scene scene, String caption) {
        return scene.getRoot().lookupAll(".button").stream().filter(Button.class::isInstance)
                .map(Button.class::cast).filter(button -> caption.equals(button.getText())).findFirst().orElseThrow();
    }
}
