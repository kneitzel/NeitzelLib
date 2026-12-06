package de.neitzel.lib.nativehtml;

import de.neitzel.fx.control.HtmlViewer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import javax.imageio.ImageIO;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.paint.Color;
import javafx.stage.Stage;

/** Verifies the packaged ImageIO provider and the visible output of the public saved-page viewer. */
public final class HtmlViewerContract {

    /** Prevents construction of this executable entry point. */
    private HtmlViewerContract() {}

    /**
     * Decodes the WebP test image and checks the same embedded color in a locally saved HTML page.
     *
     * @param args no arguments to check the viewer, or {@code imageio} to qualify the provider in isolation
     * @throws Exception if a fixture cannot be read, the window cannot start or an assertion fails
     */
    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("imageio")) {
            checkImageIo();
            System.out.println("WebP provider passed");
            return;
        }
        if (args.length != 0) throw new IllegalArgumentException("Expected no arguments or imageio");
        checkViewer();
        System.out.println("Saved HTML and WebP passed");
    }

    /**
     * Discovers a registered WebP reader and reads a known lossless image.
     *
     * @throws IOException if the packaged bitmap cannot be read
     */
    private static void checkImageIo() throws IOException {
        var readers = ImageIO.getImageReadersByFormatName("webp");
        require(readers.hasNext(), "ImageIO finds a WebP provider");
        var reader = readers.next();
        try (var source = HtmlViewerContract.class.getResourceAsStream("red.webp");
             var input = ImageIO.createImageInputStream(Objects.requireNonNull(source, "Missing red.webp"))) {
            require(reader.getOriginatingProvider().getClass().getName()
                    .equals("com.twelvemonkeys.imageio.plugins.webp.WebPImageReaderSpi"),
                    "ImageIO selects the packaged TwelveMonkeys provider");
            require(input != null, "ImageIO opens the WebP sample");
            reader.setInput(input, true, true);
            var image = reader.read(0);
            require(image != null && image.getWidth() == 40 && image.getHeight() == 40, "WebP dimensions are 40 × 40");
            require(image.getRGB(20, 20) == 0xffff0000, "WebP decodes a red center pixel");
        } finally {
            reader.dispose();
        }
    }

    /**
     * Loads a fresh saved file and observes its actual rendering in a visible WebView.
     *
     * @throws Exception if loading stops or no red pixel is rendered before the deadline
     */
    private static void checkViewer() throws Exception {
        Path saved = Path.of("saved-page.html");
        try (var source = HtmlViewerContract.class.getResourceAsStream("saved-page.html")) {
            Files.copy(Objects.requireNonNull(source, "Missing saved-page.html"), saved);
        }
        var started = new CountDownLatch(1);
        Platform.startup(started::countDown);
        try {
            require(started.await(10, TimeUnit.SECONDS), "JavaFX starts before the deadline");
            try (var visible = fx(() -> {
                var stage = new Stage();
                var htmlViewer = new HtmlViewer();
                htmlViewer.setMediaButtonVisible(false);
                stage.setTitle("Saved HTML qualification");
                stage.setScene(new Scene(htmlViewer, 240, 160));
                stage.show();
                return new VisibleViewer(stage, htmlViewer);
            })) {
                fx(() -> {
                    visible.viewer().load(saved);
                    return null;
                });
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
                while (System.nanoTime() < deadline) {
                    if (fx(() -> showsSavedImage(visible.viewer()))) return;
                    Thread.sleep(25);
                }
                throw new AssertionError("Saved page did not render its embedded red image");
            }
        } finally {
            Platform.exit();
        }
    }

    /**
     * Observes a rendered pixel from the public viewer surface.
     *
     * @param viewer visible control loading the saved document
     * @return whether the document displays the expected image
     */
    private static boolean showsSavedImage(HtmlViewer viewer) {
        if (viewer.getError() != null) throw new AssertionError("Saved HTML could not be displayed", viewer.getError());
        if (viewer.isLoading()) return false;
        Color pixel = viewer.snapshot(null, null).getPixelReader().getColor(20, 20);
        return pixel.getRed() > 0.9 && pixel.getGreen() < 0.1 && pixel.getBlue() < 0.1;
    }

    /**
     * Runs a bounded observation on the JavaFX application thread.
     *
     * @param operation action to run on the application thread
     * @param <T> result type of the operation
     * @return result from the application thread
     * @throws InterruptedException if the caller is interrupted while waiting
     * @throws ExecutionException if the operation fails
     * @throws TimeoutException if the operation exceeds the deadline
     */
    private static <T> T fx(Supplier<T> operation)
            throws InterruptedException, ExecutionException, TimeoutException {
        var task = new FutureTask<>(operation::get);
        Platform.runLater(task);
        return task.get(10, TimeUnit.SECONDS);
    }

    /**
     * Aborts the packaged check with the failed behavior.
     *
     * @param condition observation that must hold
     * @param behavior expected result used in the diagnostic
     */
    private static void require(boolean condition, String behavior) {
        if (!condition) throw new AssertionError(behavior);
    }

    /**
     * Keeps the control and its window available for explicit FX-thread cleanup.
     * @param stage the visible fixture window
     * @param viewer the saved HTML viewer
     */
    private record VisibleViewer(Stage stage, HtmlViewer viewer) implements AutoCloseable {
        /**
         * Disposes of the viewer and closes its window on the FX thread.
         * @throws IllegalStateException if the FX operation cannot finish
         */
        @Override public void close() {
            try {
                fx(() -> {
                    try {
                        viewer.close();
                    } finally {
                        stage.close();
                    }
                    return null;
                });
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while closing the viewer", interrupted);
            } catch (ExecutionException | TimeoutException failure) {
                throw new IllegalStateException("Could not close the viewer", failure);
            }
        }
    }
}
