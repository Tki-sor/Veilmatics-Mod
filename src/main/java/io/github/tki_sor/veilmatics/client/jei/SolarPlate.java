package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.SolarBench.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.SolarArc;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/// A north-up commissioning dial. Drag over the glass to add or remove
/// reflectors, move the crown and turn the sky without touching the world.
final class SolarPlate extends ProcessPlate {
    private static final Identifier PARTS = texture("solar_parts");
    private static final int HALF = (1 << 24) - 1;
    private static final int ARRAY = 5, REWIND = 6, NIGHT = 7, LIFT = 8;
    private static final int UNIT = Electrical.workshopWatts(false);
    private static final String[] PART = {"seat", "shaft", "cap", "glass"};

    private int previousCount = -1, previousHeight = -1, previousPower = -1;
    private Component count = Component.empty(), output = Component.empty(), water = Component.empty();
    private boolean painting;
    private double lastX, lastY;
    private long hoverSite;

    private static final class Sky implements Scrubber {
        @Override public boolean contains(double x, double y) { return rim(x, y); }
        @Override public double fraction(double x, double y) { return phaseAt(x, y); }
    }

    SolarPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("grid.clear"), text("grid.rain")), new Sky(), TURN_TICKS);
        reset();
    }

    static List<MachineRecipe> recipes() {
        return List.of(MachineRecipes.card(Machine.POWER_GRID, "field", "grid.field", List.of(),
                List.of(stack(Port.BOTTOM, ContentRegistry.SUNWELL.get(), 1),
                        stack(Port.TOP, ContentRegistry.SUN_RISER.get(), 1),
                        stack(Port.TOP, ContentRegistry.SUN_CROWN.get(), 1),
                        stack(Port.REAR, ContentRegistry.HELIOSTAT.get(), 1)),
                List.of(), ProcessStats.unpowered(TURN_TICKS),
                List.of(MachineRecipes.waterInput(ProcessWater.BUCKET_MB)),
                text("grid.dial"), text("grid.ideal")), AfterglowPlate.card(), SpanPlate.card(), DemandPlate.card(),
                CapacitorPlate.card(), PneumaticPlate.card(false), PneumaticPlate.card(true),VesselSectionPlate.recipe(false),VesselSectionPlate.recipe(true));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < PART.length; ++i)
            retained(builder, recipe.kept().get(i), 110 + i * 23, 24, text("grid." + PART[i]));
        var water = recipe.liquids().getFirst();
        builder.addInvisibleIngredients(water.role()).add(water.fluid(), bucket * water.millibuckets() / ProcessWater.BUCKET_MB);
    }

    /// The running machine has already sent its mask to this player's menu.
    /// Keep a second copy split over two positive ints so Back can undo a
    /// drawing session even after JEI reconstructs the page from its history.
    void seed(int code, long sites) {
        int height = Math.clamp(SolarArc.height(code), 1, SolarArc.HEIGHT);
        long mask = sites & available(height);
        preview().settingAt(3, (int) (mask & HALF) | height << 24);
        preview().settingAt(4, (int) (mask >>> 24));
        reset();
    }

    private void reset() {
        int seed = preview().setting(3, (int) (available(2) & HALF) | 2 << 24);
        preview().settingAt(0, seed >>> 24);
        preview().settingAt(1, seed & HALF);
        preview().settingAt(2, preview().setting(4, (int) (available(2) >>> 24)));
        selectUpgrade(false);
        preview().seek(.5, now());
        preview().togglePause(now());
    }

    private int height() { return preview().setting(0, 2); }

    private long field() {
        return preview().setting(1, 0) | (long) preview().setting(2, 0) << 24;
    }

    private void field(long value) {
        preview().settingAt(1, (int) (value & HALF));
        preview().settingAt(2, (int) (value >>> 24));
    }

    @Override int keyAt(double x, double y) {
        hoverSite = underPointer(x, y);
        if (x >= 109 && x < 135 && y >= 47 && y < 103) return 4 - ((int) y - 47) / 14;
        if (x >= 88 && x < 103 && y >= 107 && y < 120) return REWIND;
        if (x >= 2 && x < 17 && y >= 107 && y < 120) return NIGHT;
        if (Math.abs(x-X-.5) < 3 && Math.abs(y-Y-.5) < 3) return ARRAY;
        if (hoverSite != 0 && tier(hoverSite) > height()) return LIFT + Long.numberOfTrailingZeros(hoverSite);
        return -1;
    }

    @Override void pressKey(int key) {
        if (key == REWIND) reset();
        else if (key == NIGHT) {
            int mirrors = Long.bitCount(field() & available(height()));
            MachineBook.open(Machine.POWER_GRID.recipeId("night"), page -> {
                if (page instanceof AfterglowPlate glass) glass.seed(mirrors);
            });
        }
        else if (key == ARRAY) {
            long mask = available(height());
            field((field() & mask) == mask ? field() & ~mask : field() | mask);
        } else if (key >= LIFT) {
            long site = 1L << (key - LIFT);
            preview().settingAt(0, tier(site));
            field(field() | site);
        } else preview().settingAt(0, key);
    }

    @Override boolean regulator(double x, double y) {
        return (underPointer(x, y) & available(height())) != 0;
    }

    @Override void beginAdjust(double x, double y) {
        painting = (underPointer(x, y) & field()) == 0;
        lastX = x;
        lastY = y;
        adjust(x, y);
    }

    @Override void adjust(double x, double y) {
        // A single fast move can cross a whole spoke between two mouse events.
        int steps = Math.max(1, (int) Math.ceil(Math.max(Math.abs(x - lastX), Math.abs(y - lastY))));
        long trail = 0;
        for (int i = 1; i <= steps; ++i) {
            double u = i / (double) steps;
            trail |= underPointer(lastX + u * (x - lastX), lastY + u * (y - lastY));
        }
        trail &= available(height());
        field(painting ? field() | trail : field() & ~trail);
        lastX = x;
        lastY = y;
    }

    private int powerAt(double phase) {
        return watts(field(), height(), light(phase, upgraded()));
    }

    @Override Component stage(double phase) { return Component.literal(EngineeringUnits.power(powerAt(phase))); }
    @Override Component inspectionLabel(double phase) {
        return Component.literal(Math.round(light(phase, upgraded()) * 100f / SolarArc.LIGHT) + "%");
    }

    private static void spriteAt(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, w, h, 128, 80);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        int h = height(), sun = light(frame.phase(), upgraded());
        long mask = field() & available(h);
        int active = Long.bitCount(mask), watts = SolarArc.potential(active, sun);
        int pulse = (int) (frame.phase() * 144);
        if (active != previousCount || h != previousHeight) {
            count = Component.literal(active + " / " + SolarArc.sites(h));
            previousHeight = h;
            previousCount = active;
        }
        if (watts != previousPower) {
            output = Component.literal(EngineeringUnits.power(watts));
            water = Component.literal(EngineeringUnits.flow(watts / SolarArc.J_PER_MB));
            previousPower = watts;
        }
        double angle = frame.phase() * Math.TAU;
        spriteAt(g, X - (int) Math.round(ORBIT * Math.sin(angle)) - 6,
                Y + (int) Math.round(ORBIT * Math.cos(angle)) - 6, Math.cos(angle) < 0 ? 0 : 13, 0, 13, 13);
        for (int ray = 0; ray < SolarArc.RAYS; ++ray) {
            for (int d = SolarArc.start(ray); d <= SolarArc.reach(SolarArc.HEIGHT, ray); ++d) {
                int x = X + PITCH * d * SolarArc.east(ray), y = Y + PITCH * d * SolarArc.south(ray);
                long site = SolarArc.bit(ray, d);
                boolean hot = (mask & site) != 0;
                int tile = d > SolarArc.reach(h, ray) ? ((field() & site) == 0 ? 0 : 5)
                        : !hot ? 1 : sun == 0 ? 5 : (pulse + d) % 9 < 2 ? 3 : 2;
                spriteAt(g, x - 2, y - 2, 28 + tile * 6, 0, 4, 5);
                if (hoverSite == site) {
                    g.fill(x - 2, y - 2, x + 2, y - 1, GOLD);
                    g.fill(x - 2, y + 1, x + 2, y + 2, GOLD);
                }
            }
        }
        g.fill(X - 2, Y - 2, X + 3, Y + 3, overKey(ARRAY) ? PAPER : watts > 0 ? GOLD : SILVER);
        g.fill(X - 1, Y - 1, X + 2, Y + 2, watts > 0 ? PAPER : INK);
        for (int i = 1; i <= SolarArc.HEIGHT; ++i) {
            int y = 47 + 14 * (4 - i);
            int shape = i < h ? 1 : i == h ? 2 : 0;
            spriteAt(g, 112, y, shape * 22, 14, 20, 14);
            if (overKey(i)) {
                g.fill(108, y + 2, 110, y + 12, GOLD);
                g.fill(134, y + 2, 136, y + 12, GOLD);
            }
        }
        if (overKey(REWIND)) g.fill(87, 106, 104, 121, GOLD);
        spriteAt(g, 88, 107, 0, 32, 15, 13);
        AfterglowPlate.shortcut(g, overKey(NIGHT));
        ProcessArt.text(g, count, 175, 48, 42, MINT);
        ProcessArt.text(g, output, 175, 65, 42, GOLD);
        ProcessArt.text(g, water, 175, 82, 42, WATER);
        // Four standard baths; a partially lit cell is an incomplete load.
        for (int i = 0; i < Electrical.CABLE_W / UNIT; ++i) {
            int fraction = Math.clamp(watts - i * UNIT, 0, UNIT);
            if (fraction == 0) break;
            int x = 143 + i * 15, n = Math.max(1, 6 * fraction / UNIT);
            g.fill(x, 110 - n, x + 8, 110, fraction == UNIT ? 0xff217c78 : 0xff9c6130);
            g.fill(x, 110 - n, x + 8, 111 - n, fraction == UNIT ? MINT : GOLD);
            int y = 109 - ((pulse + 2 * i) % n);
            if (y > 110 - n) g.fill(x + 4, y, x + 5, y + 1, PAPER);
        }
    }

    @Override void describeMode(ITooltipBuilder tip, boolean rain, Ratings readings) {
        tip.add(text(rain ? "grid.showers" : "grid.midday"));
        tip.add(text("grid.peak", EngineeringUnits.power(watts(field(), height(), light(.5, rain)))));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key = keyAt(x, y), h = height();
        long bit = underPointer(x, y);
        if (key == REWIND) tip.add(text("grid.reset"));
        else if (key == NIGHT) tip.add(text("grid.visit", Long.bitCount(field() & available(h))));
        else if (key == ARRAY) tip.add(text((field() & available(h)) == available(h) ? "grid.empty" : "grid.all"));
        else if (key >= 1 && key <= 4) {
            tip.add(text("grid.lift", key, key - 1));
            tip.add(text("grid.range", SolarArc.sites(key), SolarArc.reach(key, 0), SolarArc.reach(key, 1)));
        } else if (bit != 0) {
            int east = tile(x, X), south = tile(y, Y);
            int steps = Math.max(Math.abs(east), Math.abs(south));
            tip.add(text("grid.xy", east, south, steps));
            tip.add(tier(bit) > h ? text("grid.raise", tier(bit))
                    : text((bit & field()) != 0 ? "grid.erase" : "grid.paint"));
        } else if (x >= 138 && y >= 45 && y < 118) {
            int watts = powerAt(preview().frame(now()).phase());
            if (y < 61) tip.add(text("grid.range", SolarArc.sites(h), SolarArc.reach(h, 0), SolarArc.reach(h, 1)));
            else if (y < 78) {
                tip.add(text("grid.peak", EngineeringUnits.power(powerAt(.5))));
                tip.add(text("grid.limit", EngineeringUnits.power(SolarArc.MAX_W)));
            } else if (y < 95) tip.add(text("grid.drink", EngineeringUnits.flow(watts / SolarArc.J_PER_MB)));
            else tip.add(text("grid.baths", watts / UNIT, EngineeringUnits.power(watts % UNIT)));
        } else if (x < 105) tip.add(text("grid.dial"));
    }
}
