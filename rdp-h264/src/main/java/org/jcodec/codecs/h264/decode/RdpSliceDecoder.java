package org.jcodec.codecs.h264.decode;

import org.jcodec.codecs.h264.H264Const;
import org.jcodec.codecs.h264.decode.aso.MapManager;
import org.jcodec.codecs.h264.decode.aso.Mapper;
import org.jcodec.codecs.h264.io.model.Frame;
import org.jcodec.codecs.h264.io.model.MBType;
import org.jcodec.codecs.h264.io.model.SliceHeader;
import org.jcodec.codecs.h264.io.model.SliceType;
import org.jcodec.common.IntObjectMap;
import org.jcodec.common.model.Picture;

import static org.jcodec.codecs.h264.H264Const.PartPred.L0;
import static org.jcodec.codecs.h264.io.model.MBType.P_8x8ref0;

/**
 * Coordinates JCodec macroblock decoders for constrained or reordered slices.
 * Adapted from JCodec 0.2.5 SliceDecoder under the bundled BSD license.
 */
final class RdpSliceDecoder {
    /** Utility class. */
    private RdpSliceDecoder() {}

    /**
     * Decodes the slice's macroblocks into the target frame and records deblocking information.
     * @param reader entropy-decoded macroblocks in slice order
     * @param shortRefs short-term reference pictures
     * @param longRefs long-term reference pictures
     * @param deblock picture-wide deblocking and motion-vector metadata
     * @param target destination frame
     */
    static void decode(SliceReader reader, Frame[] shortRefs, IntObjectMap<Frame> longRefs,
                       DeblockerInput deblock, Frame target) {
        SliceHeader header = reader.getSliceHeader();
        var mapper = new MapManager(header.sps, header.pps).getMapper(header);
        Mapper intra = header.pps.constrainedIntraPredFlag
                ? new IntraMapper(mapper, deblock.mbTypes, header.sps.picWidthInMbsMinus1 + 1) : mapper;
        var state = new DecoderState(header);
        int poc = target.getPOC();
        var intra16 = new MBlockDecoderIntra16x16(intra, header, deblock, poc, state);
        var intraNxN = new MBlockDecoderIntraNxN(intra, header, deblock, poc, state);
        var inter = new MBlockDecoderInter(mapper, header, deblock, poc, state);
        var direct = new MBlockDecoderBDirect(mapper, header, deblock, poc, state);
        var sub = new MBlockDecoderInter8x8(mapper, direct, header, deblock, poc, state);
        var skip = new MBlockSkipDecoder(mapper, direct, header, deblock, poc, state);
        var pcm = new MBlockDecoderIPCM(mapper, state);
        var references = RdpReferenceLists.build(header, shortRefs, longRefs, target.getPOC());
        var block = new MBlock(header.sps.chromaFormatIdc);
        var samples = Picture.create(16, 16, header.sps.chromaFormatIdc);
        while (reader.readMacroblock(block)) {
            if (block.skipped) {
                skip.decodeSkip(block, references, samples, header.sliceType);
            } else if (block.curMbType.isIntra()) {
                if (block.curMbType == MBType.I_NxN) {
                    intraNxN.decode(block, samples);
                } else if (block.curMbType == MBType.I_16x16) {
                    intra16.decode(block, samples);
                } else {
                    pcm.decode(block, samples);
                }
            } else if (header.sliceType == SliceType.P) {
                if (block.curMbType == MBType.P_16x16) {
                    inter.decode16x16(block, samples, references, L0);
                } else if (block.curMbType == MBType.P_16x8) {
                    inter.decode16x8(block, samples, references, L0, L0);
                } else if (block.curMbType == MBType.P_8x16) {
                    inter.decode8x16(block, samples, references, L0, L0);
                } else {
                    sub.decode(block, references, samples, SliceType.P, block.curMbType == P_8x8ref0);
                }
            } else {
                if (block.curMbType == MBType.B_Direct_16x16) {
                    direct.decode(block, samples, references);
                } else if (block.mbType <= 3) {
                    inter.decode16x16(block, samples, references, H264Const.bPredModes[block.mbType][0]);
                } else if (block.mbType == 22) {
                    sub.decode(block, references, samples, SliceType.B, false);
                } else if ((block.mbType & 1) == 0) {
                    inter.decode16x8(block, samples, references, H264Const.bPredModes[block.mbType][0],
                            H264Const.bPredModes[block.mbType][1]);
                } else {
                    inter.decode8x16(block, samples, references, H264Const.bPredModes[block.mbType][0],
                            H264Const.bPredModes[block.mbType][1]);
                }
            }
            int address = mapper.getAddress(block.mbIdx);
            int x = mapper.getMbX(block.mbIdx);
            int y = mapper.getMbY(block.mbIdx);
            copyBlock(samples, target, x, y);
            deblock.shs[address] = header;
            deblock.refsUsed[address] = references;
            deblock.mbTypes[address] = block.curMbType;
            for (int i = 0; i < 16; i++) {
                deblock.nCoeff[4 * y + H264Const.MB_BLK_OFF_TOP[i]][4 * x + H264Const.MB_BLK_OFF_LEFT[i]] =
                        block.nCoeff[i];
            }
            samples.fill(0);
            block.clear();
        }
    }

    /**
     * Copies the decoded macroblock's planes to its destination in the picture.
     * @param source decoded macroblock
     * @param target coded output frame
     * @param x destination macroblock column
     * @param y destination macroblock row
     */
    private static void copyBlock(Picture source, Frame target, int x, int y) {
        for (int plane = 0; plane < 3; plane++) {
            int side = source.getPlaneWidth(plane);
            int stride = target.getPlaneWidth(plane);
            int destination = y * side * stride + x * side;
            for (int row = 0; row < side; row++) {
                System.arraycopy(source.getPlaneData(plane), row * side,
                        target.getPlaneData(plane), destination + row * stride, side);
            }
        }
    }

    /**
     * Filters neighbor availability through the slice mapper and the recorded macroblock types.
     * @param source mapper with normal geometric and slice availability
     * @param types decoded block types in raster order
     * @param width coded width in macroblocks
     */
    private record IntraMapper(Mapper source, MBType[] types, int width) implements Mapper {
        /** {@inheritDoc} */
        @Override public boolean leftAvailable(int index) {
            return source.leftAvailable(index) && RdpSliceReader.isIntra(types[getAddress(index) - 1]);
        }
        /** {@inheritDoc} */
        @Override public boolean topAvailable(int index) {
            return source.topAvailable(index) && RdpSliceReader.isIntra(types[getAddress(index) - width]);
        }
        /** {@inheritDoc} */
        @Override public boolean topLeftAvailable(int index) {
            return source.topLeftAvailable(index) && RdpSliceReader.isIntra(types[getAddress(index) - width - 1]);
        }
        /** {@inheritDoc} */
        @Override public boolean topRightAvailable(int index) {
            return source.topRightAvailable(index) && RdpSliceReader.isIntra(types[getAddress(index) - width + 1]);
        }
        /** {@inheritDoc} */
        @Override public int getAddress(int index) { return source.getAddress(index); }
        /** {@inheritDoc} */
        @Override public int getMbX(int index) { return source.getMbX(index); }
        /** {@inheritDoc} */
        @Override public int getMbY(int index) { return source.getMbY(index); }
    }
}
