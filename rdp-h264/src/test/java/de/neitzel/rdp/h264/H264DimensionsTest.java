package de.neitzel.rdp.h264;

import de.neitzel.rdp.Avc420Decoder;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Exercises the scalar storage checks with the decoder's actual picture budget. */
final class H264DimensionsTest {

    /** Creates the test suite. */
    H264DimensionsTest() {
    }

    /** Checks an exact picture and reference budget and a reference-only excess. */
    @Tag("AVC-04")
    @Test
    void distinguishesThePictureAndReferenceLimits() {
        int pictureLimit = Avc420Decoder.Picture.MAX_PIXELS;
        assertTrue(H264Dimensions.fitsBudget(4096, 4096, 0, pictureLimit));
        assertTrue(H264Dimensions.fitsBudget(4096, 4096, 4, pictureLimit));
        assertFalse(H264Dimensions.fitsBudget(4096, 4096, 5, pictureLimit));
        assertFalse(H264Dimensions.fitsBudget(4112, 4096, 1, pictureLimit));
    }

    /** Rejects out-of-domain dimensions and reference counts. */
    @Tag("AVC-04")
    @Test
    void rejectsUnalignedOrNonpositiveDimensions() {
        int pictureLimit = Avc420Decoder.Picture.MAX_PIXELS;
        assertFalse(H264Dimensions.fitsBudget(0, 16, 1, pictureLimit));
        assertFalse(H264Dimensions.fitsBudget(16, 17, 1, pictureLimit));
        assertFalse(H264Dimensions.fitsBudget(16, 16, -1, pictureLimit));
    }
}
