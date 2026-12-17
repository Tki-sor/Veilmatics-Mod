package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.FreightPlate.icon;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import io.github.tki_sor.veilmatics.server.RestockReceipt;
import java.util.ArrayList;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.Item;

/// A parts drawer in the same plate as the single-item example. On a real
/// reading none of the demo's cart positions or timing are projected onto it.
final class StockSheet {
    private static final int RIM = 0xff50717b, FRAME = 0xff1b3440;
    private static final int[] RUN = {0, 1, 2, 3, 2, 1, 2, 2};
    static final int LOAD = RUN.length;

    /// The order for one fork: two gauges, one sampler, four decks and a
    /// feeder. One complete fork stays in stock while the second is refilled.
    /// Index by the two edges of the convoy so paused scrubbing is reversible.
    private static final class Fork {
        static final RestockReceipt[][] TABLE = make();

        private static RestockReceipt[][] make() {
            Item[] parts = {DEMAND_FEEDER_ITEM.get(), RESTOCK_GAUGE_ITEM.get(), BELT_ITEM.get(), SAMPLE_SORTER_ITEM.get()};
            var table = new RestockReceipt[LOAD + 1][];
            for (int sent = 0; sent <= LOAD; sent++) {
                table[sent] = new RestockReceipt[sent + 1];
                for (int here = 0; here <= sent; here++) {
                    var rows = new ArrayList<RestockReceipt.Row>(parts.length);
                    for (int i = 0; i < parts.length; i++) {
                        int n = 0, settled = 0, due = 0;
                        for (int j = 0; j < LOAD; j++) if (RUN[j] == i) {
                            n++;
                            if (j < here) settled++;
                            else if (j < sent) due++;
                        }
                        rows.add(new RestockReceipt.Row(parts[i], n * 2, n + settled, due));
                    }
                    table[sent][here] = RestockReceipt.of(2, rows, false);
                }
            }
            return table;
        }
    }

    static RestockReceipt example(int sent, int arrived) {
        return Fork.TABLE[sent][arrived];
    }

    private static int pitch(int count) { return count <= 5 ? 24 : 20; }
    private static int x(int count, int i) {
        int line = Math.min(6, count - i / 6 * 6);
        return 106 + (2 * (i % 6) + 1 - line) * pitch(count) / 2;
    }
    private static int y(int count, int i) {
        return count > 6 ? 47 + (i / 6) * 17 : 54;
    }
    static int hit(int count, double mx, double my) {
        for (int i = 0; i < count; i++)
            if (Math.abs(mx - x(count, i)) < pitch(count) / 2 && Math.abs(my - y(count, i)) < (count > 6 ? 8.5 : 14))
                return i;
        return -1;
    }

    static void draw(GuiGraphicsExtractor g, RestockReceipt sheet, int selected, int hover) {
        int count = sheet.rows().size();
        int side = pitch(count) / 2 - 1;
        int height = count > 6 ? 8 : 14;
        g.fill(44, 38, 170, 72, INK);
        for (int i = 0; i < count; i++) {
            var row = sheet.rows().get(i);
            int x = x(count, i), y = y(count, i);
            int left = x - side, top = y - height, right = x + side, bottom = y + height;
            boolean active = i == selected;
            int edge = hover == i ? PAPER : active ? MINT : RIM;
            g.fill(left, top, right, bottom, active ? FRAME : INK);
            g.fill(left, top, right, top + 1, edge);
            if (active || hover == i) {
                g.fill(left, top, left + 1, bottom, edge);
                g.fill(right - 1, top, right, bottom, edge);
            }
            icon(g, row.item().getDefaultInstance(), x, y - 1, height == 8 ? 12 : 17);
            int width = right - left;
            int settled = left + width * row.received() / row.target();
            int sent = left + width * (row.received() + row.due()) / row.target();
            int bar = bottom - (height == 8 ? 2 : 3);
            g.fill(left, bar, right, bottom, RIM);
            if (settled > left) g.fill(left, bar, settled, bottom, MINT);
            if (sent > settled) g.fill(settled, bar, sent, bottom, GOLD);
            if (i == sheet.limiting() && row.received() < row.target())
                g.fill(x - 2, top, x + 2, top + 2, GOLD);
        }
    }
}
