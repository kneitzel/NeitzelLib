package de.neitzel.rdp;

/** Evaluates dimensions before allocating buffers for desktop graphics. */
final class GraphicsDimensions {

    /** Largest supported width or height. */
    static final int MAX_DIMENSION = 32_766;

    /** Keeps this collection of static operations uninstantiable. */
    private GraphicsDimensions() {
    }

    /**
     * Computes the exact pixel count if the dimensions fit the supplied budget.
     *
     * @param width bitmap width
     * @param height bitmap height
     * @param maxPixels positive pixel budget
     * @return the pixel count, or zero for unsupported dimensions
     */
    /*@ normal_behavior
      @ requires maxPixels > 0;
      @ assignable \nothing;
      @ ensures \result == (width < 1 || height < 1 || width > MAX_DIMENSION
      @     || height > MAX_DIMENSION || (\bigint) width * height > maxPixels
      @     ? 0 : (\bigint) width * height);
      @*/
    static int pixelCount(int width, int height, int maxPixels) {
        if (width < 1 || height < 1 || width > MAX_DIMENSION || height > MAX_DIMENSION) {
            return 0;
        }
        long pixels = (long) width * height;
        return pixels > maxPixels ? 0 : (int) pixels;
    }
}
