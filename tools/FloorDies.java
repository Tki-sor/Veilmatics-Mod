import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/// Source plates for the factory's quiet field. A texel is a model unit.
/// Run from the repo root: java tools/FloorDies.java [destination directory]
/// All 16 x 16 faces are struck from scratch. Bay quadrants share one
/// 32-unit design; the center lines are NOT block edges on the finished sheet.
final class FloorDies {
    private static final Path DEFAULT = Path.of("src/main/resources/assets/veilmatics/textures/block");
    private static final class Die {
        final BufferedImage image;
        Die(int size, int steel) {
            image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            bar(0, 0, size, size, steel);
        }
        void bar(int x, int y, int w, int h, int color) {
            for (int v = y; v < y+h; v++) for (int u = x; u < x+w; u++)
                image.setRGB(u, v, 0xff000000 | color);
        }
        void strike(Path to, String name, int x, int y) throws IOException {
            var face = image.getSubimage(x,y,16,16);
            ImageIO.write(face, "png", to.resolve(name+".png").toFile());
        }
    }

    /// The grain is shallow and disconnected. A lit ridge and its return
    /// always balance inside the same 4x4 mip cell, even at a flush rivet.
    private static Die finish(Die top, String... grain) {
        if (grain.length != 12) throw new IllegalArgumentException("grain height");
        var copy = new Die(16, 0);
        for (int y = 0; y < 16; ++y) for (int x = 0; x < 16; ++x) {
            int rgb = top.image.getRGB(x, y);
            boolean rim = x < 2 || y < 2 || x > 13 || y > 13;
            if (!rim && grain[y - 2].length() != 12) throw new IllegalArgumentException("grain width");
            int step = rim ? 0 : switch (grain[y - 2].charAt(x - 2)) {
                case '.' -> 0;
                case '+' -> 4;
                case '-' -> -4;
                case 'o' -> 9;
                case 'x' -> -9;
                default -> throw new IllegalArgumentException("unknown grain");
            };
            copy.image.setRGB(x, y, rgb + step * 0x010101);
        }
        for (int v = 0; v < 16; v += 4) for (int u = 0; u < 16; u += 4) {
            int drift = 0;
            for (int y = v; y < v + 4; y++) for (int x = u; x < u + 4; x++)
                drift += copy.image.getRGB(x, y) - top.image.getRGB(x, y);
            if (drift != 0) throw new IllegalStateException("uneven steel at " + u + "," + v);
        }
        return copy;
    }

    private static void slab(Path to) throws IOException {
        var top = new Die(16, 0x4e5e65);
        // No dark double seam. The rolled lip runs along two edges only;
        // a pair of short cuts catches the light at the leading corner.
        top.bar(0,15,16,1,0x49585f);
        top.bar(15,0,1,15,0x49585f);
        top.bar(0,0,5,1,0x536369);
        top.bar(0,1,1,2,0x536369);
        top.bar(14,14,2,1,0x45555d);
        top.bar(14,15,1,1,0x45555d);
        top.strike(to,"mill_floor",0,0);
        finish(top,
            "..++........",
            "...--.......",
            "......+++...",
            ".......---..",
            ".++.........",
            ".--.........",
            "....+++++...",
            "....-----...",
            "..........+.",
            "..........-.",
            "..+++.......",
            "...---......").strike(to,"mill_floor_brush",0,0);
        finish(top,
            "......+.....",
            ".......-....",
            "...+....++..",
            "..++.--...+.",
            "...-.-....-.",
            ".........-..",
            "........+...",
            "......+-.-..",
            "++.++-......",
            "--.-........",
            ".........+..",
            "........-...").strike(to,"mill_floor_frost",0,0);
        finish(top,
            "..........o+",
            "..........-x",
            "............",
            "....+++.....",
            "....---.....",
            "............",
            "............",
            "......++....",
            ".......--...",
            "............",
            "o+..........",
            "-x..........").strike(to,"mill_floor_rivet",0,0);

        var side = new Die(16, 0x42535b);
        side.bar(0,0,16,2,0x4e5e65);
        side.bar(0,2,16,1,0x384a52);
        side.bar(0,3,16,1,0x3d5058);
        side.bar(0,14,16,2,0x384a52);
        side.bar(15,4,1,10,0x3d5058);
        side.bar(0,0,6,1,0x536369);
        side.strike(to,"mill_skirt",0,0);
    }

    private static Die plate(int n) {
        var p = new Die(n,0x5a6b72);
        int hi = 0x61747a, lo = 0x516369;
        p.bar(0,0,n-1,1,hi);
        p.bar(0,1,1,n-2,hi);
        p.bar(0,n-1,n,1,lo);
        p.bar(n-1,0,1,n-1,lo);
        // Countersunk locating slots, entirely in the four corners. Leave
        // several texels undisturbed on BOTH sides of each inner UV seam.
        for (int z : new int[]{2,n-4}) for (int x : new int[]{2,n-5}) {
            p.bar(x,z,3,1,0x4c5d65);
            p.bar(x,z+1,3,1,hi);
        }
        p.bar(1,0,6,1,0x687b81);
        p.bar(0,0,1,4,0x687b81);
        p.bar(n-6,n-1,6,1,0x4c5d65);
        p.bar(n-1,n-4,1,3,0x4c5d65);
        return p;
    }

    private static void grate(Path to) throws IOException {
        // Only this grate uses this sheet. Channels 0..2 and 6..8 are the
        // walking surfaces, 1..4 and 7..10 are the ribs' flanks and soles.
        var rail = new Die(16,0x41525b);
        for (int y : new int[]{0,6}) {
            rail.bar(0,y,16,1,0x70878e);
            rail.bar(0,y+1,16,1,0x5e747c);
            rail.bar(0,y+2,16,1,0x495e67);
            rail.bar(0,y+3,16,1,0x334851);
        }
        // The existing (2,1)..(5,3) fastener UV goes here, off the iron.
        rail.bar(2,11,3,2,0x91664c);
        rail.bar(2,11,3,1,0xb7835b);
        rail.strike(to,"service_web",0,0);
    }

    public static void main(String[] args) throws IOException {
        var to = args.length == 0 ? DEFAULT : Path.of(args[0]);
        Files.createDirectories(to);
        slab(to);
        var bay = plate(32);
        bay.strike(to,"bay_nw",0,0);
        bay.strike(to,"bay_ne",16,0);
        bay.strike(to,"bay_sw",0,16);
        bay.strike(to,"bay_se",16,16);
        plate(16).strike(to,"bay_item",0,0);
        grate(to);
    }
}
