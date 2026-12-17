package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.MineralOrder;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.MineralOrder.Lane;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// Pencil order, not a server action or a recipe. Only the active plate owns
/// this state. The real slots at the two sides stay accessible to R and U.
final class MineralDraft {
    private static final ItemStack[] RAW = {new ItemStack(Items.RAW_IRON), new ItemStack(Items.RAW_COPPER)};
    private static final int[] MAX = {MineralOrder.LIMIT, 8, 0};
    private static final Component HAND = text("swage.paper.back"), CLEAR = text("swage.paper.zero"),
            OFFSET = text("swage.paper.include"), GOOD = text("swage.paper.solved"), LOW = text("swage.paper.short");
    private final int[] target = {4, 4}, stock = {0, 0};
    private final Component[] input = new Component[2], output = new Component[2];
    private Component water, cost;
    private int iron, copper, row;
    private boolean include = true;
    private MineralOrder.Batch batch;

    void open(int a, int b) {
        iron = a;
        copper = b;
        solve();
    }

    private void solve() {
        batch = MineralOrder.plan(target[0], target[1], include ? iron : 0, include ? copper : 0,
                MAX[stock[0]], MAX[stock[1]]);
        water = Component.literal(batch.water() + " mB");
        cost = Component.literal(EngineeringUnits.energy(batch.joules()));
        for (int lane = 0; lane < 2; lane++) {
            var result = lane(lane);
            input[lane] = Component.literal(result.raw() + "/" + result.stock());
            output[lane] = Component.literal(result.bars() + "/" + result.target());
        }
    }

    private Lane lane(int i) { return i == 0 ? batch.iron() : batch.copper(); }

    Component title() { return batch.feasible() ? GOOD : LOW; }

    int keyAt(double x, double y) {
        if (inside(x, y, 26, 94, 43, 24)) return 5;
        if (inside(x, y, 71, 94, 46, 24)) return 6;
        for (int side = 0; side < 2; side++)
            if (inside(x, y, 27, 23 + 36 * side, 50, 25)) return 7 + side;
        return -1;
    }

    void press(int key) {
        if (key == 6) include = !include;
        else if (key == 7 || key == 8) stock[key - 7] = (stock[key - 7] + 1) % MAX.length;
        solve();
    }

    boolean slider(double x, double y) {
        return inside(x, y, 78, 23, 100, 25) || inside(x, y, 78, 59, 100, 25);
    }

    void begin(double x, double y) { row = y < 54 ? 0 : 1; adjust(x); }

    void adjust(double x) {
        int goal = Math.clamp((int) Math.round((x - 81) / 2), 0, MineralOrder.TARGET);
        if (target[row] == goal) return;
        target[row] = goal;
        solve();
    }

    void describe(ITooltipBuilder tip, int key, double x, double y) {
        if (key == 5) tip.add(text("swage.paper.exit"));
        else if (key == 6) tip.add(text("swage.paper.keep", iron, copper));
        else if (key == 7 || key == 8) {
            var lane = lane(key - 7);
            tip.add(text("swage.paper.cap", lane.raw(), lane.stock()));
        } else if (slider(x, y)) {
            var lane = lane(y < 54 ? 0 : 1);
            tip.add(text("swage.paper.goal", lane.bars(), lane.target()));
            tip.add(text("swage.paper.grains", lane.initial(), lane.grains() - lane.initial(), lane.carry()));
        } else {
            tip.add(text("swage.paper.sum", batch.washes(), batch.strokes()));
            tip.add(text("swage.paper.scope"));
        }
    }

    void draw(GuiGraphicsExtractor g, SwagePlate host) {
        g.fill(25, 20, 179, 89, 0xff182e34);
        for (int side = 0; side < 2; side++) {
            var lane = lane(side);
            int y = 35 + 36 * side;
            int hue = side == 0 ? 0xffc6d7dc : 0xffffbc7e;
            g.fill(27, y - 12, 77, y + 13, host.overKey(side + 7) ? 0xff40565b : INK);
            g.item(RAW[side], 28, y - 8);
            ProcessArt.text(g, input[side], 60, y - 4, 32, lane.stock() == 0 ? RED : hue);
            for (int j = 0; j < MineralOrder.TARGET; j++) {
                int x = 81 + j * 2;
                int color = j < lane.bars() ? (j < lane.target() ? hue : MINT)
                        : j < lane.target() ? RED : 0xff35535c;
                g.fill(x, y - (j % 4 == 0 ? 8 : 5), x + (j % 4 == 3 ? 1 : 2), y + 2, color);
            }
            int handle = 81 + 2 * lane.target();
            g.fill(handle, y - 10, handle + 1, y + 4, PAPER);
            g.fill(handle - 1, y + 3, handle + 2, y + 5, GOLD);
            for (int j = 0; j < 9; j++) {
                int x = 81 + 7 * j;
                g.fill(x, y + 7, x + 5, y + 10, j < lane.carry() ? hue : 0xff31474c);
            }
            ProcessArt.text(g, output[side], 162, y - 4, 30, lane.ready() ? MINT : RED);
        }
        g.fill(29, 50, 176, 57, 0xff263e47);
        for (int x = 32; x < 172; x += 4)
            g.fill(x, 51, x + 2, 56, batch.feasible() ? 0xff437975 : 0xff8c5444);
        g.fill(26, 94, 69, 118, host.overKey(5) ? 0xff35575f : INK);
        g.fill(71, 94, 117, 118, host.overKey(6) ? 0xff35575f : INK);
        ProcessArt.text(g, HAND, 47, 102, 40, PAPER);
        ProcessArt.text(g, include ? CLEAR : OFFSET, 94, 102, 42, GOLD);
        g.fill(120, 94, 202, 118, INK);
        ProcessArt.text(g, water, 161, 96, 76, 0xff97dfee);
        ProcessArt.text(g, cost, 161, 108, 76, GOLD);
    }
}
