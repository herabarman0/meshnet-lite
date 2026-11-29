package com.herabarman.meshnet.core.image;

/**
 * Receiver-side "clearer picture" step for photos that were shrunk for the mesh. Pure Java, no library.
 * <ol>
 *   <li>Smooth upscaling (Catmull-Rom bicubic) to {@code targetLongSide}, at most 2x, never shrinking.</li>
 *   <li>Gentle sharpening of the brightness channel (unsharp mask) that leaves flat areas and noise alone.</li>
 * </ol>
 * Honest limit: this does not bring back detail that the sender threw away; it removes the blocky/soft look of a plain
 * enlargement and gives clean, crisp edges. It never touches the original bytes: the caller decides what to keep.
 */
public final class ImageEnhancer {
    private ImageEnhancer() { }

    public static final int DEFAULT_TARGET_LONG_SIDE = 1920;
    public static final double DEFAULT_SHARPEN = 0.6;

    public static Raster enhance(Raster in) { return enhance(in, DEFAULT_TARGET_LONG_SIDE, DEFAULT_SHARPEN); }

    public static Raster enhance(Raster in, int targetLongSide, double sharpen) {
        Raster r = in;
        int big = Math.max(in.w, in.h);
        if (big < targetLongSide) {
            double f = Math.min(2.0, targetLongSide / (double) big);
            r = upscale(in, Math.max(1, (int) Math.round(in.w * f)), Math.max(1, (int) Math.round(in.h * f)));
        }
        return sharpen > 0 ? unsharp(r, sharpen) : r;
    }

    /** Catmull-Rom bicubic enlargement. */
    public static Raster upscale(Raster s, int nw, int nh) {
        if (nw <= s.w && nh <= s.h) return s;
        int[] out = new int[nw * nh];
        float[][] ch = new float[3][s.w * s.h];
        for (int i = 0; i < s.rgb.length; i++) {
            int p = s.rgb[i];
            ch[0][i] = (p >> 16) & 255; ch[1][i] = (p >> 8) & 255; ch[2][i] = p & 255;
        }
        double sx = s.w / (double) nw, sy = s.h / (double) nh;
        float[] wx = new float[4], wy = new float[4];
        int[] xi = new int[4], yi = new int[4];
        for (int y = 0; y < nh; y++) {
            double fy = (y + 0.5) * sy - 0.5; int y0 = (int) Math.floor(fy); float ty = (float) (fy - y0);
            weights(ty, wy);
            for (int k = 0; k < 4; k++) yi[k] = clamp(y0 - 1 + k, s.h - 1);
            for (int x = 0; x < nw; x++) {
                double fx = (x + 0.5) * sx - 0.5; int x0 = (int) Math.floor(fx); float tx = (float) (fx - x0);
                weights(tx, wx);
                for (int k = 0; k < 4; k++) xi[k] = clamp(x0 - 1 + k, s.w - 1);
                int pix = 0;
                for (int c = 0; c < 3; c++) {
                    float v = 0;
                    for (int j = 0; j < 4; j++) {
                        int row = yi[j] * s.w;
                        float line = wx[0] * ch[c][row + xi[0]] + wx[1] * ch[c][row + xi[1]] + wx[2] * ch[c][row + xi[2]] + wx[3] * ch[c][row + xi[3]];
                        v += wy[j] * line;
                    }
                    pix = (pix << 8) | clamp8(v);
                }
                out[y * nw + x] = pix;
            }
        }
        return new Raster(nw, nh, out);
    }

    private static int clamp(int v, int max) { return v < 0 ? 0 : v > max ? max : v; }
    private static int clamp8(float v) { return v < 0 ? 0 : v > 255 ? 255 : (int) (v + 0.5f); }

    private static void weights(float t, float[] w) {            // Catmull-Rom
        float t2 = t * t, t3 = t2 * t;
        w[0] = 0.5f * (-t3 + 2 * t2 - t);
        w[1] = 0.5f * (3 * t3 - 5 * t2 + 2);
        w[2] = 0.5f * (-3 * t3 + 4 * t2 + t);
        w[3] = 0.5f * (t3 - t2);
    }

    /** Unsharp mask on brightness only. Differences smaller than a few levels are left alone, so noise and flat sky stay calm. */
    public static Raster unsharp(Raster s, double amount) {
        int w = s.w, h = s.h;
        float[] l = s.luma();
        float[] tmp = new float[l.length], blur = new float[l.length];
        for (int y = 0; y < h; y++) {                              // [1 2 1]/4 horizontally
            int row = y * w;
            for (int x = 0; x < w; x++) tmp[row + x] = (l[row + Math.max(0, x - 1)] + 2 * l[row + x] + l[row + Math.min(w - 1, x + 1)]) * 0.25f;
        }
        for (int y = 0; y < h; y++) {                              // and vertically
            int up = Math.max(0, y - 1) * w, mid = y * w, dn = Math.min(h - 1, y + 1) * w;
            for (int x = 0; x < w; x++) blur[mid + x] = (tmp[up + x] + 2 * tmp[mid + x] + tmp[dn + x]) * 0.25f;
        }
        final float thr = 2.0f, a = (float) amount, maxStep = 40f;
        int[] out = new int[s.rgb.length];
        for (int i = 0; i < out.length; i++) {
            float d = l[i] - blur[i];
            float ad = Math.abs(d);
            float boost = ad < thr ? 0 : (ad - thr * 0.5f) * Math.signum(d) * a;
            if (boost > maxStep) boost = maxStep; else if (boost < -maxStep) boost = -maxStep;
            int p = s.rgb[i];
            out[i] = (clamp8(((p >> 16) & 255) + boost) << 16) | (clamp8(((p >> 8) & 255) + boost) << 8) | clamp8((p & 255) + boost);
        }
        return new Raster(w, h, out);
    }
}
