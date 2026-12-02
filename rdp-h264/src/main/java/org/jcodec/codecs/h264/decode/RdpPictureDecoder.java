package org.jcodec.codecs.h264.decode;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.jcodec.codecs.common.biari.MDecoder;
import org.jcodec.codecs.h264.H264Decoder;
import org.jcodec.codecs.h264.H264Utils;
import org.jcodec.codecs.h264.POCManager;
import org.jcodec.codecs.h264.decode.aso.MapManager;
import org.jcodec.codecs.h264.decode.deblock.DeblockingFilter;
import org.jcodec.codecs.h264.io.CABAC;
import org.jcodec.codecs.h264.io.CAVLC;
import org.jcodec.codecs.h264.io.model.Frame;
import org.jcodec.codecs.h264.io.model.NALUnit;
import org.jcodec.codecs.h264.io.model.NALUnitType;
import org.jcodec.codecs.h264.io.model.PictureParameterSet;
import org.jcodec.codecs.h264.io.model.SeqParameterSet;
import org.jcodec.codecs.h264.io.model.SliceHeader;
import org.jcodec.common.IntObjectMap;
import org.jcodec.common.io.BitReader;
import org.jcodec.common.io.NIOUtils;

/**
 * JCodec integration for RDP's ordered pictures, including streams which constrain
 * intra prediction. Its picture and slice setup is adapted from JCodec 0.2.5
 * H264Decoder and FrameReader under the bundled BSD license.
 */
public final class RdpPictureDecoder implements AutoCloseable {
    /** Validated sequence parameters supplied by the adapter. */
    private final IntObjectMap<SeqParameterSet> sequences = new IntObjectMap<>();
    /** Validated picture parameters supplied by the adapter. */
    private final IntObjectMap<PictureParameterSet> parameters = new IntObjectMap<>();
    /** H.264 picture order counter. */
    private final POCManager order = new POCManager();
    /** Short-term pictures indexed by frame number. */
    private Frame[] shorts;
    /** Long-term pictures indexed by reference ID. */
    private final IntObjectMap<Frame> longs = new IntObjectMap<>();
    /** Frame buffers available for reuse after they leave the reference lists. */
    private final ArrayDeque<Frame> reusable = new ArrayDeque<>();
    /** Workers for slices of one coded picture. */
    private ExecutorService workers;

    /** Creates an empty picture history. */
    public RdpPictureDecoder() {}

    /**
     * Adds the adapter's validated parameter sets to this stream's decoder.
     * @param sps escaped sequence parameter payloads without their NAL headers
     * @param pps escaped picture parameter payloads without their NAL headers
     */
    public void parameters(List<ByteBuffer> sps, List<ByteBuffer> pps) {
        for (var bytes : sps) {
            var sequence = SeqParameterSet.read(unescapeCopy(bytes));
            sequences.put(sequence.seqParameterSetId, sequence);
        }
        for (var bytes : pps) {
            var parameter = PictureParameterSet.read(unescapeCopy(bytes));
            parameters.put(parameter.picParameterSetId, parameter);
        }
    }

    /**
     * Copies the NAL payload while removing emulation-prevention bytes.
     * @param bytes escaped NAL payload
     * @return a mutable, unescaped copy
     */
    private static ByteBuffer unescapeCopy(ByteBuffer bytes) {
        var copy = NIOUtils.clone(bytes);
        H264Utils.unescapeNAL(copy);
        return copy;
    }

    /**
     * Decodes the picture, deblocks it and updates the reference history.
     * @param nals writable VCL NAL units belonging to one picture
     * @param buffer output Y, U and V planes
     * @return decoded picture backed by the supplied planes
     */
    public Frame decode(List<ByteBuffer> nals, byte[][] buffer) {
        var slices = nals.stream().map(this::slice)
                .sorted(Comparator.comparingInt(reader -> reader.getSliceHeader().firstMbInSlice)).toList();
        var first = slices.getFirst();
        var header = first.getSliceHeader();
        var nal = first.getNALUnit();
        int maxFrameNum = 1 << (header.sps.log2MaxFrameNumMinus4 + 4);
        if (shorts == null) {
            shorts = new Frame[maxFrameNum];
        }
        var deblock = new DeblockerInput(header.sps);
        for (int i = 0; i < slices.size(); i++) {
            int end = i + 1 == slices.size() ? deblock.shs.length : slices.get(i + 1).getSliceHeader().firstMbInSlice;
            slices.get(i).endAt(end);
        }
        var target = H264Decoder.createFrame(header.sps, buffer, header.frameNum, header.sliceType,
                deblock.mvs, deblock.refsUsed, order.calcPOC(header, nal));
        if (slices.size() == 1) {
            decodeSlice(first, deblock, target);
        } else {
            decodeSlices(slices, deblock, target);
        }
        for (var decoded : deblock.shs) {
            if (decoded == null) {
                throw new IllegalArgumentException("H.264 picture has missing macroblocks");
            }
        }
        new DeblockingFilter(header.sps.picWidthInMbsMinus1 + 1, 8, deblock).deblockFrame(target);
        if (nal.nal_ref_idc != 0) {
            mark(nal.type, header, target);
        }
        return target;
    }

    /**
     * Parses the header and prepares a reader for one slice.
     * @param data writable VCL NAL unit including its header
     * @return slice reader positioned at the macroblock layer
     */
    private RdpSliceReader slice(ByteBuffer data) {
        var nal = NALUnit.read(data);
        H264Utils.unescapeNAL(data);
        var bits = BitReader.createBitReader(data);
        var header = SliceHeaderReader.readPart1(bits);
        var pps = parameters.get(header.picParameterSetId);
        var sps = sequences.get(pps.seqParameterSetId);
        header.pps = pps;
        header.sps = sps;
        SliceHeaderReader.readPart2(header, nal, sps, pps, bits);
        var mapper = new MapManager(sps, pps).getMapper(header);
        var cavlc = new CAVLC[] {new CAVLC(sps, pps, 2, 2), new CAVLC(sps, pps, 1, 1), new CAVLC(sps, pps, 1, 1)};
        var cabac = new CABAC(sps.picWidthInMbsMinus1 + 1);
        MDecoder arithmetic = null;
        if (pps.entropyCodingModeFlag) {
            bits.terminate();
            int[][] models = new int[2][1024];
            cabac.initModels(models, header.sliceType, header.cabacInitIdc, pps.picInitQpMinus26 + 26 + header.sliceQpDelta);
            arithmetic = new MDecoder(data, models);
        }
        return new RdpSliceReader(cabac, cavlc, arithmetic, bits, mapper, header, nal);
    }

    /**
     * Decodes the picture's slices and determines each slice's macroblock range.
     * @param slices slices of one decoded picture
     * @param deblock shared frame metadata written to distinct slice areas
     * @param target shared output picture written to distinct slice areas
     */
    private void decodeSlices(List<RdpSliceReader> slices, DeblockerInput deblock, Frame target) {
        if (workers == null) {
            int threads = Math.clamp(Runtime.getRuntime().availableProcessors(), 1, 8);
            workers = Executors.newFixedThreadPool(threads, Thread.ofPlatform().daemon().factory());
        }
        var tasks = new ArrayList<Future<?>>(slices.size());
        for (var slice : slices) {
            tasks.add(workers.submit(() -> decodeSlice(slice, deblock, target)));
        }
        try {
            for (var task : tasks) {
                task.get();
            }
        } catch (InterruptedException issue) {
            tasks.forEach(task -> task.cancel(true));
            Thread.currentThread().interrupt();
            throw new IllegalStateException("H.264 decoding interrupted", issue);
        } catch (ExecutionException issue) {
            tasks.forEach(task -> task.cancel(true));
            throw new IllegalArgumentException("Invalid H.264 slice", issue.getCause());
        }
    }

    /**
     * Builds the slice's reference lists and decodes its macroblocks into the target frame.
     * @param slice parsed slice and its entropy reader
     * @param deblock picture metadata
     * @param target output picture
     */
    private void decodeSlice(SliceReader slice, DeblockerInput deblock, Frame target) {
        var header = slice.getSliceHeader();
        if (header.pps.constrainedIntraPredFlag || header.refPicReordering[0] != null
                || header.refPicReordering[1] != null) {
            RdpSliceDecoder.decode(slice, shorts, longs, deblock, target);
        } else {
            new SliceDecoder(header.sps, shorts, longs, deblock, target).decodeFromReader(slice);
        }
    }

    /**
     * Updates the decoded picture buffer per H.264 reference marking.
     * @param type reference NAL type
     * @param header reference marking instructions and frame number
     * @param target picture to retain independently of the caller's planes
     */
    private void mark(NALUnitType type, SliceHeader header, Frame target) {
        Frame saved = reusable.isEmpty() ? Frame.createFrame(target) : reusable.removeFirst();
        saved.copyFromFrame(target);
        if (type == NALUnitType.IDR_SLICE) {
            clearReferences();
            if (header.refPicMarkingIDR.isUseForlongTerm()) {
                saveLong(0, saved);
            } else {
                shorts[header.frameNum] = saved;
            }
            return;
        }

        if (header.refPicMarkingNonIDR != null) {
            for (var instruction : header.refPicMarkingNonIDR.getInstructions()) {
                int first = instruction.getArg1();
                switch (instruction.getType()) {
                    case REMOVE_SHORT -> recycle(removeShort(header.frameNum - first));
                    case REMOVE_LONG -> {
                        if (first < 0 || first >= 16) {
                            throw new IllegalArgumentException("Invalid H.264 long-term reference");
                        }
                        removeLong(first);
                    }
                    case CONVERT_INTO_LONG -> saveLong(instruction.getArg2(), removeShort(header.frameNum - first));
                    case TRUNK_LONG -> {
                        for (int id : longs.keys()) {
                            if (id >= first) {
                                removeLong(id);
                            }
                        }
                    }
                    case CLEAR -> clearReferences();
                    case MARK_LONG -> {
                        saveLong(first, saved);
                        saved = null;
                    }
                }
            }
        }
        if (saved != null) {
            recycle(shorts[header.frameNum]);
            shorts[header.frameNum] = saved;
        }
        if (header.refPicMarkingNonIDR == null) {
            evictOldest(header.frameNum, Math.max(1, header.sps.numRefFrames - longs.size()));
        } else if (longs.size() + Arrays.stream(shorts).filter(java.util.Objects::nonNull).count()
                > Math.max(1, header.sps.numRefFrames)) {
            throw new IllegalArgumentException("H.264 reference buffer exceeds the sequence limit");
        }
    }

    /**
     * Evicts the oldest short-term reference when the sliding window is full.
     * @param frameNumber current frame number
     * @param maximum maximum short-term references in the sliding window
     */
    private void evictOldest(int frameNumber, int maximum) {
        int count = 0;
        int oldest = -1;
        int greatestAge = -1;
        for (int id = 0; id < shorts.length; id++) {
            if (shorts[id] != null) {
                count++;
                int age = Math.floorMod(frameNumber - id, shorts.length);
                if (age > greatestAge) {
                    oldest = id;
                    greatestAge = age;
                }
            }
        }
        if (count > maximum) {
            recycle(removeShort(oldest));
        }
    }

    /** Releases all references into the bounded pool. */
    private void clearReferences() {
        for (var picture : shorts) {
            recycle(picture);
        }
        Arrays.fill(shorts, null);
        for (int id : longs.keys()) {
            removeLong(id);
        }
    }

    /**
     * Removes a short-term reference from its frame-number slot.
     * @param id short-term frame number, possibly before wraparound
     * @return removed picture, if present
     */
    private Frame removeShort(int id) {
        int index = Math.floorMod(id, shorts.length);
        var picture = shorts[index];
        shorts[index] = null;
        return picture;
    }

    /**
     * Removes and recycles the picture at a long-term reference index.
     * @param id long-term reference identifier
     */
    private void removeLong(int id) {
        recycle(longs.get(id));
        longs.remove(id);
    }

    /**
     * Replaces the picture at a long-term reference index.
     * @param id destination long-term reference identifier
     * @param picture reference to retain
     */
    private void saveLong(int id, Frame picture) {
        if (picture == null || id < 0 || id >= 16) {
            throw new IllegalArgumentException("Invalid H.264 long-term reference");
        }
        removeLong(id);
        picture.setShortTerm(false);
        longs.put(id, picture);
    }

    /**
     * Returns frame storage to the pool for reuse.
     * @param picture reference which can be overwritten for the next picture
     */
    private void recycle(Frame picture) {
        if (picture != null && reusable.isEmpty()) {
            reusable.add(picture);
        }
    }

    /** {@inheritDoc} */
    @Override
    public void close() {
        if (workers != null) {
            workers.shutdownNow();
        }
        shorts = null;
        longs.clear();
        reusable.clear();
    }
}
