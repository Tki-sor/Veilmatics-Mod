package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.AfterglowTrial.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.AfterglowTrial;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.SolarArc;
import io.github.tki_sor.veilmatics.simulation.ThermalSand;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/// One hot bin, one cold bin. The same sand spends the afternoon in sunlight
/// and falls back through the throat to run the turbine after dark.
final class AfterglowPlate extends ProcessPlate {
    private static final Identifier PARTS = texture("sand_parts");
    private static final String[] DEVICES = {"seat", "cap", "glass", "clock"};
    private static final int VALVE = 1, BRAKE = 2, MAX = SolarArc.sites(SolarArc.HEIGHT);
    private static final int AREA = area();
    private final Component[] readings = new Component[6];
    private Sample last;
    private int lastCount = -1;

    AfterglowPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("grid.dark"), text("grid.fill")), new Track(10, 110, 88), PLAY_TICKS);
    }

    static MachineRecipe card() {
        return MachineRecipes.card(Machine.POWER_GRID, "night", "grid.night", List.of(),
                List.of(stack(Port.BOTTOM, ContentRegistry.SUNWELL.get(), 1),
                        stack(Port.TOP, ContentRegistry.SUN_CROWN.get(), 1),
                        stack(Port.REAR, ContentRegistry.HELIOSTAT.get(), 1),
                        stack(Port.RIGHT, ContentRegistry.DUSK_GLASS.get(), 1)),
                List.of(), ProcessStats.unpowered(PLAY_TICKS),
                List.of(MachineRecipes.waterInput(ProcessWater.BUCKET_MB)),
                text("grid.shift"), text("grid.story"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < DEVICES.length; ++i)
            retained(builder, recipe.kept().get(i), 110 + i * 23, 24, text("grid." + DEVICES[i]));
        var water = recipe.liquids().getFirst();
        builder.addInvisibleIngredients(water.role()).add(water.fluid(), bucket * water.millibuckets() / ProcessWater.BUCKET_MB);
    }

    void seed(int mirrors) {
        preview().settingAt(0, Math.clamp(mirrors, 0, MAX));
        preview().settingAt(1, 1);
        preview().settingAt(2, 0);
        selectUpgrade(false);
        preview().seek(0, now());
        preview().togglePause(now());
    }

    private int mirrors() { return preview().setting(0, MAX); }
    private boolean valve() { return preview().setting(1, 1) != 0; }
    private boolean brake() { return preview().setting(2, 0) != 0; }

    @Override int keyAt(double x, double y) {
        if (x >= 62 && x < 100) {
            if (y >= 62 && y < 79) return VALVE;
            if (y >= 82 && y < 99) return BRAKE;
        }
        return -1;
    }

    @Override void pressKey(int key) {
        if (key == VALVE) preview().settingAt(1, valve() ? 0 : 1);
        else if (key == BRAKE) preview().settingAt(2, brake() ? 0 : 1);
    }

    @Override boolean regulator(double x, double y) {
        return x >= 124 && x <= 201 && y >= 44 && y < 60;
    }

    @Override void adjust(double x, double y) {
        preview().settingAt(0, Math.clamp(Math.round(MAX * (x - 127) / 71), 0, MAX));
    }

    private Sample sample(double phase) {
        return AfterglowTrial.at(mirrors(), valve(), upgraded(), brake(), (int) (phase * END));
    }

    @Override Component stage(double phase) {
        int t = (int) (phase * END);
        return text(t < BRIGHT ? "grid.clear" : t < NIGHT ? "grid.rain" : "grid.dark");
    }

    @Override Component inspectionLabel(double phase) {
        return Component.literal(EngineeringUnits.duration((int) (phase * END)));
    }

    private static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, w, h, 128, 96);
    }

    static void shortcut(GuiGraphicsExtractor g, boolean hover) {
        if (hover) g.fill(1, 106, 18, 121, GOLD);
        part(g, 2, 107, 0, 64, 15, 13);
    }

    private static int radius(int distance) {
        return Math.clamp(4 + (distance - 3) * 10 / 9, 4, 18) - 2;
    }

    private static int area() {
        int a = 0;
        for (int d = 4; d <= 27; ++d) a += 2 * radius(d) + 1;
        return a;
    }

    /// Meter by visible area, not height: the throat tapers to half width.
    private static void pile(GuiGraphicsExtractor g, int grains, boolean heated) {
        int left = (grains * AREA + ThermalSand.CAPACITY / 2) / ThermalSand.CAPACITY;
        for (int row = 0; row < 24 && left > 0; ++row) {
            int r = heated ? 4 + row : 27 - row;
            int y = 64 + (heated ? -r : r);
            int width = Math.min(left, 2 * radius(r) + 1), x = 34 - width / 2;
            left -= width;
            int color = heated ? left == 0 ? 0xffffdf82 : 0xffd87934
                    : left == 0 ? 0xff89b0b4 : 0xff456573;
            g.fill(x, y, x + width, y + 1, color);
            if (width >= 5) {
                g.fill(x, y, x + 2, y + 1, heated ? GOLD : SILVER);
                int fleck = x + 2 + row * 11 % (width - 3);
                g.fill(fleck, y, fleck + 1, y + 1, heated ? 0xffffbb52 : 0xff668d93);
            }
        }
    }

    private void read(Sample s) {
        int m = mirrors();
        if (m != lastCount) {
            readings[0] = Component.literal(Integer.toString(m));
            lastCount = m;
        }
        if (s.equals(last)) return;
        readings[1] = Component.literal(EngineeringUnits.duration(s.seconds()));
        readings[2] = Component.literal(EngineeringUnits.energy(s.heatJ()));
        readings[3] = Component.literal(EngineeringUnits.power(s.power()));
        readings[4] = Component.literal(EngineeringUnits.flow(s.millibuckets()));
        readings[5] = Component.literal(EngineeringUnits.duration(s.usableSeconds()));
        last = s;
    }

    private static void lever(GuiGraphicsExtractor g, int y, boolean on, boolean over) {
        if (over) g.fill(77, y, 97, y + 12, 0xff785029);
        part(g, on ? 86 : 78, y + 1, on ? 94 : 80, 34, 10, 10);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        Sample s = sample(frame.phase());
        read(s);
        int seconds = s.seconds(), cycle = (int) (frame.phase() * 256);
        int weather = seconds < BRIGHT ? 0 : seconds < NIGHT ? 26 : 13;
        part(g, 62, 26, weather, 48, weather == 26 ? 16 : 13, 13);
        ProcessArt.text(g, readings[1], 89, 29, 23, SILVER);
        ProcessArt.text(g, readings[2], 81, 47, 35, s.heatJ() > 0 ? GOLD : SILVER);
        pile(g, s.grains(), true);
        pile(g, ThermalSand.CAPACITY - s.grains(), false);
        if (s.change() != 0) {
            int direction = s.change() < 0 ? 1 : -1;
            for (int i = 0; i < 3; ++i) {
                int y = 64 + direction * ((cycle + i * 4) % 12 - 6);
                g.fill(33 + i, y, 34 + i, y + 2, i == 1 ? PAPER : GOLD);
            }
        }
        lever(g, 64, valve(), overKey(VALVE));
        lever(g, 84, brake(), overKey(BRAKE));
        if (brake()) g.fill(31, 63, 38, 65, RED);
        int at = 10 + Math.round(88 * frame.phase());
        g.fill(at - 1, 106, at + 2, 115, PAPER);
        g.fill(at, 109, at + 1, 112, 0xff7e492d);
        int dial = 127 + Math.round(71f * mirrors() / MAX);
        ProcessArt.text(g, readings[0], 117, 48, 13, PAPER);
        g.fill(127, 50, dial + 1, 53, MINT);
        g.fill(dial - 2, 46, dial + 3, 57, GOLD);
        g.fill(dial, 48, dial + 1, 55, INK);
        int wheel = s.power() == 0 ? 0 : cycle & 7;
        part(g, 114, 77, wheel % 5 * 24, wheel / 5 * 24, 23, 23);
        if (s.power() > 0) {
            int fill = Math.max(1, s.power() * 22 / SolarArc.MAX_W);
            g.fill(114, 105, 114 + fill, 113, 0xff3285a4);
            g.fill(114, 105, 114 + fill, 106, WATER);
            int u = 114 + cycle % fill;
            g.fill(u, 108, u + 1, 110, PAPER);
            g.fill(114, 68, 137, 70, s.change() < 0 ? GOLD : MINT);
        }
        for (int i = 0; i < 3; ++i)
            ProcessArt.text(g, readings[3 + i], 179, 69 + 19 * i, 39, i == 0 ? MINT : i == 1 ? WATER : GOLD);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean assist, Ratings readings) {
        tip.add(text(assist ? "grid.supply" : "grid.reserve"));
        if (brake()) tip.add(text("grid.brake.on"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        Sample s = sample(preview().frame(now()).phase());
        int key = keyAt(x, y);
        if (key == VALVE) tip.add(text(valve() ? "grid.valve.on" : "grid.valve.off"));
        else if (key == BRAKE) tip.add(text(brake() ? "grid.brake.on" : "grid.brake.off"));
        else if (x < 105 && y >= 25 && y < 103) {
            if (x < 62 && y >= 37 && y <= 91) {
                tip.add(text("grid.bank", EngineeringUnits.energy(s.heatJ())));
                tip.add(text("grid.loss"));
            } else tip.add(text("grid.shift"));
        } else if (x >= 107 && y >= 44 && y < 61) {
            tip.add(text("grid.aperture", mirrors()));
            tip.add(text("grid.shortcut"));
        } else if (x >= 108 && y >= 62 && y < 119) {
            if (x >= 145 && y >= 102) tip.add(text("grid.remaining", s.usableSeconds()));
            else if (x >= 145 && y >= 84) tip.add(text("grid.drink", EngineeringUnits.flow(s.millibuckets())));
            else {
                tip.add(text("grid.split", EngineeringUnits.power(s.direct() * SolarArc.J_PER_MB),
                        EngineeringUnits.power(Math.max(0, -s.change()) * SolarArc.J_PER_MB)));
                if (s.spill() > 0) tip.add(text("grid.spill", EngineeringUnits.power(s.spill() * SolarArc.J_PER_MB)));
            }
        }
    }
}
