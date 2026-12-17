import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/// Jaw steel, bearing bronze and dry concentrates at the same size as their model UVs.
/// Run java tools/CrushingDies.java from the repository root.
final class CrushingDies {
    private static final Path ROOT = Path.of("src/main/resources/assets/veilmatics/textures");
    private static final String INK = ".0123456789abcdefghijklmno";
    private static final int[] RGB = {
            0, 0x10212a, 0x192f39, 0x223e49, 0x31515c, 0x45636d, 0x557581, 0x739097, 0x94aaad,
            0xbacbc7, 0xe3e9d6, 0x4f332b, 0x774433, 0x9a5331, 0xb86e40, 0xdb9056, 0xfaba7b,
            0x533e3b, 0x775951, 0x9e7b6a, 0xc3997e, 0xe4bf9f, 0xffddba,
            0x295956, 0x45887c, 0x89c1a2
    };

    private static void cut(String path, String... rows) throws IOException {
        if (rows.length != 16) throw new IllegalArgumentException(path);
        var image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) {
            if (rows[y].length() != 16) throw new IllegalArgumentException(path + ":" + rows[y]);
            for (int x = 0; x < 16; x++) {
                int at = INK.indexOf(rows[y].charAt(x));
                image.setRGB(x, y, at == 0 ? 0 : 0xff000000 | RGB[at]);
            }
        }
        Path file = ROOT.resolve(path + ".png");
        Files.createDirectories(file.getParent());
        ImageIO.write(image, "PNG", file.toFile());
    }

    /// Copper throttle, firebrick courses and pressed retort jackets share a short ramp.
    private static void kiln() throws IOException {
        cut("block/kiln_shell",
                "6666555555555543",
                "4444444444444433",
                "4333333333333332",
                "3333333333322222",
                "3333333323222222",
                "3233222222222222",
                "2222222222222221",
                "1111111111111110",
                "5443444433333222",
                "3333333333322221",
                "3222222222222221",
                "2112111222211111",
                "1111111111111100",
                "0120120120120120",
                "0010010010010010",
                "0000000000000000");
        cut("block/kiln_brick",
                "ijiiiiiigiiiiiih",
                "ihhhhhhggihhhhhh",
                "hhhhhhhhhihhhhgg",
                "hhhhhhggghhhhhgg",
                "gghggggggggggggg",
                "iiiigiiiiiihhiii",
                "ihhhgihhhhhhghhh",
                "hhhhghhhhhhhghhh",
                "hhhggghhhhhgghhh",
                "gggggggggggggggg",
                "hiihiihhgiiihhhh",
                "hhhhhghhghhhhhhg",
                "ghhhhhhggghhhggg",
                "gggggggggggggggg",
                "agagaagggggagaga",
                "aaaaagaaaaaaaaaa");
        cut("block/kiln_rim",
                "feeeeeeeeeddddcd",
                "edddddddddddcccb",
                "dcccccccccccccbc",
                "bbbccbcbbbbbbbba",
                "aabaaaaaaaaaaaaa",
                "8998888777777665",
                "6666666666666554",
                "4455555554444443",
                "2222222222222211",
                "onnnonnnnnonnnnm",
                "mmmmnnmmmmmmnmmm",
                "giiiiggghhiihhgg",
                "aabcdeddccdecbaa",
                "abdeffdedeeedcba",
                "abcdeedeefedccba",
                "aabbbccdcccbbaaa");
    }

    /// One loose, unbound reel and one tightly wound laminated motor core.
    private static void wire() throws IOException {
        cut("block/wire_bed",
                "4555556666655554",
                "5443344554433445",
                "5433333333333345",
                "4332233333322334",
                "4332222332222334",
                "4332222222222334",
                "4322222222222334",
                "4322222222222334",
                "4332222222222334",
                "4332222222212234",
                "4332222222122234",
                "3332221111222233",
                "3322222222222223",
                "3221111111111123",
                "2111111111111112",
                "0110000000000110");
        cut("block/wire_die",
                "aaabceffffecbaaa",
                "abceffedddffecba",
                "bdfedccaacccfeda",
                "cedcaabdddbacdec",
                "dfcaedffffedacfd",
                "eebdddbbbbedbcee",
                "edbdca4554adbcde",
                "ddbdca6665adbcdd",
                "ddbdca5544acacdd",
                "ddacba1221acacdd",
                "dcacdbaaabccabcd",
                "dcbaacddddcaaacd",
                "ccbaaabccbaaabcc",
                "bcccbaaaaababccb",
                "abbccbbbbbbccbaa",
                "aaabcccccccbaaaa");
        cut("block/wire_wrap",
                "eeeefeeeeddddcbb",
                "ccddedddcccbbbba",
                "abccccccccbbbbaa",
                "fffefeeeedddccbb",
                "ccddedddccccbbba",
                "bcccccccccbbbaaa",
                "eefefeeeddddccbb",
                "ccdcedddcccbbbba",
                "abcccccccbbbbbaa",
                "edefeeeddcddccbb",
                "cccddddcccccbbba",
                "abccccccccbbbbaa",
                "dddeddddcddccbbb",
                "cccdcdccccbbbbba",
                "bbbcccccbbbbbaaa",
                "aaabbbbbbbbaaaaa");
        cut("item/copper_wire",
                "................",
                "....aaaaaaa.....",
                "...affffeedaa...",
                "..afedcbcdeeda..",
                ".afdbaaa.aacdd..",
                ".afa.......bfc..",
                ".bda......acfd..",
                ".bfcaaaaaacdeb..",
                ".acfeddddeecba..",
                ".abcdffffdcbca..",
                ".afebaaabaceda..",
                "..ceeededfebaaa.",
                "...abdddcbadffda",
                ".....aaaa...abc.",
                "................",
                "................");
        cut("item/motor_coil",
                "................",
                "......0000......",
                "....07455630....",
                "...7601110370...",
                "...5601110350...",
                "..af8364674da...",
                "..ffeddddeeca...",
                "..cefffeeedda...",
                "..fffdddeecca...",
                "..defffeeecda...",
                "..bfedddddcca...",
                "..04beeeedc950..",
                "..073bcbcc3320..",
                "...0334443320...",
                "....00111000....",
                "................");
    }

    public static void main(String[] args) throws IOException {
        wire();
        kiln();
        cut("block/crusher_casting",
                "5666666555554443",
                "3444444444443332",
                "2333333333333222",
                "1222222222222221",
                "1221111111222221",
                "0111111111111110",
                "6777666544444443",
                "4555555433333332",
                "89988887deeffeed",
                "67777766cddeeddc",
                "45555554bccddccb",
                "23333332abccccba",
                "67766554efeeeddb",
                "45554333deeddccb",
                "33443322bccccbba",
                "11222111aaabbbba");
        cut("block/lode_gauge_dial",
                "4566666655555543",
                "3455555544444442",
                "3566666555555542",
                "2522222222222241",
                "2310000000000031",
                "23ddmmnnnnnooo31",
                "23ba000000000031",
                "2311111111111131",
                "2300000000000031",
                "23d4646464646831",
                "2344432243224431",
                "2212222222000121",
                "2243222222111121",
                "1122222211111110",
                "0011111111111100",
                "0000000000000000");
        cut("block/hoist_steel",
                "34435666becb0110",
                "23324554bdda0110",
                "23223444bdca0010",
                "12212332acca0000",
                "1122566545554554",
                "11214554bccb3223",
                "11213443ccbb1221",
                "1111333201110110",
                "7887effd45543443",
                "5665cdda12112113",
                "4554bcba34432222",
                "3443aaba01101221",
                "0110bdfd2mn24554",
                "0100adcb2nm24443",
                "0010acba1mm13443",
                "00001aa101113332");
        cut("item/crushed_iron",
                "................",
                "................",
                "................",
                "......ggg.......",
                ".....glkig..gg..",
                "....gkjjhhggkjg.",
                "...ggjiiggihhg..",
                "..g87hggkkjiig..",
                "..g6gkljiihihhg.",
                ".gggjkiigggih5g.",
                "gjihjhgglkihhgg.",
                "ghggg8gkiiihgkjg",
                ".gkig5hihhgggihg",
                "..gggggggg..ggg.",
                "................",
                "................");
        cut("item/crushed_copper",
                "................",
                "................",
                "................",
                "........aa......",
                "....aa.affba....",
                "...afdaedcba....",
                "...addbccbaaa...",
                "..aabamnoadeea..",
                ".aefamnnmbdccba.",
                ".addbabbaaeebaa.",
                "ammbafeeedcbaoma",
                "amaadcddcbbaamma",
                ".afbaaabbafeaba.",
                ".aaabnma.aaaba..",
                "....aaa.........",
                "................");
    }
}
