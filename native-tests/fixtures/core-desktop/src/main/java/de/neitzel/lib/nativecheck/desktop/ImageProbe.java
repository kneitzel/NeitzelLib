package de.neitzel.lib.nativecheck.desktop;

import de.neitzel.core.image.ImageScaler;
import java.awt.Color;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Checks the real ImageIO decoder and encoder used by core's scaling API. */
public final class ImageProbe {

    /** This application runs through its entry point. */
    private ImageProbe() {
    }

    /**
     * Checks scaling, transparent padding, RGB compositing and an unsupported image input.
     * @param args paths of a valid red PNG and bytes without a decoder
     * @throws IOException if a test file or produced PNG cannot be read
     */
    public static void main(String[] args) throws IOException {
        Path input = Path.of(args[0]);
        try (var scaled = ImageScaler.scaledImage(Files.readAllBytes(input), 4, 4, true)) {
            if (scaled == null) throw new AssertionError("PNG decoder or encoder did not produce output");
            var output = ImageIO.read(scaled);
            if (output.getWidth() != 4 || output.getHeight() != 4 || output.getRGB(2, 1) != Color.RED.getRGB()
                    || output.getRGB(2, 0) != 0) {
                throw new AssertionError("Scaled PNG dimensions, red pixel or transparent padding differ");
            }
        }
        var original = ImageIO.read(input.toFile());
        var fitted = ImageScaler.fitOpaque(original, 2, 2, Color.WHITE);
        if (fitted.getWidth() != 2 || fitted.getHeight() != 1 || fitted.getColorModel().hasAlpha()
                || fitted.getRGB(0, 0) != Color.WHITE.getRGB() || fitted.getRGB(1, 0) != Color.RED.getRGB()) {
            throw new AssertionError("Fitted RGB image does not match the source");
        }
        if (ImageScaler.scaledImage(Files.readAllBytes(Path.of(args[1])), 4, 4, true) != null) {
            throw new AssertionError("Unsupported bytes unexpectedly selected a decoder");
        }
        System.out.println("PASS PNG decoder, encoding, transparent padding, RGB fit and unsupported bytes");
    }
}
