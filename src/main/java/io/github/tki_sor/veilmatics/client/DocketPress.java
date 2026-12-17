package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.KitOrder;
import io.github.tki_sor.veilmatics.server.KitQuote;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import static io.github.tki_sor.veilmatics.client.WorkshopHud.text;

/// A paper template clipped into the left half of the order book. Turning
/// a page never alters a line. A signed line is edited only by stamping it.
final class DocketPress {
    private static final int PREV = 0x700, NEXT = PREV + 1, FREE = PREV + 2, SIGN = PREV + 3;
    private static final int CELL = 0x710, OUTPUT = CELL + 9;
    private static final int WELL = 0xFF0D1E27, PLATE = 0xFF26434E, GHOST = 0xFF55747C;
    private static final int TEXT = 0xFFEDE0C3, TEAL = 0xFF86E4CE, BRASS = 0xFFFFAE68;
    private final List<KitQuote.Plate> plates;
    private final KitOrder line;
    private final ItemStack product;
    private final ItemStack[] squares = new ItemStack[9];
    private int at;

    DocketPress(KitQuote quote) {
        plates = quote.plates();
        line = quote.bill().rows().getFirst();
        product = line.item().getDefaultInstance();
        for (int i = 0; i < plates.size(); i++) if (plates.get(i).code() == line.tool()) at = i;
        turn(0);
    }

    int selection() { return plates.isEmpty() ? -1 : plates.get(at).code(); }

    void turn(int step) {
        if (plates.isEmpty()) return;
        at = Math.floorMod(at + step, plates.size());
        var sheet = plates.get(at);
        for (int i = 0; i < 9; i++) squares[i] = sheet.squares().get(i).getDefaultInstance();
    }

    int hit(int x, int y) {
        if (x < 7 || x >= 151) return -1;
        if (y >= 157 && y < 179) return x < 78 ? FREE : plates.isEmpty() ? -1 : SIGN;
        if (plates.isEmpty()) return -1;
        if (y >= 8 && y < 29 && plates.size() > 1) return x < 29 ? PREV : x >= 129 ? NEXT : -1;
        if (x >= 13 && x < 85 && y >= 51 && y < 123) {
            int i = (x - 13) / 24 + 3 * ((y - 51) / 24);
            return squares[i].isEmpty() ? -1 : CELL + i;
        }
        if (x >= 109 && x < 145 && y >= 65 && y < 110) return OUTPUT;
        return -1;
    }

    int click(int key) {
        if (key == PREV || key == NEXT) turn(key == NEXT ? 1 : -1);
        return key == FREE ? 0 : key == SIGN ? selection() : -1;
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("screen.veilmatics.kit." + key, args);
    }

    private static void center(GuiGraphicsExtractor g, Component label, int left, int top, int width, int ink) {
        int offset = Math.max(0, (width - Minecraft.getInstance().font.width(label)) / 2);
        text(g, label, left + offset, top, width, ink);
    }

    private static void tab(GuiGraphicsExtractor g, int x, int over, int id, boolean set, String label) {
        g.fill(x, 157, x + 70, 179, over == id ? GHOST : set ? PLATE : WELL);
        g.fill(x + 1, 177, x + 69, 179, set ? TEAL : over == id ? BRASS : GHOST);
        center(g, tr(label), x + 2, 163, 66, set ? TEAL : TEXT);
    }

    void draw(GuiGraphicsExtractor g, int over) {
        tab(g, 7, over, FREE, line.tool() == 0, "dieFree");
        if (plates.isEmpty()) {
            center(g, tr("noFormula"), 7, 84, 144, BRASS);
            return;
        }
        var plate = plates.get(at);
        boolean signed = line.tool() == plate.code();
        tab(g, 80, over, SIGN, signed, signed ? "dieSigned" : "dieUse");
        g.fill(7, 8, 151, 29, WELL);
        center(g, product.getHoverName(), 29, 14, 100, TEXT);
        if (plates.size() > 1) for (int side = -1; side <= 1; side += 2) {
            int x = side == 1 ? 129 : 7;
            boolean hot = over == (side == 1 ? NEXT : PREV);
            g.fill(x, 8, x + 22, 29, hot ? GHOST : PLATE);
            for (int n = -4; n <= 4; n++) {
                int u = x + 10 + side * (2 - Math.abs(n));
                g.fill(u, 18 + n, u + 2, 19 + n, hot ? BRASS : TEXT);
            }
        }
        text(g, KitOrder.drawingLabel(plate.code()), 11, 34, 100, signed ? TEAL : BRASS);
        center(g, Component.literal((at + 1) + "/" + plates.size()), 113, 34, 35, TEXT);

        // Nine recesses retain the actual empty squares. The fold at the
        // output end carries the run size, not the ordered quantity.
        g.fill(10, 48, 88, 126, GHOST);
        g.fill(11, 49, 87, 125, WELL);
        for (int i = 0; i < 9; i++) {
            int x = 13 + i % 3 * 24, y = 51 + i / 3 * 24;
            if (squares[i].isEmpty()) {
                g.fill(x + 9, y + 11, x + 14, y + 12, GHOST);
                continue;
            }
            g.fill(x, y, x + 23, y + 23, over == CELL + i ? GHOST : PLATE);
            g.item(squares[i], x + 3, y + 3);
        }
        g.fill(90, 85, 104, 88, BRASS);
        for (int d = 0; d < 6; d++) g.fill(101 + d, 81 + d, 102 + d, 92 - d, BRASS);
        g.fill(109, 65, 146, 110, over == OUTPUT ? TEAL : GHOST);
        g.fill(110, 66, 145, 109, WELL);
        g.fill(111, 67, 144, 95, PLATE);
        g.item(product, 119, 73);
        center(g, Component.literal("×" + plate.yield()), 110, 97, 35, TEAL);
        int runs = Math.ceilDiv(line.target(), plate.yield());
        int extra = runs * plate.yield() - line.target();
        center(g, extra == 0 ? tr("exact", runs, line.target()) : tr("surplus", runs, extra), 7, 135, 144, TEXT);
    }

    void help(GuiGraphicsExtractor g, int key) {
        Component tip = switch (key) {
            case PREV, NEXT -> tr("dieTurn");
            case FREE -> tr("dieFreeHelp");
            case SIGN -> tr("dieUseHelp");
            case OUTPUT -> tr("itemCount", product.getHoverName(), plates.get(at).yield());
            default -> squares[key - CELL].getHoverName();
        };
        g.setTooltipForNextFrame(tip, g.mouseX(), g.mouseY());
    }
}
