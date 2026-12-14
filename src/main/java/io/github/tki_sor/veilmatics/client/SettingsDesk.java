package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.ChatOptionsScreen;
import net.minecraft.client.gui.screens.options.MouseSettingsScreen;
import net.minecraft.client.gui.screens.options.OnlineOptionsScreen;
import net.minecraft.client.gui.screens.options.SkinCustomizationScreen;
import net.minecraft.network.chat.Component;

/** A wall of blackened steel beside the foundry window. Draw in whole GUI pixels. */
record SettingsDesk(int edge, int x, int width, int top, int y, int scale) {
    private static final int INK = 0xff131114, STEEL = 0xff4c4645, LIGHT = 0xffffad5e, IVORY = 0xfff7ebd1;

    void paint(GuiGraphicsExtractor g, Screen screen, int page, Component title) {
        int w = screen.width, h = screen.height;
        boolean contrast = Minecraft.getInstance().options.highContrast().get();
        if (contrast) {
            g.fill(0, 0, w, h, 0xff000000);
        } else {
            if (edge < w) {
                // Move the panorama behind the jamb so the moon stays inside a narrow window.
                int art = Math.max(w, (h * 16 + 8) / 9);
                int offset = Math.max(w - art, edge + (w - edge) * 36 / 100 - art * 66 / 100);
                g.pose().pushMatrix();
                g.pose().translate(offset, 0);
                FrontierSkin.skyline(g, art, h);
                g.pose().popMatrix();
                g.fill(edge, 0, w, h, 0x390d0a0b);
            }
            g.fill(0, 0, edge, h, 0xff242124);
            if (edge < w) jamb(g, edge, h);
            // One recessed rail joins the five positions of the selector.
            int start = x + width / 10, end = x + width - width / 10;
            g.fill(start, top + 17, end, top + 20, 0xff464042);
            g.fill(start, top + 17, end, top + 19, INK);
        }
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale);
        icon(g, switch (screen) {
            case ChatOptionsScreen ignored -> SPEECH;
            case SkinCustomizationScreen ignored -> JACKET;
            case MouseSettingsScreen ignored -> MOUSE;
            case OnlineOptionsScreen ignored -> GLOBE;
            default -> title.equals(SettingsLanguage.TITLE) ? GLOBE : PICTURES[page];
        });
        g.text(screen.getFont(), title, 21, 4, contrast ? 0xffffffff : IVORY, true);
        g.pose().popMatrix();
    }

    private static void jamb(GuiGraphicsExtractor g, int x, int height) {
        g.fill(x - 8, 0, x + 5, height, INK);
        g.fill(x - 7, 0, x + 1, height, 0xff373339);
        g.fill(x - 7, 0, x - 6, height, STEEL);
        g.fill(x, 0, x + 1, height, 0xff554a46);
        g.fill(x + 3, 0, x + 4, height, 0xff6e503c);
        for (int y : new int[]{height / 7, height - height / 7}) {
            g.fill(x - 10, y - 5, x + 7, y + 6, INK);
            g.fill(x - 9, y - 4, x + 6, y + 4, 0xff433b39);
            g.fill(x - 9, y - 4, x + 6, y - 3, 0xff716253);
            g.fill(x + 4, y - 4, x + 6, y + 4, 0xff936848);
            g.fill(x + 4, y - 4, x + 6, y - 3, 0xffd29861);
            g.fill(x - 5, y - 2, x, y + 3, INK);
            g.fill(x - 5, y - 2, x - 1, y + 1, 0xff655857);
            g.fill(x - 4, y - 2, x - 1, y - 1, 0xffa0937b);
        }
    }

    static void tab(GuiGraphicsExtractor g, AbstractWidget tab, boolean section, boolean selected) {
        var font = Minecraft.getInstance().font;
        int center = tab.getX() + tab.getWidth() / 2, y = tab.getY();
        boolean hot = tab.isHighlighted();
        int color = hot ? 0xfffff5de : selected ? LIGHT : 0xffc8bfb2;
        g.centeredText(font, tab.getMessage(), center, y + (section ? 5 : 3), color);
        if (hot && Minecraft.getInstance().getLastInputType().isKeyboard()) {
            g.outline(tab.getX(), y, tab.getWidth(), tab.getHeight(), 0xffffe3a0);
        }
        if (section) {
            if (selected || hot) {
                int span = font.width(tab.getMessage()) / 2;
                g.fill(center - span, y + 16, center + span, y + 17, selected ? LIGHT : IVORY);
            }
        } else if (selected) {
            g.fill(center - 8, y + 15, center + 8, y + 22, INK);
            g.fill(center - 7, y + 15, center + 7, y + 20, 0xff985232);
            g.fill(center - 7, y + 15, center + 7, y + 18, LIGHT);
            g.fill(center - 6, y + 15, center + 6, y + 16, 0xffffdf95);
            g.fill(center - 1, y + 14, center + 1, y + 20, 0xff623821);
            g.fill(center - 1, y + 14, center + 1, y + 18, 0xfffff3cb);
        } else {
            g.fill(center - 3, y + 16, center + 3, y + 21, INK);
            g.fill(center - 2, y + 17, center + 2, y + 20, hot ? LIGHT : STEEL);
        }
    }

    // Wrench, tube monitor, portable radio, joystick and reading glasses.
    private static final String[][] PICTURES = {
            {
                    "..........kkk...",
                    "........kkwhk...",
                    ".......kwhmk..k.",
                    ".......khhmk.khk",
                    ".......khhmmkhmk",
                    ".......kmhhhhhml",
                    "......kwhmhhmmlk",
                    ".....kwhmlmmlkk.",
                    "....kwhmlkkkk...",
                    "...kwhmlk.......",
                    "..kwhmlk........",
                    ".kwhmlk.........",
                    "khhmllk.........",
                    "kmklmk..........",
                    "klmlk...........",
                    ".kkk............"
            }, {
                    "................",
                    ".kkkkkkkkkkkkkk.",
                    "khaaaaaaaaaaaack",
                    "kckkkkkkkkkkccdk",
                    "kklmmmmmmmlkccdk",
                    "kklmhhmmmmlkkkdk",
                    "kklmhmmllmlkawdk",
                    "kklmmmlllllkccdk",
                    "kklmlllllllkdddk",
                    "kckkkkkkkkkkccdk",
                    "kcccccccccccccdk",
                    ".kddddddddddddk.",
                    "..kkkkmmllkkkk..",
                    "....kmhhhhmlk...",
                    "....kkkkkkkkk...",
                    "................"
            }, {
                    ".............hk.",
                    "............mk..",
                    "....kkkkkkkmk...",
                    "...kchhhhhhck...",
                    "...kckkkkkkdk...",
                    ".kkkkkkkkkkkkkk.",
                    "kwaaaaaaaaacccck",
                    "kckkkkckkkkkkcdk",
                    "kkmmmlkcwaaackdk",
                    "kkmlmlkcccccccdk",
                    "kkmlmlkckkckkcdk",
                    "kkmmmllkhmkhmcdk",
                    "kckkkkcckkckkcdk",
                    "kddddddddddddddk",
                    ".kkkkkkkkkkkkkk.",
                    "................"
            }, {
                    ".........kkk....",
                    "........kwaak...",
                    ".......kwawack..",
                    ".......kaaccck..",
                    ".......kcccddk..",
                    "........kdddk...",
                    "........khkk....",
                    ".......khmk.....",
                    "...kkkkkhmkkkk..",
                    "..khhhhhmlhhhmk.",
                    ".khccchlmllhhmmk",
                    "khkaackhmmhhmmmk",
                    "khhddhhhhhmmmmmk",
                    "kmmmmmmmmmlllllk",
                    ".kllllllllllllk.",
                    "..kkkkkkkkkkkk.."
            }, {
                    "................",
                    "................",
                    "...kk......kk...",
                    "..kack....kack..",
                    "..kdk......kdk..",
                    ".kck........kck.",
                    ".kdk........kdk.",
                    ".kkkkkk..kkkkkk.",
                    "kaaaaackkcaaaack",
                    "kawhmlaccaahmmdk",
                    "kahmllckkcmmllck",
                    "kcmmllckkcmmllck",
                    ".kcccdk..kcccdk.",
                    "..kkkk....kkkk..",
                    "................",
                    "................"
            }
    };

    private static final String[] SPEECH = {
            "................",
            "..kkkkkkkkkkkk..",
            ".kwwwwwwwwwwwmk.",
            "kwwhhhhhhhhhhhmk",
            "kwhhhhhhhhhhhhmk",
            "kwhhhhhhhhhhhhmk",
            "kwhllhhllhhllhmk",
            "kwhllhhllhhllhmk",
            "kwhhhhhhhhhhhhmk",
            "kmhhhhhhhhhhhmmk",
            ".kmhhhhmmmmmmmk.",
            "..kkhhmkkkkkkk..",
            "...khmk.........",
            "..khmk..........",
            "..kkk...........",
            "................"
    };
    private static final String[] JACKET = {
            "................",
            "....kkk..kkk....",
            "..kkhadkkdahkk..",
            ".khwhacddcahhck.",
            ".khhcaakkcaacck.",
            "khhhcaahhcaaccdk",
            "khmhcaccdcaacmdk",
            "kmmlcachhcaalmdk",
            "kkkkcaccdcaakkkk",
            "...kcachhcaak...",
            "...kcacddccck...",
            "...kcachhccck...",
            "...kcacddccdk...",
            "...kdccccdddk...",
            "....kkkkkkkk....",
            "................"
    };
    private static final String[] MOUSE = {
            "..........kmmk..",
            ".........mk..lk.",
            ".......kml....l.",
            ".......mk.......",
            ".....kkkkkk.....",
            "....khwkkhhk....",
            "...khwhkahhmk...",
            "...kwhhkahhmk...",
            "...khhhkkhhmk...",
            "...klllkkllmk...",
            "...khhhhhhhmk...",
            "...khhhhhhmmk...",
            "...kmhhhhmmlk...",
            "....kmmmmmllk...",
            ".....klllllk....",
            "......kkkkk....."
    };
    private static final String[] GLOBE = {
            "..........ak....",
            "....kkkkkkck....",
            "...kwwhhvekk.k..",
            "..khhaavvvvkkck.",
            ".khhaavvevvlkck.",
            ".kvvhaaveevlkck.",
            ".keevhhvevvlkck.",
            ".kevvevvaallkck.",
            "..kevevvaalkack.",
            "...kllevllkack..",
            "..akkkkkkkack...",
            "..dccccaaack....",
            "...kkkkackk.....",
            ".....kkackk.....",
            "....kaaaacck....",
            "....kkkkkkkk...."
    };

    private static void icon(GuiGraphicsExtractor g, String[] picture) {
        for (int y = 0; y < picture.length; y++) {
            String line = picture[y];
            for (int x = 0; x < line.length();) {
                char dot = line.charAt(x);
                int end = x + 1;
                while (end < line.length() && line.charAt(end) == dot) end++;
                int color = switch (dot) {
                    case 'k' -> INK;
                    case 'l' -> STEEL;
                    case 'm' -> 0xff898787;
                    case 'h' -> 0xffcecbb6;
                    case 'w' -> 0xfffff5d4;
                    case 'a' -> LIGHT;
                    case 'c' -> 0xffb47748;
                    case 'd' -> 0xff774133;
                    case 'v' -> 0xff8ea79b;
                    case 'e' -> 0xff507272;
                    default -> 0;
                };
                if (color != 0) g.fill(x, y, end, y + 1, color);
                x = end;
            }
        }
    }
}
