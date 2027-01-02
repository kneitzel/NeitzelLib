package de.neitzel.rdp.h264;

/** Evaluates picture and reference storage after the parameters have been decoded. */
final class H264Dimensions {

    /** Maximum luma pixels retained across the reference pictures of one stream. */
    static final long MAX_REFERENCE_PIXELS = 64L * 1024 * 1024;

    /** Keeps this collection of static operations uninstantiable. */
    private H264Dimensions() {
    }

    /**
     * Checks coded alignment and the separate picture and reference budgets.
     *
     * @param width coded width
     * @param height coded height
     * @param refs decoded reference count
     * @param maxPicturePixels positive per-picture pixel budget
     * @return whether the decoded dimensions fit both budgets
     */
    /*@ normal_behavior
      @ requires maxPicturePixels > 0;
      @ assignable \nothing;
      @ ensures \result == (width > 0 && height > 0 && width % 16 == 0 && height % 16 == 0
      @     && refs >= 0 && (\bigint) width * height <= maxPicturePixels
      @     && (\bigint) width * height * (refs == 0 ? 1 : refs) <= MAX_REFERENCE_PIXELS);
      @*/
    static boolean fitsBudget(int width, int height, int refs, int maxPicturePixels) {
        if (width <= 0 || height <= 0 || width % 16 != 0 || height % 16 != 0 || refs < 0) {
            return false;
        }
        long pixels = (long) width * height;
        return pixels <= maxPicturePixels && pixels * Math.max(refs, 1) <= MAX_REFERENCE_PIXELS;
    }
}
