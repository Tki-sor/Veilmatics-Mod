import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/// Waterhouse plates, in the actual 1:1 UVs of the models. No pre-existing
/// texture is sampled. Run from the repository root with Java 25:
/// java tools/WaterDies.java [output-directory]
final class WaterDies {
    private static final Path DEFAULT = Path.of("src/main/resources/assets/veilmatics/textures/block");
    private static final String SWATCHES = "0123456789abcdefpqrstughijyvw";
    private static final int[] PIGMENT = {
        // Cast iron, blue enamel, brushed zinc. The rim and its contact
        // return are short lines, not dark frames around each panel.
        0x0f1e25, 0x1b3440, 0x28434d, 0x33515d, 0x456571,
        0x597b85, 0x73969e, 0x95b5b8, 0xb5cfcf, 0xd5efea,
        // Fasteners; bright brass is reserved for a raised bolt or handle.
        0x472f28, 0x714433, 0x955835, 0xba7845, 0xd49961, 0xf3ba73,
        // Pressure enamel. Dark teal does not mean the tank is full.
        0x1c4b54, 0x246373, 0x328791, 0x60bbbf, 0x9bdbd9, 0xc7f1e6,
        // g/h/i/j are glass only, in ARGB.
        0x1c9ddee4, 0x4975b6cc, 0x7caff1ec, 0xb1d8f8ec,
        // Four-window overheat and the two pressure-witness bands.
        0xffdf98, 0xc85432, 0xfd743c
    };

    private final Path folder;
    private WaterDies(Path folder) throws IOException {
        this.folder = Files.createDirectories(folder);
        if (SWATCHES.length() != PIGMENT.length) throw new IllegalStateException("swatch count");
    }

    private static int ink(char c) {
        int id = SWATCHES.indexOf(c);
        if (id < 0) throw new IllegalArgumentException("unknown ink: " + c);
        int color = PIGMENT[id];
        return (color >>> 24) != 0 ? color : (0xff000000 | color);
    }

    private void save(String key, BufferedImage img) throws IOException {
        ImageIO.write(img, "PNG", folder.resolve(key + ".png").toFile());
    }

    private void plate(String key, String... rows) throws IOException {
        if (rows.length != 16) throw new IllegalArgumentException(key + " height " + rows.length);
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) {
            String row = rows[y];
            if (row.length() != 16) throw new IllegalArgumentException(key + " row " + y + ": " + row);
            for (int x = 0; x < 16; x++) img.setRGB(x, y, ink(row.charAt(x)));
        }
        save(key, img);
    }

    private void cistern() throws IOException {
        // SheetMetal's baked tank and harvesting roof share the same sixteen
        // 4x4 wells. Keep the central two texels of each swatch identical.
        BufferedImage enamel = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        String wells = "01234567acefprt9";
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            enamel.setRGB(x, y, ink(wells.charAt(y / 4 * 4 + x / 4)));
        }
        save("works_enamel", enamel);

        // Lower edge is against the deck. The window stays translucent;
        // water and the moving level line come from the existing renderer.
        // LiquidMesh samples its white from fluid_pipe, not this sheet.
        // Keep all four return edges dark, including the last corner texel.
        plate("surge_tank",
            "7788777777766665",
            "5344444444433322",
            "3deeffeeeeedddd2",
            "3bccddddddddcbb1",
            "4577666666655541",
            "35hhhhhhhhhhhh21",
            "35hijggggggggh21",
            "35hjgggggggggh21",
            "35hggggggggggh21",
            "35hgggggggggih21",
            "35hggggggggigh21",
            "35hhhhhhhhhhhh21",
            "3576655555556521",
            "2deeeeeeeedddd21",
            "1baabbbbbbbbba10",
            "1000000000000001");
        // Riser in the inventory and at the lowest LOD.
        plate("riser_glass",
            "5776656666577665",
            "3555535555355553",
            "2333323333233332",
            "3444434444344443",
            "2111111111111112",
            "131661rssq161316",
            "151441qqrp141514",
            "131331pppp131313",
            "2122221212222122",
            "bbbbbbbbbbbbbbbb",
            "deeeedeeeedeeeed",
            "cccccccccccccccc",
            "abbbbabbbbabbbba",
            "001defd15555bbba",
            "001dedd14444fed1",
            "001dccd122221111");
    }

    private void roof() throws IOException {
        // Continuous shallow fold. Slightly different facets, one glancing
        // reflection in the upper-left third, no seams across adjacent pans.
        BufferedImage pan = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            int ridge = Math.min(Math.abs(7 - x), Math.abs(8 - x));
            int color = x < 8 ? 0x416574 : 0x3e626f;
            if (ridge <= 1) color = 0x395c69;
            if (x + y < 11 && x + y > 8 && x >= 2 && y >= 3) color = 0x4b717c;
            pan.setRGB(x, y, color | 0xff000000);
        }
        save("apron_fold", pan);
        plate("rain_leaf",
            "5666557de7556665",
            "5675523cb3255765",
            "4555523113255554",
            "4455523q13255544",
            "4555523r13255554",
            "4455523q13255544",
            "4455523113255544",
            "4445523113255444",
            "4445523113255444",
            "4444523113254444",
            "4444523113254444",
            "4444523113254444",
            "4564423113244654",
            "4444423113244444",
            "3333323113233333",
            "2222221221222222");
        plate("rain_pin",
            "6777677777767776",
            "4566455555545654",
            "4555455555545554",
            "3444344444434443",
            "2222222222222222",
            "1111111111111111",
            "cdeecdeeeeeddeed",
            "deefdeeeeeedeefd",
            "bccccccccccccccb",
            "bbbbbbbbbbbbbbbb",
            "aaaaaaaaaaaaaaaa",
            "1575bfefdb333333",
            "1335bdccdb155155",
            "1332bdccdb144144",
            "1111bddddb133133",
            "0000aaaaaa111111");
    }

    private void pump() throws IOException {
        // Replaces the old sample points borrowed from a pipe. Rows 0, 1,
        // 4, 5 are metal colour keys for the casting; u3/4 v13 is the
        // little water key on the hand-held river pump only. Rows 12..15
        // from u6 are the contact return on the four shoe faces.
        plate("pump_cast",
            "3344443201533354",
            "45555543bdffdc43",
            "45555543bdffdc43",
            "3444443277766643",
            "3444443277755543",
            "23333321abbbba32",
            "23333321abbbba32",
            "2333333333333332",
            "2333333333333332",
            "2333333333333332",
            "2333333333333332",
            "2333333333333332",
            "23pqq12566665554",
            "23psq12333333332",
            "23ppp11111111111",
            "1111110000000000");
        // Cold ceramic on the casing lip and a raised enamel droplet. No
        // fake pilot lamp; motion and fill still use the live pump stroke.
        plate("river_pump_lid",
            "2444444444444442",
            "2577777777777652",
            "2576544444445652",
            "2544444554444542",
            "254433qstp333442",
            "25433qstrrp33442",
            "25433strrrp33442",
            "2543rtsrrrqp3442",
            "2543rsrrrqqp3442",
            "2543qrrrqqpp3442",
            "25433pqqqpp33442",
            "254333pppp333442",
            "2544433333334442",
            "2455545de4555542",
            "2333333bc3333332",
            "1111111111111111");
        plate("river_pump_side",
            "4555555555555543",
            "5677777777777653",
            "4555555555555543",
            "3444444444444432",
            "3444433333334432",
            "3443333443333432",
            "3433333443333432",
            "3433345555433432",
            "3433345555433432",
            "3433333443333432",
            "3443333443333432",
            "3444433333334432",
            "3444444444444432",
            "3444443333444432",
            "2233333333333321",
            "1111111111111110");
        // Recess the shaft packing in a plain, stepped face. Warm metal
        // belongs to the bearing, not a row of false outlets.
        plate("river_pump_in",
            "4666666666666653",
            "5776555555556753",
            "5535555555553553",
            "4544444444444443",
            "444443aaaa344443",
            "4444bdeeeedb4443",
            "4443de4333cd3443",
            "4443dc3113bc3443",
            "4443dc3113bc3443",
            "4443cc2222bb3443",
            "4444bccccccb4443",
            "444443aaaa344443",
            "4444444444444443",
            "4443333333333443",
            "3333333333333332",
            "1111111111111110");
        plate("river_pump_screen",
            "4555555555555553",
            "5666666666666653",
            "5644444444444453",
            "4531111111111342",
            "4531222112221342",
            "4531222112221342",
            "4531222112221342",
            "453deddccdcdd342",
            "453bbbaaaaabb342",
            "4531222112221342",
            "4531222112221342",
            "4531222112221342",
            "4531111111111342",
            "3444444444444442",
            "3333333333333331",
            "1111111111111110");
    }

    private void cooling() throws IOException {
        // UV bands: baffle faces, foot, copper distributing rail and the
        // wet face. Most apparent contrast belongs to the moving rotor.
        plate("wet_mantle",
            "5666666656666665",
            "4555555545555554",
            "3444444434444443",
            "3333333333333333",
            "3444444434444443",
            "2333333323333332",
            "4555666777665554",
            "3333333333333333",
            "1000000000000001",
            "defeeedeeeeeeeed",
            "cddddddddddddddc",
            "bbbbbbbbbbbbbbbb",
            "4566555555556654",
            "2333333233333332",
            "2333333233333332",
            "1122222112222211");
        plate("wet_crown",
            "5788777777777765",
            "78f6666666665e65",
            "76e5555555555d54",
            "7655433333344554",
            "7654311111113454",
            "7653100000001354",
            "7653100000001354",
            "7653100000001354",
            "7653100000001354",
            "7653100000001354",
            "7653100000001354",
            "7654311111113454",
            "7655433333344554",
            "65e5555555555d53",
            "55d5555555555c53",
            "4333333333333332");
        plate("wet_mouth",
            "4555555555555553",
            "5666666666666653",
            "45e4444444444e43",
            "3443333333333442",
            "3431111111111342",
            "3431222112221342",
            "3431222112221342",
            "3431222112221342",
            "3431222112221342",
            "3431222112221342",
            "3431222112221342",
            "3431111111111342",
            "3443333333333442",
            "34c4444444444c42",
            "2233333333333322",
            "1111111111111111");
        // Runner / penstock: preserve every colour lookup on row 15.
        plate("runner_steel",
            "5777666666666665",
            "4655555555555543",
            "4554444444444453",
            "4554444444444453",
            "3344444444444332",
            "1111111111111111",
            "deeeeedeeeeeeeed",
            "cddddddddddddddc",
            "cccccccccccccccc",
            "bbbbbbbbbbbbbbbb",
            "5665555555555665",
            "4554433333344554",
            "3443333333333443",
            "3443333333333443",
            "2333333333333332",
            "012457abcdefqrst");
        plate("runner_grate",
            "4555555555555553",
            "5677766666677764",
            "4655555555555553",
            "4542222222222453",
            "4541553113551453",
            "4541443113441453",
            "4541443113441453",
            "4541443113441453",
            "4541443113441453",
            "4541443113441453",
            "4541443113441453",
            "4541332112331453",
            "4542222222222453",
            "3444444444444442",
            "3333333333333332",
            "1111111111111111");
    }

    /// The stairs, columns and trusses are one kit; preserve the actual
    /// runners, contacts and two tread studs instead of printing a second
    /// grille over the steel. The separate head and foot castings still
    /// match a stave of arbitrary height.
    private void gallery() throws IOException {
        plate("gallery_iron",
            "5666655555555555",
            "4444444444444444",
            "4444444444444444",
            "3333333333333333",
            "3333333333333333",
            "3333333333333333",
            "2222222222222222",
            "2222222222222222",
            "5666655555555555",
            "4444444444444444",
            "3333333333333333",
            "1111111111111111",
            "4444444444444444",
            "3333333333333333",
            "2222222222222222",
            "1111111111111111");
        plate("gallery_tread",
            "6777666666666666",
            "5555555555555555",
            "4444444444444444",
            "5555555555555555",
            "5544444444444455",
            "5544444444444455",
            "5555555555555555",
            "5666de65555ed665",
            "3444ccc4444cc443",
            "2333bb33333bb332",
            "5444345544444444",
            "4433334433333333",
            "4333334433333333",
            "3333333333333333",
            "2111111111111111",
            "1000000000000001");
        plate("pier_stave",
            "6542222236554322",
            "6542222236554322",
            "6542222236554322",
            "5542222236554322",
            "5542222236554322",
            "5542222236554322",
            "5542222236554322",
            "5542222236554322",
            "5542222236554322",
            "5542222236554322",
            "5542222236554322",
            "5542222236554322",
            "5542222236554322",
            "6542222236554322",
            "6542222236554322",
            "6542222236554322");
        plate("pier_bearing",
            "6777766666666666",
            "6555555555555554",
            "6555555555555554",
            "6554444444444554",
            "6544333333334454",
            "6543222222223454",
            "6543222222223454",
            "6543333333333454",
            "6544444444444454",
            "6555555555555554",
            "5444444444444443",
            "3333333333333333",
            "deeffdeddddeeedc",
            "cddddddddddddddc",
            "bcbbccccccccbbcb",
            "aaaaaaaaaaaaaaaa");
    }

    private void bridge() throws IOException {
        // Four calibrated windows and the directional coolant mark are
        // unchanged in number and orientation. Only the live windows turn
        // amber. The last row on the three vertical faces is the boot.
        for (int stored = 0; stored <= 4; stored++) {
            String[] top = {
                "5777755ss5556665",
                "654345stts544345",
                "65324prttrp44245",
                "55434rrssrr44345",
                "5533333qq3333345",
                "5433311111133345",
                "5433324444233345",
                "5433311111133345",
                "5433324444233345",
                "5433311111133345",
                "5433324444233345",
                "5433311111133345",
                "5433324444233345",
                "5433311111133345",
                "5433344444433345",
                "433333cddc333334"
            };
            String[] side = {
                "6777777777777765",
                "5555555555555554",
                "55ccddddddddcc54",
                "4444444444444443",
                "3333p31111111133",
                "333pr35454545433",
                "33prr34343434333",
                "3prstp4343434333",
                "3prsrr4343434333",
                "33prr34343434333",
                "333pr34343434333",
                "3333p31111111133",
                "3333333333333333",
                "44bcddddddddcb43",
                "2222222222222222",
                "1111111111111111"
            };
            for (int bar = 0; bar < stored; bar++) {
                int col = 12 - bar * 2;
                top[col] = "54333" + (stored == 4 ? "dfyyfd" : "beffeb") + "33345";
                for (int y = 5; y <= 10; y++) {
                    var stripe = y == 5 ? "fb" : stored == 4 ? "yc" : "eb";
                    side[y] = side[y].substring(0, col) + stripe + side[y].substring(col+2);
                }
            }
            plate("heat_bridge_top_" + stored, top);
            plate("heat_bridge_side_" + stored, side);
        }
        for (boolean outlet : new boolean[]{false,true}) {
            String[] face = {
                "5777777777777765",
                "6645555555555454",
                "5544333333334454",
                "5533333333333354",
                "54dddddddddddd44",
                "54deeeeeeeeeed44",
                "54ddbdcbdcbdcb44",
                "54ddbdcbdcbdcb44",
                "54ddbdcbdcbdcb44",
                "54ddbdcbdcbdcb44",
                "54ddbdcbdcbdcb44",
                "54ccbcbbcbbcbb44",
                "5433333333333344",
                "4433333333333343",
                "2222211111122222",
                "1111111111111111"
            };
            if (outlet) {
                face[2] = "554433rssr334454";
                face[4] = "54rssssssssssr44";
                face[5] = "54reeeeeeeeeer44";
                for (int n=6; n<12; n++) face[n] = "54r" + face[n].substring(3);
            } else {
                face[2] = "554433cddc334454";
            }
            plate(outlet ? "heat_bridge_out" : "heat_bridge_in",face);
        }
    }

    private void exchange() throws IOException {
        // Channels each run across one wide bank. The witness under the
        // lower copper collar still exposes its own three state colours.
        plate("fin_seam",
            "5677888877777765",
            "5566667777666655",
            "4444444455555544",
            "3333333333333333",
            "2233333333333322",
            "1100000000000011",
            "2222333333332222",
            "1111111111111111",
            "aabbdeffyfefbbaa",
            "aabcdddddddcbaaa",
            "aabcccccccccbaaa",
            "aabbccccccccbbaa",
            "aaaaaaaaaaaaaaaa",
            "1111pppppppp1111",
            "1111qrrrrrrq1111",
            "1111rssssssr1111");
        plate("fin_bank",
            "1123455555543211",
            "1234566666654321",
            "2344555555554432",
            "3444444444444443",
            "3443333443333443",
            "343befb33befb343",
            "343dffdcbdffd343",
            "343cbbccbcbbc343",
            "343bbbbbbbbbb343",
            "3443333333333443",
            "3444444444444443",
            "3334413443144333",
            "2333313333133332",
            "1223313333133221",
            "1122222222222211",
            "0111111111111110");
        plate("recuperator",
            "1223444444443221",
            "2245666666665422",
            "2454333333334542",
            "3543311111133453",
            "34331cddddc13343",
            "3431ceeeeeec1343",
            "4441ef2222ed1444",
            "4541fe2112dc1454",
            "4541ed2112dc1454",
            "4441dd3qq3cb1444",
            "3431bdqrrqcb1343",
            "34331cccccb13343",
            "3443311111133443",
            "2344333333334432",
            "1223444444443221",
            "0111111111111110");
        plate("thermal_cell",
            "3455567766555543",
            "4555555555555543",
            "4544444444444443",
            "4543333333333443",
            "4533222222223343",
            "4532211111122343",
            "453211deed112343",
            "453221bccb122343",
            "4533222222223343",
            "4543333333333443",
            "4544444444444443",
            "4555555555555543",
            "3455555555555543",
            "2333333333333332",
            "2222222222222222",
            "1111111111111111");
        plate("plate_witness",
            "2244556666554422",
            "2244555555554422",
            "2233444444443322",
            "2233333333333322",
            "2222333333332222",
            "1111111111111111",
            "aaaabbccccbbaaaa",
            "aabbccvcccccbbaa",
            "aabbvwwwwwwvbbaa",
            "bbcdeeeeeeeedcbb",
            "bccdeffffffedccb",
            "cddffyyyyyyffddc",
            "1122222222222211",
            "3433333333333343",
            "333333psrp333333",
            "1111111111111111");
        plate("weir_bowl",
            "4666666666666654",
            "56e5555555555e54",
            "5544444444444454",
            "5442222222222444",
            "5432133223312344",
            "5432133223312344",
            "5432133223312344",
            "5432133223312344",
            "5432133223312344",
            "5432133223312344",
            "5432133223312344",
            "5432133223312344",
            "5442222222222444",
            "54d4444444444d44",
            "4444444444444443",
            "3333333333333332");
        // RiffleWorks reads real ore and water from the UV quadrants of the
        // reciprocating tray. Only the frame gets a shadow on its shoe.
        plate("riffle_frame",
            "6777777777766665",
            "5666666666655554",
            "4555555555544443",
            "3444444444433333",
            "2333333333322222",
            "1111111111111111",
            "1222222222222221",
            "2344445555444432",
            "2344444444444432",
            "deeffeeeeeeeeedd",
            "cddeeddddddddcdc",
            "bcccccccccccccbb",
            "56776554cdeeeedc",
            "45555543cdeddddc",
            "34444432bccccccb",
            "23333321abbbbbba");
        plate("riffle_tray",
            "stuuutss88777665",
            "rssttsrr66666655",
            "qrrrrrrq55555544",
            "pqqqqqqp44444433",
            "pqqqqqqpefffeeec",
            "ppqqqqppddeedddc",
            "ppppppppcccccccc",
            "ppppppppbbbbbbbb",
            "pppppppppqrrqqpp",
            "11111111pqqqqpp1",
            "11111111cdeeeddc",
            "11111111bbcccccb",
            "77887766dfeeeedd",
            "66666655dddddcdc",
            "55555544ccccccbb",
            "43333333abbbbbba");
    }

    /// Dip tank in two broad enamel bands. The separate narrow strips map
    /// to the lift guides, copper return and toothed screw respectively.
    private void plating() throws IOException {
        plate("plating_bath",
            "5666655555556654",
            "3444444444444443",
            "2333333433333332",
            "1222222222222221",
            "1000000000000001",
            "6554444444444556",
            "3444433333344443",
            "2322233333322222",
            "1111111111111111",
            "25421462cedb2edb",
            "25421462cddb1ba1",
            "25421462cddb2edb",
            "25421462cddb1ba1",
            "25421462cddb2edb",
            "25421462cddb1ba1",
            "13211341bccb2edb");
    }

    // A fluted settling drum and a divided decanter. UVs 8..12 below
    // row 9 are bright only on the brass collars; the working rotor and
    // the wet gauge are drawn separately by the motor.
    private void reflux() throws IOException {
        plate("reflux_still",
            "5677666555666654",
            "3444444444444443",
            "3333333444333332",
            "2222233333222222",
            "1111111111111111",
            "6666665555555665",
            "5555555555555554",
            "4444445444444443",
            "3333333333333333",
            "24521341cedb2ecb",
            "24521341cddb2bb1",
            "24521341cddb3dd2",
            "24521341cccb2bb1",
            "24521341cddb3dd2",
            "24521341cddb2bb1",
            "13311231bbba2ecb");
        // Left: two copper trays behind smoked enamel (10x7), removable filter hatch (10x9).
        // Right: folded corner irons, press collars and the mating necks.
        plate("wash_gallery",
            "1222222221255213",
            "1qrrqqqqp1254213",
            "1srrppprp1254213",
            "1eddccdcc1254213",
            "1rrpqqppp1254213",
            "1dcccbbbc1243213",
            "1111111111132112",
            "5566555554fedcc3",
            "5446554443cddcb2",
            "542cccc243abbba2",
            "54e1111c43665554",
            "55eqrrqc43443332",
            "54epqqpb43cddcb1",
            "542bbbb243dccc21",
            "5433223343ccbb21",
            "4333333332abbb11");
        // Stepped pressure scale, folded case and the sliding set point.
        plate("makeup_valve",
            "4555555554666776",
            "3000000002445544",
            "3011111ut2344443",
            "3011ts1sr2333333",
            "3sr1rq1rq2233332",
            "3000000002122221",
            "3dcbddbcd2111111",
            "1111111111000000",
            "5666666665deeeec",
            "3444554443cddddb",
            "3333443333bcccca",
            "1222222222abbbba",
            "5666666665fyyyye",
            "3344444433ewwwwd",
            "2223333222dccccc",
            "1111111111baaaaa");
    }

    private void optics() throws IOException {
        // Twelve-square lap inset. The copper, iron and zinc bevels
        // down its right edge also serve the cantilever and its pivot.
        plate("bucket_dock",
                "34555543cdeca667",
                "23333432bccbd787",
                "23333332bcdb9554",
                "23333332bcdb5443",
                "12232221bccba332",
                "11222211abbba221",
                "0111110034433456",
                "0000000025536678",
                "4566665413325667",
                "3344444312214455",
                "3445544301103343",
                "3344444323421121",
                "233333324675cdec",
                "233323323543cefd",
                "123rr3212332bdda",
                "112332111221abba");
        plate("optical_polisher",
            "33367dd76533effe",
            "345ddddddd34dded",
            "35dcbbabbcd5cddc",
            "6dcb123321cdcccb",
            "5db12344321dbbca",
            "6da23455432daaba",
            "5da23455432d4554",
            "5db12344321d3443",
            "4dca123321cd2232",
            "34dcbaabbcd42322",
            "334bcccccb341211",
            "33345bbbb4330110",
            "5566555554458898",
            "4333333323445666",
            "2233333223224344",
            "1111222111112223");
        // A thick, stepped puck: white glint at the crown, teal
        // refraction at the opposing edge, no metal before mounting.
        plate("lens_blank",
            "1111222112221111",
            "111222pqqp222111",
            "1122psstttsp2211",
            "122qtuuttttsq221",
            "12ptuuttttttsp21",
            "12stuttttssstq21",
            "1ptuttttsssstsp1",
            "1qtttttssssrssp1",
            "1qttttssrrrsstp1",
            "1pstssrrrrrsstp1",
            "12qtssrrrssstq21",
            "12psssssssstsp21",
            "122qsttttttsq221",
            "1122pssttssp2211",
            "111222pqqp222111",
            "1111222112221111");
    }

    private void glassworks() throws IOException {
        // Left: the mold aperture and firebrick sleeve. Right: crown,
        // draw lip, copper cheek and plinth. The molten pool is not baked.
        plate("glass_kiln",
            "5676666655deeeec",
            "4433333343ebabbc",
            "4210000123da000b",
            "320aaa0023da000b",
            "220bba0023dbabbb",
            "31cddddc13bcccca",
            "3322222233effedd",
            "1111111111bcccbb",
            "5476555546deeddd",
            "4233333335cccccc",
            "3233333334cccccc",
            "2223333334abbbaa",
            "2233333332566664",
            "2233333332133431",
            "2212222222133331",
            "1111111111101110");
        // The four horizontal bands are the roll, crown, flow scale
        // and drive box. The pale strip is exposed only on a hot pass.
        plate("annealing_roll",
            "4666777776544cda",
            "587888888875cedc",
            "356666666653bdcb",
            "1233333333212aa1",
            "5656666666545564",
            "3334444443433332",
            "3233333333323322",
            "1112222222112111",
            "223rr322deedeedc",
            "22rsrr22dccdcccb",
            "2rr22qr2cbbccbbb",
            "pq2222ppabbbbbba",
            "55666644abcdeaab",
            "32333332abbcbaba",
            "32322222abbcbaba",
            "111111110aaaaa10");
    }

    public static void main(String[] args) throws IOException {
        WaterDies paint = new WaterDies(args.length == 0 ? DEFAULT : Path.of(args[0]));
        paint.cistern();
        paint.roof();
        paint.pump();
        paint.cooling();
        paint.gallery();
        paint.bridge();
        paint.exchange();
        paint.plating();
        paint.reflux();
        paint.glassworks();
        paint.optics();
    }
}
