package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.FreightPlate.icon;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.server.TransportBlock.Lift;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// The same seven floors have two working divisions. Bringing the splice
/// one floor too high or low shows where the parcel must actually wait.
final class LiftRelayPlate extends ProcessPlate {
    private static final int N = 7, STEP = Lift.TRAVEL_TICKS, SPAN = N * STEP, REST = 12;
    private static final int BED = 102, PITCH = 10, HUB = 103;
    private static final int RIM = 0xff496779, BODY = 0xff1b3440, BRASS = 0xffa9653a, SHADE = 0xff20303e;
    private static final int POWER = 6;
    private final ItemStack cargo = Items.COPPER_INGOT.getDefaultInstance();
    private final ItemStack motor = ELECTRIC_MOTOR_ITEM.get().getDefaultInstance();
    private final Component[] stops = {say("lower"), say("upper"), say("no_power"), say("range"), say("arrived")};
    private final Component[] toggles = {say("off"), say("on")};
    private final Component[] labels = new Component[N + 1];
    private final Component index = say("position");

    private static Component say(String key, Object... args) { return MachineRecipe.text("lift_run." + key, args); }

    static MachineRecipe recipe() {
        return MachineRecipes.card(Machine.WAREHOUSING, "lift_relay", "lift_run.title", List.of(), List.of(
                stack(Port.FRONT, MECHANICAL_LIFT_ITEM.get(), N), stack(Port.TOP, STEEL_GEAR.get(), 1),
                stack(Port.LEFT, SHAFT_ITEM.get(), 2), stack(Port.BOTTOM, ELECTRIC_MOTOR_ITEM.get(), 2),
                stack(Port.RIGHT, WORKS_CRATE_ITEM.get(), 1)), List.of(), ProcessStats.unpowered(SPAN + REST),
                say("supply"), say("gear"), say("remove"));
    }

    static void slots(IRecipeLayoutBuilder b, MachineRecipe r, long bucket) {
        var parts = r.kept();
        retained(b, parts.get(0), 8, 23, say("supply"));
        retained(b, parts.get(1), 30, 23, say("gear"));
        retained(b, parts.get(2), 52, 23, say("shaft"));
        retained(b, parts.get(3), 8, 89, say("motor"));
        retained(b, parts.get(4), 180, 22, say("exit"));
    }

    LiftRelayPlate(MachineRecipe recipe) {
        super(recipe, null, new Track(7, 115, 190));
        for (int i = 0; i <= N; i++) labels[i] = Component.literal(Integer.toString(i));
    }

    private int lower() { return preview().setting(0, 3); }
    private boolean powered() { return preview().setting(1, 0) == 0; }
    private int limit() {
        if (lower() > Lift.MAX_HEIGHT) return Lift.MAX_HEIGHT;
        return powered() ? Math.min(N, lower() + Lift.MAX_HEIGHT) : lower();
    }

    @Override int keyAt(double x, double y) {
        if (x >= 4 && x < 72 && y >= 57 && y < 75) return 2 + ((int) x - 4) / 17;
        if (x >= 135 && x < 200 && y >= 90 && y < 107) return POWER;
        return -1;
    }
    @Override void pressKey(int key) {
        if (key == POWER) preview().settingAt(1, powered() ? 1 : 0);
        else if (key >= 2 && key <= 5) preview().settingAt(0, key);
        long at = now();
        preview().cycleTicks(SPAN + REST, at);
        preview().seek(0, at);
        preview().togglePause(at);
    }

    private int phase(double age) {
        if (age < limit()) return age < lower() ? 0 : 1;
        if (limit() == N) return 4;
        return limit() == lower() && !powered() ? 2 : 3;
    }

    @Override Component stage(double p) { return stops[phase(p * (SPAN + REST) / STEP)]; }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x, y);
        if (key == POWER) tip.add(say("switch"));
        else if (key >= 2) {
            tip.add(say("split", key + 1, key, N - key));
            tip.add(say(Math.max(key, N - key) <= Lift.MAX_HEIGHT ? "reach" : "range_hint"));
        } else {
            tip.add(say("split", lower() + 1, lower(), N - lower()));
            tip.add(say(limit() == N ? "reach" : limit() == lower() && !powered() ? "switch" : "range_hint"));
            tip.add(say("remove"));
        }
    }

    static void paint(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0, 0, 204, 122, 0xff12232b);
        g.fill(79, 20, 127, 110, INK);
        for (int i = 0; i < N; i++) {
            int y = BED - PITCH * i;
            g.fill(82, y - PITCH + 1, 124, y - PITCH + 2, SHADE);
            for (int x = 85; x <= 119; x += 34) {
                g.fill(x, y - PITCH, x + 3, y, RIM);
                g.fill(x, y - PITCH, x + 1, y, SILVER);
                g.fill(x - 1, y - 1, x + 4, y + 1, BRASS);
            }
        }
        g.fill(81, BED + 1, 125, BED + 5, RIM);
        g.fill(81, BED + 1, 125, BED + 2, SILVER);
        g.fill(126, 33, 178, 37, RIM);
        g.fill(126, 32, 178, 33, GOLD);
    }

    private static void shaft(GuiGraphicsExtractor g, int x, int end, int y, boolean run, int turns) {
        g.fill(x, y - 2, end, y + 3, RIM);
        g.fill(x, y - 1, end, y + 1, SILVER);
        for (int p = x + 5; p < end - 2; p += 12) {
            g.fill(p, y - 3, p + 3, y + 4, BRASS);
            g.fill(p, y - 3 + turns, p + 3, y - 1 + turns, run ? MINT : GOLD);
        }
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        float tick = frame.phase() * (SPAN + REST);
        float age = tick / STEP;
        int stage = phase(age);
        boolean halted = stage == 2 || stage == 3;
        int join = BED - PITCH * lower();
        text(g, index, 38, 44, 70, SILVER);
        for (int i = 2; i <= 5; i++) {
            int x = 5 + (i - 2) * 17;
            boolean chosen = lower() == i;
            g.fill(x, 58, x + 15, 72, overKey(i) ? PAPER : chosen ? GOLD : RIM);
            g.fill(x + 1, 59, x + 14, 71, chosen ? BRASS : INK);
            text(g, labels[i + 1], x + 7, 61, 13, chosen ? PAPER : SILVER);
        }
        shaft(g, 26, 87, 97, stage == 0, stage == 0 ? (int) tick % 6 : 0);
        shaft(g, 120, 178, join - 5, stage == 1, stage == 1 ? (int) tick % 6 : 0);
        icon(g, motor, 188, join - 5, 18);
        g.fill(82, join - 3, 124, join + 3, BRASS);
        g.fill(82, join - 3, 124, join - 2, GOLD);
        g.fill(83, join, 123, join + 2, RIM);
        g.fill(118, join - 8, 126, join + 1, BRASS);
        g.fill(120, join - 6, 124, join - 2, stage == 1 ? MINT : powered() ? SILVER : GOLD);
        int y = BED - Math.round(Math.min(age, limit()) * PITCH);
        int steps = Math.min((int) age, halted ? limit() - 1 : N);
        for (int i = 0; i < N; i++) {
            int floor = BED - i * PITCH;
            g.fill(80, floor - 7, 83, floor - 4, i < steps ? MINT : halted && i == steps ? GOLD : RIM);
        }
        g.fill(93, y, 113, y + 3, halted ? GOLD : SILVER);
        g.fill(95, y + 2, 111, y + 4, BRASS);
        icon(g, cargo, HUB + Math.clamp((tick - SPAN) / REST, 0, 1) * (stage == 4 ? 68 : 0), y - 4, 12);
        text(g, stops[stage], 153, 81, 47, halted ? GOLD : MINT);
        g.fill(136, 91, 199, 106, overKey(POWER) ? PAPER : powered() ? MINT : GOLD);
        g.fill(137, 92, 198, 105, BODY);
        text(g, toggles[powered() ? 1 : 0], 167, 94, 59, powered() ? MINT : GOLD);
        ProcessIndicators.rail(g, 7, 115, 190, frame.phase(), halted ? GOLD : MINT);
    }
}
