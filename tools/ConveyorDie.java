import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/// Original 16-pixel plates for in-world transport. Run from the repo root:
/// java tools/ConveyorDie.java [directory]. The hand sample and multipart
/// geometry remain in generate_belts.py. No input bitmaps or game jars required.
final class ConveyorDie {
    private static final String[] SKINS = {"slat","0","1","2","3","5","6","7","idler","drum"};
    private static final Path DEFAULT = Path.of("src/main/resources/assets/veilmatics/textures/block");
    private static final int OPEN = 0, GAP = 0xff192f39, SLOT = 0xff1f3541,
            TREAD = 0xff283e49, BRUSH = 0xff304953, LIP = 0xff3e5863,
            EDGE = 0xff526e79, TIN = 0xff738f94, COPPER = 0xff925834,
            OIL = 0xffd69a63, SPARK = 0xff95b6b4;

    public static void main(String[] args) throws IOException {
        Path dir = args.length == 0 ? DEFAULT : Path.of(args[0]);
        Files.createDirectories(dir);
        seams();
        for (String name : SKINS) {
            cut(dir, name, "bed", 1);
            cut(dir, name, "move", 8);
            cut(dir, name, "run", 4);
        }
    }

    private static void cut(Path dir, String name, String line, int count) throws IOException {
        var skin = new BufferedImage(16, 16 * count, BufferedImage.TYPE_INT_ARGB);
        for (int f = 0; f < count; f++) {
            int phase = count == 1 ? -1 : f * 16 / count;
            for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++)
                skin.setRGB(x, y + f * 16, stamp(name, x, y, phase));
        }
        ImageIO.write(skin, "PNG", dir.resolve("belt_" + line + "_" + name + ".png").toFile());
    }

    /// North is always the outlet. The two gearings advance 2 and 4 pixels per tick.
    /// Negative phase cuts the steel bed. A moving film cuts ONLY rubber and rollers.
    private static int stamp(String name, int x, int y, int phase) {
        return switch (name) {
            case "idler", "drum" -> side(x, y, phase, name.equals("drum"));
            case "slat" -> rail(x, y, phase, false);
            case "0" -> rail(x, y, phase, true);
            case "1" -> bend(x, y, phase);
            case "2" -> bend(15-x, y, phase);
            case "3" -> cross(x, y, phase, true, true, false);
            case "5" -> cross(x, y, phase, true, false, true);
            case "6" -> cross(x, y, phase, false, true, true);
            case "7" -> cross(x, y, phase, true, true, true);
            default -> throw new IllegalArgumentException(name);
        };
    }

    /// Direction is embossed in the rubber. The strokes are low to keep
    /// the parcel, not a row of arrows, as the brightest read at a distance.
    private static int rubber(int across, int along, int phase) {
        int d = Math.min(across, 15-across);
        if (phase < 0) {
            if (along == 12-d && d >= 5) return LIP;
            if (along == 13-d && d >= 5) return SLOT;
            if (d == 4) return SLOT;
            return switch (along & 7) {
                case 0 -> SLOT;
                case 1 -> BRUSH;
                default -> TREAD;
            };
        }
        int y = (along + phase) & 15;
        if (d <= 4) return (y & 7) < 2 ? GAP : SLOT;
        if (y == 12-d) return EDGE;
        if (y == 13-d) return SLOT;
        return switch (y & 7) {
            case 0 -> GAP;
            case 1 -> LIP;
            default -> TREAD;
        };
    }

    private static int rail(int x, int y, int phase, boolean oil) {
        int rim = Math.min(x, 15-x);
        if (rim >= 4) return rubber(x, y, phase);
        if (phase >= 0) return OPEN;
        if (oil && rim == 1 && y >= 5 && y <= 7) return y == 5 ? OIL : COPPER;
        if (oil && rim == 2 && y >= 5 && y <= 7) return y == 7 ? SLOT : COPPER;
        return switch (rim) {
            case 0 -> BRUSH;
            case 1 -> y == 12 ? EDGE : TIN;
            case 2 -> y == 12 ? LIP : EDGE;
            default -> GAP;
        };
    }

    /// The same radius as ConveyorMotion.cornerOffset: the parcel centre
    /// rounds the corner on pixel 8. Give the inner and outer ribs a common
    /// angle so the rubber does not split into independent rotating bands.
    private static int bend(int x, int y, int phase) {
        if (y == 0) return rail(x, 0, phase, false);
        if (x == 0) return rail(y, 15, phase, false);
        int r = (int)Math.hypot(x + .5, y + .5);
        if (r >= 16) return phase >= 0 ? OPEN : x+y >= 26 ? TREAD : BRUSH;
        int row = Math.clamp((int)(Math.atan2(y + .5, x + .5) * 32 / Math.PI), 1, 14);
        return rail(r, row, phase, true);
    }

    /// The two lateral half-width aprons tuck under the northbound pickup.
    private static int cross(int x, int y, int phase, boolean west, boolean east, boolean rear) {
        if (y == 0 || y == 15 && rear) return rail(x, y, phase, false);
        int edge = Math.min(x, 15-x);
        if (edge < 4 && (x < 4 ? west : east)) {
            if (y < 4) return elbow(edge, y, phase);
            if (y >= 12 && rear) return elbow(edge, 15-y, phase);
            return rail(y, 15-edge, phase, false);
        }
        if (!rear && y >= 12) return rail(y, 8, phase, false);
        if (!rear && y >= 9 && phase < 0) return edge < 5 ? SLOT : BRUSH;
        return rail(x, y, phase, true);
    }

    private static int elbow(int x, int y, int phase) {
        if (phase >= 0) return OPEN;
        int d = Math.max(x, y);
        return d == 3 ? GAP : d == 2 ? EDGE : d == 1 ? TIN : BRUSH;
    }

    /// Side UVs: rows 8..14 are flush chain guard, 0..6 include the keyed
    /// bearing at service joints. The end apron samples the upper band too.
    private static int side(int x, int y, int phase, boolean drum) {
        int v = y & 7;
        boolean keyed = y < 8 || drum;
        if (x >= 6 && x < 10 && v >= 2 && v <= 5) {
            int u = x-6, z = v-2;
            boolean corner = (u == 0 || u == 3) && (z == 0 || z == 3);
            if (!corner) {
                if (u >= 1 && u <= 2 && z >= 1 && z <= 2)
                    return phase >= 0 ? OPEN : keyed ? (z == 1 ? OIL : COPPER) : LIP;
                if (phase < 0) return keyed ? COPPER : SLOT;
                int ring = z == 0 ? u-1 : u == 3 ? z+1 : z == 3 ? 6-u : 8-z;
                return ring == (phase / 2) ? (keyed ? SPARK : EDGE) : OPEN;
            }
        }
        if (phase >= 0) return OPEN;
        return switch (v) {
            case 0 -> LIP;
            case 1 -> EDGE;
            case 2, 5 -> BRUSH;
            case 3 -> TREAD;
            case 4 -> SLOT;
            default -> GAP;
        };
    }

    /// A turn and every branch accept exactly the same row as a straight
    /// section at the boundary, not a close approximation in the first frame.
    private static void seams() {
        for (String name : SKINS) {
            if (name.equals("drum") || name.equals("idler")) continue;
            int mask = name.equals("slat") || name.equals("0") ? 4 : Integer.parseInt(name);
            for (int f = -1; f < 16; f += f < 0 ? 1 : 2) for (int i = 0; i < 16; i++) {
                int start = rail(i, 0, f, false), end = rail(i, 15, f, false);
                if (stamp(name, i, 0, f) != start
                        || (mask & 1) != 0 && stamp(name, 0, i, f) != end
                        || (mask & 2) != 0 && stamp(name, 15, i, f) != end
                        || (mask & 4) != 0 && stamp(name, i, 15, f) != end)
                    throw new AssertionError(name + " edge " + i + " phase " + f);
            }
        }
    }
}
