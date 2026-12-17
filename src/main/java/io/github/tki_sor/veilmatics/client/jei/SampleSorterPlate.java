package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.research.TechTree;
import io.github.tki_sor.veilmatics.research.Technology;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import java.math.BigInteger;
import java.util.List;
import java.util.Objects;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/// Run one manifest under two actual research bills. Scrubbing reconstructs
/// the fork position and each booked/delivered sample from the same clock.
final class SampleSorterPlate extends ProcessPlate {
    private static final int SHUT = 2, CU = 0xffbd7b4b, RIM = 0xff46616b, DECK = 0xff1b3440;
    private static final int CX = 102, Y = 51, PITCH = 24;
    private static final int[] MANIFEST = {0,1,0,2,0,2,0,0,1,2};
    private static final int LENGTH = 9 + MANIFEST.length;
    private static final Track TRACK = new Track(12, Y, 180);
    private final ItemStack[] goods = {IRON_PLATE.get().getDefaultInstance(), SHAFT.get().asItem().getDefaultInstance(),
            POWER_CABLE_ITEM.get().getDefaultInstance()};
    private final Order[] orders = {new Order("electrolysis"), new Order("handling")};

    private final class Order {
        final Technology tech;
        final int[] path = new int[MANIFEST.length];
        final int[] ids = new int[2], totals = new int[2];
        final Component[][] digits = new Component[2][];

        Order(String id) {
            tech = Objects.requireNonNull(TechTree.find(id));
            int slot = 0;
            for (int i = 0; i < goods.length && slot < ids.length; i++) {
                var total = tech.samples(goods[i].getItem());
                if (total.signum() == 0) continue;
                ids[slot] = i;
                totals[slot] = total.min(BigInteger.valueOf(MANIFEST.length)).intValue();
                digits[slot] = new Component[totals[slot] + 1];
                for (int n = 0; n <= totals[slot]; n++)
                    digits[slot][n] = Component.literal(n + "/" + total);
                slot++;
            }
            int[] left = totals.clone();
            for (int i = 0; i < path.length; i++) {
                for (int j = 0; j < ids.length; j++) {
                    if (left[j] == 0 || ids[j] != MANIFEST[i]) continue;
                    path[i] = j + 1;
                    left[j]--;
                    break;
                }
            }
        }
    }

    private static Component say(String id, Object... args) {
        return MachineRecipe.text("sample_sorter." + id, args);
    }

    static MachineRecipe recipe() {
        return MachineRecipes.card(Machine.WAREHOUSING, "sample_sorter", "sample_sorter.title",
                List.of(), List.of(stack(Port.TOP, SAMPLE_SORTER_ITEM.get(), 1),
                        stack(Port.BOTTOM, BELT_ITEM.get(), 1), stack(Port.RIGHT, INDUSTRIAL_ANALYZER_ITEM.get(), 1)),
                List.of(), ProcessStats.unpowered(TransportBlock.INTERVAL * LENGTH),
                say("mount"), say("quota"), say("choose"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        retained(builder, recipe.kept().get(0), CX - 8, 21, say("mount"));
        retained(builder, recipe.kept().get(1), 6, 22, say("bus"));
        retained(builder, recipe.kept().get(2), CX - 8, 96, say("quota"));
    }

    SampleSorterPlate(MachineRecipe recipe) { super(recipe, null, TRACK); }

    private int topic() { return preview().setting(0, 0); }
    private boolean bypass() { return preview().setting(1, 0) == 1; }

    @Override int keyAt(double x, double y) {
        if (x >= 145 && x <= 200 && y >= 21 && y < 38) return SHUT;
        if (x >= 5 && x < 80 && y >= 69 && y < 114) return y < 91 ? 0 : 1;
        return -1;
    }

    @Override void pressKey(int key) {
        if (key == SHUT) preview().settingAt(1, bypass() ? 0 : 1);
        else preview().settingAt(0, key);
    }

    @Override Component stage(double phase) {
        int part = (int)(phase * LENGTH - 5);
        if (bypass()) return say("straight");
        if (part < 0 || part >= MANIFEST.length) return say("title");
        return say(orders[topic()].path[part] != 0 ? "picked" : "spare", goods[MANIFEST[part]].getHoverName());
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x, y);
        if (key == SHUT) tip.add(say("lever"));
        else if (key >= 0) {
            tip.add(orders[key].tech.title());
            tip.add(say("choose"));
        } else if (y >= 65 && x >= 120) {
            tip.add(say("quota"));
            tip.add(say("transit"));
        } else tip.add(say("mount"));
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 19, 204, 122, 0xff12232b);
        g.fill(88, 52, 116, 118, RIM);
        g.fill(90, 53, 114, 116, INK);
        g.fill(3, 39, 201, 63, RIM);
        g.fill(3, 41, 201, 61, INK);
        g.fill(88, 21, 116, 40, DECK);
        g.fill(90, 93, 114, 115, CU);
        g.fill(91, 94, 113, 114, INK);
        g.fill(124, 69, 199, 114, DECK);
    }

    private void controls(GuiGraphicsExtractor g) {
        boolean off = bypass();
        int rim = off ? RED : MINT;
        g.fill(145, 22, 200, 37, overKey(SHUT) ? PAPER : RIM);
        g.fill(146, 23, 199, 36, INK);
        g.fill(149, 26, 162, 33, RIM);
        int x = off ? 149 : 156;
        g.fill(x, 25, x+6, 34, rim);
        text(g, say(off ? "pass" : "pick"), 181, 25, 31, rim);
        text(g, say("feed"), 51, 26, 50, SILVER);
        for (int i = 0; i < orders.length; i++) {
            boolean chosen = i == topic();
            int y = 69 + i * 23;
            g.fill(5, y, 80, y+22, overKey(i) ? PAPER : chosen ? MINT : RIM);
            g.fill(6, y+1, 79, y+21, chosen ? DECK : INK);
            if (chosen) g.fill(6, y+1, 9, y+21, MINT);
            text(g, orders[i].tech.title(), 43, y+7, 65, chosen ? MINT : SILVER);
        }
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var order = orders[topic()];
        boolean off = bypass();
        float t = LENGTH * frame.phase(), phase = t % 1;
        controls(g);
        for (int x = 6 + Math.round(phase*PITCH)%12; x < 198; x+=12)
            g.fill(x,42,x+2,60,DECK);
        for (int y = 63 + Math.round(phase*PITCH)%12; y < 91; y+=12)
            g.fill(91,y,113,y+2,DECK);
        for (int i = 0; i < 3; i++) {
            g.fill(190+i*2,45+i*2,192+i*2,49+i*2,CU);
            g.fill(190+i*2,53-i*2,192+i*2,57-i*2,CU);
        }
        int now = (int)t - 5;
        boolean fork = !off && now >= 0 && now < MANIFEST.length && order.path[now] > 0;
        int tip = 40 + (fork ? Math.round(10 * Math.max(0, Math.min(1, phase*4)) * Math.min(1, (1-phase)*2)) : 0);
        g.fill(92, 34, 94, tip, CU);
        g.fill(110, 34, 112, tip, CU);
        g.fill(92, tip, 112, tip+2, fork ? MINT : GOLD);
        for (int i = 0; i < MANIFEST.length; i++) {
            float dt = t-i-5;
            if (dt < -4.5f || dt >= 4 || !off && order.path[i] != 0 && dt >= 1) continue;
            boolean side = !off && dt >= 0 && order.path[i] != 0;
            float route = dt < -1 || dt >= 1 ? dt+.5f : dt < 0
                    ? ConveyorMotion.position(1+dt,false,true) - .5f : .5f+ConveyorMotion.position(dt,true,false);
            int x = side ? CX : Math.round(CX+PITCH*route);
            int y = side ? Y + Math.round(27*route) : Y;
            if (x >= 9 && x <= 195) {
                var pose = g.pose();
                pose.pushMatrix();
                pose.translate(x - 6f, y - 6f);
                pose.scale(.75f);
                g.item(goods[MANIFEST[i]], 0, 0);
                pose.popMatrix();
            }
            if (side && y>=59) g.fill(113,62,115,y+5,MINT);
        }
        for (int slot = 0; slot < 2; slot++) {
            int n = 0;
            if (!off) for (int i = 0; i < MANIFEST.length; i++)
                if (order.path[i] == slot + 1 && i+6<=t) n++;
            int x = 143 + 36*slot;
            g.item(goods[order.ids[slot]], x-8, 73);
            int cap = order.totals[slot];
            if (cap == 0) continue;
            text(g, order.digits[slot][n], x, 92, 32, n == cap ? MINT : PAPER);
            int step = Math.min(7, 30/cap);
            int left = x - step*cap/2;
            for (int i = 0; i < cap; i++) {
                int fill = i < n ? MINT : i == n && fork && order.path[now] == slot+1 ? GOLD : RIM;
                g.fill(left + i*step,105,left+(i+1)*step-1,109,fill);
            }
        }
    }
}
