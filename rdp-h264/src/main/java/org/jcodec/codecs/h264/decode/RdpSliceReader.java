package org.jcodec.codecs.h264.decode;

import org.jcodec.codecs.common.biari.MDecoder;
import org.jcodec.codecs.h264.decode.aso.Mapper;
import org.jcodec.codecs.h264.io.CABAC;
import org.jcodec.codecs.h264.io.CAVLC;
import org.jcodec.codecs.h264.io.model.MBType;
import org.jcodec.codecs.h264.io.model.NALUnit;
import org.jcodec.codecs.h264.io.model.SliceHeader;
import org.jcodec.common.io.BitReader;

/** Bounds a slice's writes and supplies constrained intra availability to the prediction-mode reader. */
final class RdpSliceReader extends SliceReader {
    /** Whether inter macroblocks are unavailable to intra prediction. */
    private final boolean constrained;
    /** Maximum macroblock count allowed by the next slice address. */
    private int limit;
    /**
     * Creates a slice reader with the selected entropy decoders and picture mapping.
     * @param cabac entropy model for CABAC streams
     * @param cavlc entropy readers for CAVLC streams
     * @param arithmetic CABAC bitstream or null for CAVLC
     * @param bits input slice bits
     * @param mapper macroblock positions and slice boundaries
     * @param header parsed slice header
     * @param nal current NAL header
     */
    RdpSliceReader(CABAC cabac, CAVLC[] cavlc, MDecoder arithmetic, BitReader bits, Mapper mapper,
                           SliceHeader header, NALUnit nal) {
        super(header.pps, cabac, cavlc, arithmetic, bits, mapper, header, nal);
        constrained = header.pps.constrainedIntraPredFlag;
    }

    /**
     * @param leftAvailable whether the left macroblock belongs to this slice
     * @param topAvailable whether the top macroblock belongs to this slice
     * @param left macroblock type to the left, or null for a skipped block
     * @param top macroblock type above, or null for a skipped block
     * @param x prediction block column
     * @param y prediction block row
     * @param macroblockX current macroblock column
     * @return the intra prediction mode signalled for the block
     */
    @Override
    int readPredictionI4x4Block(boolean leftAvailable, boolean topAvailable, MBType left, MBType top,
                               int x, int y, int macroblockX) {
        return super.readPredictionI4x4Block(leftAvailable && (!constrained || isIntra(left)),
                topAvailable && (!constrained || isIntra(top)),
                left, top, x, y, macroblockX);
    }

    /**
     * Sets the exclusive macroblock boundary for the slice.
     * @param address exclusive next slice address or the end of the picture
     */
    void endAt(int address) {
        limit = address - getSliceHeader().firstMbInSlice;
    }

    /** {@inheritDoc} */
    @Override
    public boolean readMacroblock(MBlock block) {
        boolean decoded = super.readMacroblock(block);
        if (decoded && block.mbIdx >= limit) {
            throw new IllegalArgumentException("H.264 slices overlap");
        }
        return decoded;
    }

    /**
     * Tests whether the macroblock type uses intra prediction.
     * @param type parsed macroblock type, or null for a skipped block
     * @return whether the block can supply a constrained intra predictor
     */
    static boolean isIntra(MBType type) {
        return type != null && type.isIntra();
    }
}
