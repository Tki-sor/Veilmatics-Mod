import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/// Two 16-pixel stamps in one blurred, clamped sheet. Each digit is
/// opacity, from the outside to the central seam in one quadrant.
final class LandingDie {
    private static final String[] BASKET = {
            "00000000",
            "01233333",
            "02699999",
            "039cdddd",
            "039dffff",
            "039dffff",
            "039dffff",
            "039dffff"
    };

    // Retracted, unladen claws leave light through the frame.
    private static final String[] OPEN_GRIP = {
            "00000000",
            "01232100",
            "02798210",
            "03bdb421",
            "04dfc531",
            "04dfc531",
            "04dfc531",
            "04dfc531"
    };

    public static void main(String[] args) throws Exception {
        var path = args.length == 0
                ? Path.of("src/main/resources/assets/veilmatics/textures/effect/landing.png")
                : Path.of(args[0]);
        var sheet = new BufferedImage(32, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 32; x++) {
                var stamp = x < 16 ? BASKET : OPEN_GRIP;
                int i = Math.min(x % 16, 15 - x % 16);
                int alpha = 17 * Character.digit(stamp[Math.min(y, 15 - y)].charAt(i), 16);
                sheet.setRGB(x, y, (alpha << 24) | 0xffffff);
            }
        }
        Files.createDirectories(path.toAbsolutePath().getParent());
        if (!ImageIO.write(sheet, "png", path.toFile())) throw new IllegalStateException("No PNG writer");
    }
}
