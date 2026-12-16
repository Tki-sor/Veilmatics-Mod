package io.github.tki_sor.veilmatics.client;

public final class DistrictPaletteTest {
    private static void expect(boolean ok) {
        if (!ok) throw new AssertionError("District color grade");
    }

    private static int spread(int color) {
        int r = (color >>> 16) & 255, g = (color >>> 8) & 255, b = color & 255;
        return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
    }

    private static java.awt.image.BufferedImage face(String name) throws java.io.IOException {
        String path = "/assets/veilmatics/textures/block/" + name + ".png";
        try (var stream = DistrictPaletteTest.class.getResourceAsStream(path)) {
            if (stream == null) throw new AssertionError("Missing " + path);
            var image = javax.imageio.ImageIO.read(stream);
            if (image == null || image.getWidth() != 16 || image.getHeight() != 16)
                throw new AssertionError("Expected one 16×16 face: " + name);
            return image;
        }
    }

    /// No artificial grid at either distance: identical pressed lips and
    /// identical channel sums per four-texel square, not just per plate.
    private static void floor() throws java.io.IOException {
        var plain = face("mill_floor");
        var seen = new java.util.HashSet<java.util.List<Integer>>();
        for (String name : new String[]{"mill_floor", "mill_floor_brush", "mill_floor_frost", "mill_floor_rivet"}) {
            var image = face(name);
            var pixels = new java.util.ArrayList<Integer>(256);
            for (int v = 0; v < 16; v += 4) for (int u = 0; u < 16; u += 4) {
                int[] sums = new int[3];
                for (int y = v; y < v + 4; y++) for (int x = u; x < u + 4; x++) {
                    int pixel = image.getRGB(x, y), base = plain.getRGB(x, y);
                    if (pixel >>> 24 != 255 || (x < 2 || x >= 14 || y < 2 || y >= 14) && pixel != base)
                        throw new AssertionError(name + " open seam at " + x + "," + y);
                    pixels.add(pixel);
                    for (int k = 0; k < 3; k++) {
                        int delta = ((pixel >>> (8 * k)) & 255) - ((base >>> (8 * k)) & 255);
                        if (Math.abs(delta) > 12) throw new AssertionError(name + " harsh glint at " + x + "," + y);
                        sums[k] += delta;
                    }
                }
                for (int sum : sums) if (sum != 0) throw new AssertionError(name + " uneven grain at " + u + "," + v);
            }
            if (!seen.add(pixels)) throw new AssertionError("Repeated floor texture: " + name);
        }
    }

    /// Side-face UV rows: never let a white tint sample bleed into a foot.
    private static void boot(String name, int row) throws java.io.IOException {
        var image = face(name);
        int above = 0, sole = 0;
        for (int x = 0; x < 16; x++) {
            int tone = luma(image.getRGB(x, row));
            if (tone > 70) throw new AssertionError(name + " exposed edge at " + x);
            above += luma(image.getRGB(x, row - 1));
            sole += tone;
        }
        if (above - sole < 8 * 16) throw new AssertionError(name + " lost its weight");
    }

    private static int luma(int color) {
        return (54 * (color >> 16 & 255) + 183 * (color >> 8 & 255) + 19 * (color & 255)) / 256;
    }

    public static void main(String[] args) throws java.io.IOException {
        floor();
        boot("gallery_iron", 11);
        boot("heron_steel", 15);
        boot("yard_steel", 3);
        boot("surge_tank", 15);
        expect(DistrictPalette.canopy(0x91bd59) == 0x8aa875);
        expect(DistrictPalette.canopy(0x77ab2f) == 0x6e9252);
        expect(DistrictPalette.river(0x3f76e4) == 0x446eab);
        expect(DistrictPalette.river(0x43d5ee) != DistrictPalette.river(0x617b64));
        for (int n = 0; n < 256; n++) {
            int grey = 0x010101 * n;
            expect(DistrictPalette.canopy(grey) == grey);
            expect(spread(DistrictPalette.river(grey)) == 0);
        }
        for (int r = 0; r <= 255; r += 5)
            for (int g = 0; g <= 255; g += 5)
                for (int b = 0; b <= 255; b += 5) {
                    int rgb = r << 16 | g << 8 | b;
                    int foliage = DistrictPalette.canopy(rgb), water = DistrictPalette.river(rgb);
                    expect((foliage | water) >>> 24 == 0);
                    expect(DistrictPalette.canopy(rgb | 0x93000000) == (foliage | 0x93000000));
                    expect(DistrictPalette.river(rgb | 0xff000000) == (water | 0xff000000));
                    expect(spread(foliage) <= spread(rgb) && spread(water) <= spread(rgb));
                }
    }
}
