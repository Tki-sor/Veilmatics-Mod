package io.github.tki_sor.veilmatics.client;

public final class DistrictPaletteTest {
    private static void expect(boolean ok) {
        if (!ok) throw new AssertionError("District color grade");
    }

    private static int spread(int color) {
        int r = (color >>> 16) & 255, g = (color >>> 8) & 255, b = color & 255;
        return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
    }

    public static void main(String[] args) {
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
