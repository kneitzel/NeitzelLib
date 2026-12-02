package de.neitzel.fx.example.preview;

import static org.junit.jupiter.api.Assertions.*;

import de.neitzel.fx.example.view.DeskController;
import de.neitzel.fx.example.view.VisitRow;
import de.neitzel.fx.view.ViewLoader;
import de.neitzel.fx.view.ViewModelContext;

import javafx.application.Platform;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.concurrent.*;

/** Exercises the Person Desk preview providers against the example's FXML and dependency lifecycle. */
class PreviewProvidersTest {

    /** Creates a test instance for the designer preview providers. */
    PreviewProvidersTest() {
    }

    /**
     * Starts the JavaFX toolkit before exercising the fixture.
     *
     * @throws Exception if the underlying operation fails
     */
    @BeforeAll
    static void startToolkit() throws Exception {
        var ready = new CountDownLatch(1);
        try {
            Platform.startup(ready::countDown);
        } catch (IllegalStateException alreadyRunning) {
            ready.countDown();
        }
        assertTrue(ready.await(10, TimeUnit.SECONDS));
    }

    /**
     * Dispatches work to the JavaFX application thread.
     *
     * @param action operation to execute when the caller is ready
     * @throws Exception if the underlying operation fails
     */
    private static void onFx(Runnable action) throws Exception {
        var result = new CompletableFuture<Void>();
        Platform.runLater(
                () -> {
                    try {
                        action.run();
                        result.complete(null);
                    } catch (Throwable e) {
                        result.completeExceptionally(e);
                    }
                });
        result.get(20, TimeUnit.SECONDS);
    }

    /**
     * Checks that desk samples are fresh and load the real desk.
     *
     * @throws Exception if the underlying operation fails
     */
    @Test
    void deskSamplesAreFreshAndLoadTheRealDesk() throws Exception {
        onFx(
                () -> {
                    var provider = new DeskPreviewProvider();
                    var first = provider.open("desk");
                    var second = provider.open("desk");
                    assertNotSame(first.model(), second.model());
                    assertNotSame(first.model().getHome(), second.model().getHome());
                    assertNotSame(first.context(), second.context());
                    try (var models = new ViewModelContext()) {
                        var view = ViewLoader.loadWithDependencies(
                                DeskController.class.getResource("Desk.fxml"),
                                first.model(), first.context(), models);
                        assertNotNull(view.getRoot().lookup("#nameField"));
                    }
                    assertEquals("Ada Lovelace", first.model().getName());
                    assertTrue(first.ready().toCompletableFuture().isDone());
                    assertThrows(IllegalArgumentException.class, () -> provider.open("unknown"));
                });
    }

    /**
     * Checks that component samples and independent row action have required state.
     *
     * @throws Exception if the underlying operation fails
     */
    @Test
    void componentSamplesAndIndependentRowActionHaveRequiredState() throws Exception {
        onFx(
                () -> {
                    var addresses = new AddressPreviewProvider();
                    var home = addresses.open("address");
                    assertNotNull(home.model().getNote());
                    var visit = addresses.open("visit");
                    assertNotNull(visit.model().getVisitedOn());
                    var row = addresses.open("row");
                    try (var models = new ViewModelContext()) {
                        var view = ViewLoader.loadComponentWithDependencies(
                                VisitRow.class, row.model(), row.context(), models);
                        assertDoesNotThrow(((VisitRow) view.getRoot())::remove);
                    }
                    var note = new NotePreviewProvider().open("note");
                    assertEquals("Kept at home", note.model().getText());
                    assertThrows(IllegalArgumentException.class, () -> addresses.open("desk"));
                    assertThrows(
                            IllegalArgumentException.class,
                            () -> new NotePreviewProvider().open("desk"));
                });
    }
}
