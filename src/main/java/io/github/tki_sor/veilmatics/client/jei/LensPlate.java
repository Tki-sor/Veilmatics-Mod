package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.GOLD;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.MINT;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.PAPER;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.SILVER;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;

/// A night shift cut down to one captured cell. Position and timing
/// are separate: the 6 + 4 + 6 route fits the real total reach exactly.
final class LensPlate extends ProcessPlate {
    static final Identifier PARTS = ProcessArt.texture("lunar_parts");
    private static final int PANE = 0, UPSTAIRS = 1, DOWNSTAIRS = 2, ROOM = 3;
    private static final int LILAC = 0xffd2c6ff, CUT = 0xffff9072, TICKS = MoonCycle.cellChargeTicks();
    private static final Component RANGE = Component.literal("6 + 4 + 6"),
            DELAY = Component.literal(EngineeringUnits.duration(Electrical.seconds(TICKS))),
            HOURS = Component.literal(MoonCycle.time(MoonCycle.OPEN) + "–" + MoonCycle.time(MoonCycle.CLOSE));
    private static final Component[] SCALE = new Component[MoonCycle.CAPACITY+1];
    static {
        for (int i = 0; i < SCALE.length; i++) SCALE[i] = Component.literal(i + "/" + MoonCycle.CAPACITY);
    }
    private static final Scrubber TUBE = new Scrubber() {
        @Override public boolean contains(double x, double y) {
            return x >= 169 && x < 196 && y >= 45 && y < 97;
        }
        @Override public double fraction(double x, double y) {
            return Math.clamp((95 - y) / 48, 0, 1);
        }
    };

    LensPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("luna.night"), text("luna.day")), TUBE, TICKS);
    }

    static MachineRecipe card() {
        return MachineRecipes.card(Machine.LUNAR, "periscope", "luna.path",
                List.of(), List.of(stack(Port.TOP, ContentRegistry.MOON_LENS_ITEM.get(), 2),
                        stack(Port.RIGHT, ContentRegistry.PRISM_MIRROR_ITEM.get(), 2),
                        stack(Port.LEFT, Items.GLASS, 1),
                        stack(Port.BOTTOM, ContentRegistry.MOON_INFUSER_ITEM.get(), 1)),
                List.of(), ProcessStats.unpowered(TICKS), text("luna.route"), text("luna.fold"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        retained(builder, recipe.kept().get(0), 7, 77, text("luna.route"));
        retained(builder, recipe.kept().get(1), 29, 77, text("luna.fold"));
        retained(builder, recipe.kept().get(2), 7, 99, text("luna.window"));
        retained(builder, recipe.kept().get(3), 29, 99, text("luna.jar"));
    }

    private boolean shut(int key) { return preview().setting(key, 0) != 0; }

    private String gap() {
        if (upgraded()) return "daybreak";
        if (shut(PANE)) return "tinted";
        if (shut(UPSTAIRS)) return "top";
        return shut(DOWNSTAIRS) ? "foot" : "collect";
    }

    @Override int keyAt(double x, double y) {
        if (Math.abs(x-54) <= 8 && Math.abs(y-44) <= 13) return PANE;
        if (Math.abs(x-84) <= 11 && Math.abs(y-44) <= 11) return UPSTAIRS;
        if (Math.abs(x-84) <= 11 && Math.abs(y-84) <= 11) return DOWNSTAIRS;
        return x >= 49 && x < 79 && y >= 89 && y < 117 ? ROOM : -1;
    }

    @Override void pressKey(int key) {
        if (key == ROOM) MachineBook.open(Machine.LUNAR.recipeId("carousel"));
        else {
            preview().settingAt(key, shut(key) ? 0 : 1);
            synchronizeLens();
        }
    }

    @Override void selectUpgrade(boolean advanced) {
        super.selectUpgrade(advanced);
        synchronizeLens();
    }

    private void synchronizeLens() {
        preview().load(gap().equals("collect") ? 100 : 0, now());
    }

    static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, w, h, 128, 96);
    }

    static void notch(GuiGraphicsExtractor g, int x, int y, int w, int h, int ink) {
        g.fill(x,y,x+5,y+1,ink);
        g.fill(x,y,x+1,y+4,ink);
        g.fill(x+w-5,y+h-1,x+w,y+h,ink);
        g.fill(x+w-1,y+h-4,x+w,y+h,ink);
    }

    private void joint(GuiGraphicsExtractor g, int key, int y) {
        part(g, 75, y-9, shut(key) ? 20 : 0, 51, 19, 19);
        if (overKey(key) || shut(key)) notch(g, 73, y-11, 23, 23, overKey(key) ? GOLD : CUT);
    }

    @Override Component stage(double phase) {
        return text("luna." + (phase >= 1 && !stalled() ? "ready" : gap()));
    }

    @Override Component displayTitle() { return stalled() ? stage(0) : super.displayTitle(); }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        if (upgraded()) part(g, 0, 19, 0, 0, 92, 47);
        if (upgraded()) {
            g.fill(81, 52, 88, 66, 0xff0a1019);
            g.fill(77, 52, 79, 66, 0xff3c3d60);
            g.fill(89, 52, 91, 66, 0xff3c3d60);
        }
        boolean aligned = !stalled();
        int trace = aligned ? 0xff8e87db : 0xff474758;
        int core = aligned ? LILAC : 0xff867d86;
        g.fill(33,43,76,46,trace);
        g.fill(83,52,86,77,trace);
        g.fill(92,83,136,86,trace);
        g.fill(33,44,76,45,core);
        g.fill(84,52,85,77,core);
        g.fill(92,84,136,85,core);
        part(g,49,33,shut(PANE) ? 57 : 41,49,11,23);
        if (shut(PANE) || overKey(PANE)) notch(g,47,31,15,27,overKey(PANE) ? GOLD : CUT);
        joint(g, UPSTAIRS, 44);
        joint(g, DOWNSTAIRS, 84);
        if (overKey(ROOM)) notch(g,49,90,25,26,GOLD);
        ProcessArt.text(g, RANGE, 129, 60, 52, PAPER);
        ProcessArt.text(g, HOURS, 103, 103, 43, upgraded() ? SILVER : LILAC);
        int n = Math.min(MoonCycle.CAPACITY, (int)(frame.phase()*MoonCycle.CAPACITY));
        for (int i = 0; i < n; i++) {
            int y = 90-6*i;
            g.fill(174,y,191,y+4,0xff7965b2);
            g.fill(174,y,191,y+1,LILAC);
            g.fill(175,y+1,178,y+3,aligned ? PAPER : LILAC);
        }
        ProcessArt.text(g, SCALE[n],182,33,24,LILAC);
        ProcessArt.text(g, DELAY,182,101,24,PAPER);
        if (!aligned || n == MoonCycle.CAPACITY) return;
        int d = (int)((frame.phase()*MoonCycle.CAPACITY-n)*160);
        int x = 24 + Math.min(60,d) + Math.max(d-100,0), y = 44 + Math.clamp(d-60,0,40);
        g.fill(x-3,y-1,x+4,y+2,0x805beeee);
        g.fill(x-1,y-2,x+2,y+3,0xa0fffcd1);
        g.fill(x-1,y-1,x+2,y+2,0xffffffff);
        g.fill(143,89,146,97,0xff9073bc);
        if (d > 124) g.fill(140,100,148,110,LILAC);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean day, Ratings rates) {
        tip.add(day ? text("luna.dead") : text("luna.hours", HOURS));
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        tip.add(text("luna.light", SCALE[(int)(phase*MoonCycle.CAPACITY)]));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        switch (keyAt(x,y)) {
            case ROOM -> tip.add(text("luna.to_wheel"));
            case PANE -> {
                tip.add(text(shut(PANE) ? "luna.unseal" : "luna.seal"));
                tip.add(text("luna.window"));
            }
            case UPSTAIRS, DOWNSTAIRS -> {
                tip.add(text(shut(keyAt(x,y)) ? "luna.straighten" : "luna.tilt"));
                tip.add(text("luna.fold"));
            }
            default -> tip.add(text(x < 45 ? "luna.route" : y < 75 ? "luna.fold" : "luna.jar"));
        }
    }
}
