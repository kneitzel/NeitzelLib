package org.jcodec.codecs.h264.decode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

import org.jcodec.codecs.h264.io.model.Frame;
import org.jcodec.codecs.h264.io.model.SliceHeader;
import org.jcodec.codecs.h264.io.model.SliceType;
import org.jcodec.common.IntObjectMap;

/** Builds H.264 reference lists with short- and long-term list modifications. */
final class RdpReferenceLists {
    /** Utility class. */
    private RdpReferenceLists() {}

    /**
     * Builds the short- and long-term reference lists for the slice.
     * @param header slice with desired active reference counts and edit commands
     * @param shorts short-term references indexed by frame number
     * @param longs long-term references indexed by long-term picture number
     * @param poc current picture order count
     * @return the active references in prediction order, or null for an intra slice
     */
    static Frame[][] build(SliceHeader header, Frame[] shorts, IntObjectMap<Frame> longs, int poc) {
        if (header.sliceType.isIntra()) {
            return null;
        }
        var previous = new ArrayList<Frame>();
        var next = new ArrayList<Frame>();
        for (int age = 1; age <= shorts.length; age++) {
            var reference = shorts[Math.floorMod(header.frameNum - age, shorts.length)];
            if (reference != null) {
                if (header.sliceType == SliceType.P || reference.getPOC() < poc) {
                    previous.add(reference);
                } else {
                    next.add(reference);
                }
            }
        }
        var list0 = new ArrayList<Frame>(previous.size() + next.size() + longs.size());
        var list1 = new ArrayList<Frame>(previous.size() + next.size() + longs.size());
        if (header.sliceType == SliceType.B) {
            previous.sort(Comparator.comparingInt(Frame::getPOC).reversed());
            next.sort(Comparator.comparingInt(Frame::getPOC));
            list1.addAll(next);
            list1.addAll(previous);
        }
        list0.addAll(previous);
        list0.addAll(next);
        int[] keys = longs.keys();
        Arrays.sort(keys);
        for (int id : keys) {
            var reference = longs.get(id);
            list0.add(reference);
            list1.add(reference);
        }
        if (list1.size() > 1 && list1.size() == list0.size()
                && IntStream.range(0, list1.size()).allMatch(index -> list1.get(index) == list0.get(index))) {
            Collections.swap(list1, 0, 1);
        }
        return new Frame[][] {
            active(header, 0, list0, shorts, longs),
            header.sliceType == SliceType.B ? active(header, 1, list1, shorts, longs) : null
        };
    }

    /**
     * Applies list reordering and sizes the result to the active reference count.
     * @param header slice supplying the modification commands
     * @param index which reference list to modify
     * @param order initialized reference order
     * @param shorts short-term references
     * @param longs long-term references
     * @return modified list trimmed to the slice's active reference count
     */
    private static Frame[] active(SliceHeader header, int index, List<Frame> order,
                                  Frame[] shorts, IntObjectMap<Frame> longs) {
        int count = 1 + (header.numRefIdxActiveOverrideFlag
                ? header.numRefIdxActiveMinus1[index] : header.pps.numRefIdxActiveMinus1[index]);
        int[][] edits = header.refPicReordering[index];
        if (edits != null) {
            int predicted = header.frameNum;
            if (edits[0].length > count) {
                throw new IllegalArgumentException("Invalid H.264 reference list modification count");
            }
            for (int position = 0; position < edits[0].length; position++) {
                int argument = edits[1][position];
                Frame reference;
                switch (edits[0][position]) {
                    case 0 -> {
                        predicted = Math.floorMod(predicted - argument - 1, shorts.length);
                        reference = shorts[predicted];
                    }
                    case 1 -> {
                        predicted = Math.floorMod(predicted + argument + 1, shorts.length);
                        reference = shorts[predicted];
                    }
                    case 2 -> reference = argument < 0 || argument >= 16 ? null : longs.get(argument);
                    default -> throw new IllegalArgumentException("Invalid H.264 reference list operation");
                }
                if (reference == null || position > order.size()) {
                    throw new IllegalArgumentException("Missing H.264 reference picture");
                }
                order.subList(position, order.size()).removeIf(picture -> picture == reference);
                order.add(position, reference);
            }
        }
        return Arrays.copyOf(order.toArray(Frame[]::new), count);
    }
}
