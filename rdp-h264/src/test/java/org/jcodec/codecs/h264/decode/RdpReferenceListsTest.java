package org.jcodec.codecs.h264.decode;

import org.jcodec.codecs.h264.io.model.Frame;
import org.jcodec.codecs.h264.io.model.PictureParameterSet;
import org.jcodec.codecs.h264.io.model.SliceHeader;
import org.jcodec.codecs.h264.io.model.SliceType;
import org.jcodec.common.IntObjectMap;
import org.jcodec.common.model.ColorSpace;
import org.jcodec.common.model.Picture;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Exercising the explicit long-term references used by the Windows encoder. */
class RdpReferenceListsTest {

    /** Creates a test instance for H.264 reference list reordering. */
    RdpReferenceListsTest() {
    }

    /** Explicit references select a long-term picture ahead of newer short-term pictures. */
    @Test
    void insertsLongTermAndWrapsShortTermReferences() {
        var header = new SliceHeader();
        header.sliceType = SliceType.P;
        header.pps = new PictureParameterSet();
        header.numRefIdxActiveOverrideFlag = true;
        header.numRefIdxActiveMinus1 = new int[] {2, 0};
        header.frameNum = 1;
        header.refPicReordering = new int[][][] {{{2, 0}, {0, 1}}, null};
        var shorts = new Frame[16];
        shorts[0] = frame(0);
        shorts[15] = frame(15);
        var longs = new IntObjectMap<Frame>();
        longs.put(0, frame(12));

        assertArrayEquals(new Frame[] {longs.get(0), shorts[15], shorts[0]},
                RdpReferenceLists.build(header, shorts, longs, 1)[0]);
        longs.clear();
        assertThrows(IllegalArgumentException.class, () -> RdpReferenceLists.build(header, shorts, longs, 1));
    }

    /**
     * Creates a reference picture with the requested frame number.
     * @param frameNumber identifier for the reference fixture
     * @return one distinguishable reference picture
     */
    private static Frame frame(int frameNumber) {
        var samples = Picture.create(16, 16, ColorSpace.YUV420);
        return new Frame(16, 16, samples.getData(), ColorSpace.YUV420, null, frameNumber, SliceType.P,
                null, null, frameNumber);
    }
}
