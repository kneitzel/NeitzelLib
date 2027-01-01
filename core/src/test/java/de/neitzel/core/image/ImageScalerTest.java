package de.neitzel.core.image;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.awt.Color;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Exercises image scaler through its observable behavior and failure cases. */
class ImageScalerTest {

    /** Creates the ImageScalerTest fixture. */
    ImageScalerTest() {}

    /** Missing and empty image data produce neither encoded bytes nor a stream. */
    @Test
    void rejectsMissingImageData() {
        for (byte[] bytes : new byte[][]{null, {}}) {
            assertNull(ImageScaler.createScaledImage(bytes, 10, 10, false));
            assertNull(ImageScaler.scaledImage(bytes, 10, 10, false));
        }
    }

    /** Verifies that the implementation fits without upscaling and composites transparency. */
    @Tag("CORE-04")
    @Test void fitsWithoutUpscalingAndCompositesTransparency() {
        BufferedImage source = new BufferedImage(128,64,BufferedImage.TYPE_INT_ARGB);
        BufferedImage result = ImageScaler.fitOpaque(source,64,64,Color.BLUE);
        assertEquals(64,result.getWidth());
        assertEquals(32,result.getHeight());
        assertEquals(Color.BLUE.getRGB(),result.getRGB(0,0));
        assertEquals(0,source.getRGB(0,0));
        BufferedImage tiny = new BufferedImage(1,1,BufferedImage.TYPE_INT_ARGB);
        tiny.setRGB(0,0,0x80ff0000);
        result = ImageScaler.fitOpaque(tiny,64,64,Color.BLUE);
        assertEquals(1,result.getWidth());
        Color mixed = new Color(result.getRGB(0,0));
        assertEquals(128,mixed.getRed(),1);
        assertEquals(127,mixed.getBlue(),1);
        BufferedImage narrow = ImageScaler.fitOpaque(new BufferedImage(1,1000,BufferedImage.TYPE_INT_ARGB),64,64,Color.BLACK);
        assertEquals(1,narrow.getWidth()); assertEquals(64,narrow.getHeight());
        assertThrows(IllegalArgumentException.class, () -> ImageScaler.fitOpaque(tiny,0,64,Color.BLACK));
    }
    /** Keeps one opaque pixel across the short axis for tall and wide images, centered when padded.
     * @throws IOException if the PNG cannot be decoded
     */
    @Test
    void scalesSlenderLegacyImages() throws IOException {
        for (boolean tall : new boolean[]{true, false}) {
            var image = new BufferedImage(tall ? 1 : 1000, tall ? 1000 : 1,
                    BufferedImage.TYPE_INT_ARGB);
            for (int i = 0; i < 1000; i++) image.setRGB(tall ? 0 : i, tall ? i : 0, 0xffffffff);
            for (boolean padded : new boolean[]{true, false}) {
                byte[] bytes = ImageScaler.createScaledImage(image, 64, 64, padded);
                var result = ImageIO.read(new ByteArrayInputStream(bytes));
                assertEquals(padded || !tall ? 64 : 1, result.getWidth());
                assertEquals(padded || tall ? 64 : 1, result.getHeight());
                assertEquals(0xffffffff, result.getRGB(tall && padded ? 31 : 0, !tall && padded ? 31 : 0));
                if (padded) assertEquals(0, result.getRGB(0, 0));
            }
        }
    }

}
