package de.neitzel.rdp.h264;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import de.neitzel.rdp.Avc420Decoder;

import org.jcodec.codecs.h264.H264Utils;
import org.jcodec.codecs.h264.decode.RdpPictureDecoder;
import org.jcodec.common.model.ColorSpace;

import static de.neitzel.rdp.h264.H264Parameters.invalid;

/** Adapts the pure Java JCodec H.264 decoder to the RDP AVC420 graphics pipeline. */
public final class JcodecAvc420 implements Avc420Decoder {
    /** Largest coded unit admitted by the graphics channel. */
    private static final int MAX_UNIT_BYTES = 32 * 1024 * 1024;
    /** Local limit on NAL units in a single screen update. */
    private static final int MAX_NALS = 4096;
    /** Upper bound on an encoded SPS or PPS. */
    private static final int MAX_PARAMETER_BYTES = 4096;

    /** Validated sequence sets, indexed by SPS ID. */
    private final Map<Integer, Sps> sequences = new HashMap<>();
    /** Validated picture parameter sets, indexed by PPS ID. */
    private final Map<Integer, Pps> parameters = new HashMap<>();
    /** Current decoder and its reference pictures. */
    private RdpPictureDecoder decoder;
    /** Geometry and reference index width used to initialize the current decoder. */
    private H264Parameters.Sequence active;
    /** Signed JCodec destination planes, converted in place only after JCodec saves its reference copy. */
    private byte[][] destination;
    /** Whether parameter tables need to be updated in the codec. */
    private boolean parametersDirty;
    /** Whether the client closed this decoder. */
    private boolean closed;

    /** Creates an empty decoder for one surface. */
    public JcodecAvc420() {
    }

    /** {@inheritDoc} */
    @Override
    public Picture decode(ByteBuffer annexB) throws IOException {
        if (closed || annexB.remaining() < 4 || annexB.remaining() > MAX_UNIT_BYTES || !startsWithPrefix(annexB)) {
            throw invalid("Invalid H.264 Annex B access unit");
        }
        byte[] mutable = new byte[annexB.remaining()];
        annexB.duplicate().get(mutable);
        var stream = ByteBuffer.wrap(mutable);
        var slices = new ArrayList<ByteBuffer>();
        var starts = new HashSet<Integer>();
        H264Parameters.Sequence current = null;
        int pictureParameters = -1;
        int frameNumber = -1;
        boolean idr = false;
        int units = 0;
        boolean parameterUnit = false;
        try {
            for (ByteBuffer nal; (nal = H264Utils.nextNALUnit(stream)) != null; ) {
                if (++units > MAX_NALS || !nal.hasRemaining()) {
                    throw invalid("Invalid H.264 NAL count or size");
                }
                int header = Byte.toUnsignedInt(nal.get(nal.position()));
                if ((header & 0x80) != 0) {
                    throw invalid("Invalid H.264 NAL header");
                }
                int type = header & 31;
                var payload = nal.duplicate().position(nal.position() + 1).slice();
                switch (type) {
                    case 7, 8 -> {
                        parameter(type, payload);
                        parameterUnit = true;
                    }
                    case 1, 5 -> {
                        var slice = H264Parameters.slice(payload);
                        var pps = parameters.get(slice.parameters());
                        var sps = pps == null ? null : sequences.get(pps.parsed.sequence());
                        if (sps == null || !starts.add(slice.address())
                                || slice.address() >= sps.parsed.width() * sps.parsed.height() / 256) {
                            throw invalid("H.264 slice references missing parameters or an invalid macroblock");
                        }
                        int number = slice.frameNumber(sps.parsed, pps.parsed, type == 5);
                        if (current == null) {
                            current = sps.parsed;
                            pictureParameters = slice.parameters();
                            idr = type == 5;
                            frameNumber = number;
                        } else if (!current.equals(sps.parsed) || pictureParameters != slice.parameters()
                                || idr != (type == 5) || number != frameNumber) {
                            throw invalid("An AVC420 access unit must contain a single H.264 picture");
                        }
                        slices.add(nal);
                    }
                    case 6, 9, 10, 11, 12 -> { /* SEI, delimiter, end markers and filler. */ }
                    default -> throw invalid("Unsupported H.264 NAL unit type");
                }
            }

            if (slices.isEmpty() && parameterUnit) {
                return null;
            }
            if (current == null || !starts.contains(0)) {
                throw invalid("Incomplete H.264 picture");
            }
            prepare(current, idr);
            for (byte[] plane : destination) {
                Arrays.fill(plane, (byte) 0);
            }
            var frame = decoder.decode(slices, destination);
            if (frame == null || frame.getColor() != ColorSpace.YUV420 || frame.getWidth() != current.width()
                    || frame.getHeight() != current.height()) {
                throw invalid("H.264 decoder did not return the coded AVC420 picture");
            }
            for (byte[] plane : destination) {
                for (int i = 0; i < plane.length; i++) {
                    plane[i] ^= (byte) 0x80;
                }
            }
            return new Picture(current.width(), current.height(), destination[0], destination[1], destination[2]);
        } catch (RuntimeException failure) {
            throw new IOException("H.264 decoder rejected the access unit", failure);
        }
    }

    /**
     * Checks for an Annex B start code at the buffer's current position.
     * @param data Annex B input
     * @return whether the first nonzero byte ends a start code
     */
    private static boolean startsWithPrefix(ByteBuffer data) {
        for (int i = data.position(); i < data.limit(); i++) {
            if (data.get(i) != 0) {
                return data.get(i) == 1 && i - data.position() >= 2;
            }
        }
        return false;
    }

    /**
     * Parses and stores an in-band sequence or picture parameter set.
     * @param type sequence or picture parameter NAL type
     * @param data parameter NAL without its header
     * @throws IOException if the parameters are malformed or unsupported
     */
    private void parameter(int type, ByteBuffer data) throws IOException {
        if (data.remaining() > MAX_PARAMETER_BYTES) {
            throw invalid("H.264 parameter set is too large");
        }
        byte[] copy = new byte[data.remaining()];
        data.duplicate().get(copy);
        var encoded = ByteBuffer.wrap(copy).asReadOnlyBuffer();
        if (type == 7) {
            var sps = H264Parameters.sequence(data);
            sequences.put(sps.id(), new Sps(sps, encoded));
        } else {
            var pps = H264Parameters.picture(data);
            parameters.put(pps.id(), new Pps(pps, encoded));
        }
        parametersDirty = true;
    }

    /**
     * Prepares the decoding state for the next picture's coded geometry.
     * @param sequence sequence selected by the picture
     * @param idr whether this picture can start independent reference history
     * @throws IOException if a new coded sequence begins without an IDR
     */
    private void prepare(H264Parameters.Sequence sequence, boolean idr) throws IOException {
        if (active == null || active.width() != sequence.width() || active.height() != sequence.height()
                || active.frameBits() != sequence.frameBits()) {
            if (!idr) {
                throw invalid("A new AVC420 sequence must begin with an IDR picture");
            }
            release();
            decoder = new RdpPictureDecoder();
            int size = sequence.width() * sequence.height();
            destination = new byte[][] {new byte[size], new byte[size / 4], new byte[size / 4]};
            active = sequence;
            parametersDirty = true;
        }
        if (parametersDirty) {
            List<ByteBuffer> sps = sequences.values().stream().map(entry -> entry.encoded.duplicate()).toList();
            List<ByteBuffer> pps = parameters.values().stream().map(entry -> entry.encoded.duplicate()).toList();
            decoder.parameters(sps, pps);
            parametersDirty = false;
        }
    }

    /** {@inheritDoc} */
    @Override
    public void close() {
        release();
        sequences.clear();
        parameters.clear();
        closed = true;
    }

    /** Releases decoder-specific state when the surface closes or the coded sequence changes. */
    private void release() {
        if (decoder != null) {
            decoder.close();
        }
        decoder = null;
        active = null;
        destination = null;
    }

    /**
     * Keeps the parsed sequence settings and the NAL unit needed by the decoder.
     * @param parsed checked SPS metadata
     * @param encoded copy of the encoded SPS payload for JCodec
     */
    private record Sps(H264Parameters.Sequence parsed, ByteBuffer encoded) {
    }

    /**
     * Keeps the parsed picture settings and the NAL unit needed by the decoder.
     * @param parsed checked PPS metadata
     * @param encoded copy of the encoded PPS payload for JCodec
     */
    private record Pps(H264Parameters.Parameters parsed, ByteBuffer encoded) {
    }
}
