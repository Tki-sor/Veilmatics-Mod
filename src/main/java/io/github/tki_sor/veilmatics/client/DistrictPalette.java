package io.github.tki_sor.veilmatics.client;

/// Low-chroma spring greens and deep water at the workshop edge.
/// All channels are evaluated in integer sRGB. A weighted neutral
/// preserves local biome contrasts instead of painting one flat tint.
public final class DistrictPalette {
    private DistrictPalette() {}

    public static int canopy(int color) {
        int r = (color >>> 16) & 255, g = (color >>> 8) & 255, b = color & 255;
        int grey = (5*r + 9*g + 2*b + 8) >> 4;
        int pollen = 2 * Math.max(0, g - b);
        // Take some yellow out of saturated grass. A neutral leaf or
        // custom greyscale biome is unchanged, including black and white.
        return pack(color, 11*r + 5*grey - pollen, 11*g + 5*grey - pollen, 10*b + 6*grey);
    }

    public static int river(int color) {
        int r = (color >>> 16) & 255, g = (color >>> 8) & 255, b = color & 255;
        int grey = (5*r + 9*g + 2*b + 8) >> 4;
        // Keep bright ocean cyan, marsh green and inland blue distinct.
        // Do not change the fluid itself, its opacity or underwater fog.
        return pack(color, 10*r + 4*grey, 10*g + 3*grey + b, 10*b + 4*grey);
    }

    private static int pack(int original, int r, int g, int b) {
        return original & 0xff000000 | ((r+8) >> 4) << 16 | ((g+8) >> 4) << 8 | (b+8) >> 4;
    }
}
