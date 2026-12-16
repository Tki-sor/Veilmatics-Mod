package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.PortStencil;
import java.util.ArrayList;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/// Seven-unit fitting stamps. Use the same silhouette in the world and on
/// the open mechanism. A highlight (+) never supplies the only distinction.
enum SocketGlyph {
    FEED(".....##", "..#...#", "...#..#", "#####.#", "...#..#", "..#...#", ".....##"),
    REAGENT("..+++..", ".+...#.", "+..#..#", "..###..", ".#.#.#.", "..#.#..", "...#..."),
    CELL("..+++..", ".#####.", ".#...#.", ".#...#.", ".#+++#.", ".#####.", ".#####."),
    POWER("...++#.", "..###..", ".###...", "#######", "...###.", "..###..", ".##...."),
    POWER_OUT("..++...", ".##..#.", "##....#", "#######", "..#...#", ".#...#.", "#......"),
    WATER("...#...", "..+#...", "..+##..", ".+####.", ".+####.", ".#####.", "..###.."),
    COOLING("...+...", "+#.#.#+", ".#####.", "###.###", ".#####.", "##.#.##", "...#..."),
    MEDIUM("...+...", "..+#...", "..+##..", ".##.##.", ".#...#.", ".#.+.#.", "..###.."),
    BYPRODUCT("#......", "#...#..", "##...#.", ".######", "..#..#.", ".###...", "..#...."),
    FUEL("...##..", "..+##..", "#.###..", "##.##.#", "##++###", ".##+##.", "..###.."),
    HEAT_IN("..#..#.", ".+..+..", ".#..#..", "..#..#.", ".......", "++...++", ".#####."),
    HEAT_OUT(".#####.", "++...++", ".......", "..+..+.", ".#..#..", ".#..#..", "..#..#."),
    PRODUCT("##.....", "#...#..", "#....#.", "#.#####", "#....#.", "#...#..", "##....."),
    SHAFT(".+...+.", "##...##", "##+++##", ".#####.", "##...##", "##...##", ".#...#."),
    INTAKE("...#...", ".#.#.#.", "..###..", "...#...", ".......", "++..+++", "..##...");

    private record Stroke(int x, int y, int length, boolean bright) {}
    private final Stroke[] strokes;

    SocketGlyph(String... rows) {
        if (rows.length != 7) throw new IllegalArgumentException(name());
        var parts = new ArrayList<Stroke>();
        for (int y = 0; y < 7; ++y) {
            String row = rows[y];
            if (row.length() != 7) throw new IllegalArgumentException(name());
            for (int x = 0; x < 7;) {
                int start = x;
                char c = row.charAt(x++);
                if (c == '.') continue;
                if (c != '#' && c != '+') throw new IllegalArgumentException(name());
                while (x < 7 && row.charAt(x) == c) ++x;
                parts.add(new Stroke(start, y, x - start, c == '+'));
            }
        }
        strokes = parts.toArray(Stroke[]::new);
    }

    static SocketGlyph of(PortStencil machine, Role role) {
        return switch (MachineRoleLabels.symbol(machine, role)) {
            case FEED -> FEED;
            case REAGENT -> REAGENT;
            case CELL -> CELL;
            case POWER -> POWER;
            case POWER_OUT -> POWER_OUT;
            case WATER -> WATER;
            case COOLING -> COOLING;
            case MEDIUM -> switch (machine) {
                case PUMP -> INTAKE;
                case ELECTROLYSIS -> WATER;
                default -> MEDIUM;
            };
            case BYPRODUCT -> BYPRODUCT;
            case FUEL -> FUEL;
            case HEAT_IN -> HEAT_IN;
            case HEAT_OUT -> HEAT_OUT;
            case PRODUCT -> PRODUCT;
            case SHAFT -> SHAFT;
        };
    }

    void draw(GuiGraphicsExtractor graphics, int x, int y, int tint) {
        for (var s : strokes) {
            int l = x + s.x, t = y + s.y;
            graphics.fill(l, t, l+s.length, t+1, s.bright ? 0xFFE3ECE7 : tint);
        }
    }
}
