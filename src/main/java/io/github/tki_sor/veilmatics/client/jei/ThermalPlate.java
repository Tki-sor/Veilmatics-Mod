package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.ThermalBench.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Liquid;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ThermalBench;
import io.github.tki_sor.veilmatics.simulation.Thermopile;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;

/// A differential generator with two sight glasses on the same graduated
/// scale. The parallel white notches are one quantity, in the ratio 4 : 1.
/// The head moves only when a circuit draws current from this charge.
final class ThermalPlate extends ProcessPlate {
    static final int STEEL = 0xFF455F68, BRASS = 0xFFBF7840, EDGE = 0xFF825034;
    static final int BED = 0xFF16262D, OIL = 0xFF071216, RUST = 0xFFA34122;
    private static final int COLD_HANDLE = 0, HOT_HANDLE = 1, BRUSH = 2;
    private static final int NEW = 0, LADLE = 1;
    private static final int BASE_TICKS = new ThermalBench(COLD, POT, 0, Thermopile.RATED_W).ticks(false);
    private int handle;

    static List<MachineRecipe> recipes() {
        var lava = new Liquid(RecipeIngredientRole.INPUT, Fluids.LAVA, POT);
        return List.of(
            MachineRecipes.card(Machine.THERMAL, "junction", "thermal.junction", List.of(),
                List.of(stack(Port.BOTTOM, ContentRegistry.THERMOPILE.get(), 1)), List.of(),
                new ProcessStats(ProcessStats.Power.GRID_OUT, Thermopile.FULL_J, BASE_TICKS, 0),
                List.of(MachineRecipes.waterInput(COLD), lava), text("thermal.rate"), text("thermal.drag")),
            MachineRecipes.card(Machine.THERMAL, "ladle", "thermal.ladle", List.of(),
                List.of(stack(Port.REAR, Items.CAULDRON, 1),
                        stack(Port.BOTTOM, ContentRegistry.LAVA_LADLE.get(), 1),
                        stack(Port.FRONT, ContentRegistry.FLUID_PIPE.get(), 1)),
                List.of(), ProcessStats.unpowered(14),
                List.of(lava, new Liquid(RecipeIngredientRole.OUTPUT, Fluids.LAVA, POT)),
                text("thermal.pour"), text("thermal.handles")));
    }

    static ProcessPlate make(MachineRecipe recipe) {
        return recipe.id().equals(Machine.THERMAL.recipeId("ladle")) ? new LadlePlate(recipe) : new ThermalPlate(recipe);
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        if (recipe.id().equals(Machine.THERMAL.recipeId("ladle"))) {
            LadlePlate.slots(builder, recipe, bucket);
            return;
        }
        ProcessLayout.liquid(builder, recipe.liquids().getFirst(), bucket, "water", 6, 24, 10, 12)
                .addRichTooltipCallback(ProcessLayout.hint(text("thermal.water")));
        ProcessLayout.liquid(builder, recipe.liquids().getLast(), bucket, "heat", 188, 24, 10, 12)
                .addRichTooltipCallback(ProcessLayout.hint(text("thermal.lava")));
        retained(builder, recipe.kept().getFirst(), 94, 61, text("thermal.rate"));
    }

    private ThermalPlate(MachineRecipe recipe) {
        super(recipe, new Modes(Component.literal("×1"), Component.literal("×" + QUICK)), new Track(55, 87, 94));
    }

    /// 0..3 hold the initial water, hot well, fractional carry and demand.
    /// The common JEI back stack keeps all four and the precise playhead.
    private ThermalBench trial() {
        var p = preview();
        return new ThermalBench(p.setting(0,COLD), p.setting(1,POT), p.setting(2,0),
                p.setting(3, Thermopile.RATED_W));
    }

    void seed(int water, int hot, int stored, int demand) {
        var charge = new ThermalBench(water, hot, stored, demand);
        preview().settingAt(0, charge.waterMb());
        preview().settingAt(1, charge.lavaMb());
        preview().settingAt(2, charge.storedJ());
        preview().settingAt(3, charge.watts());
        setCycle(true);
    }

    private void setCycle(boolean rewind) {
        var p = preview();
        var t = trial();
        long time = now();
        p.cycleTicks(t.ticks(upgraded()), time);
        if (rewind) {
            boolean play = !p.paused();
            p.seek(0, time);
            if (play) p.togglePause(time);
        }
        if (!t.active()) p.load(0, time);
    }

    @Override void selectUpgrade(boolean quick) {
        super.selectUpgrade(quick);
        setCycle(false);
    }

    @Override boolean regulator(double x, double y) {
        return y >= 40 && y <= 98 && (x < 40 || x > 164)
                || inside(x, y, 59, 21, 86, 33);
    }

    @Override void beginAdjust(double x, double y) {
        handle = x < 40 ? COLD_HANDLE : x > 164 ? HOT_HANDLE : BRUSH;
        adjust(x,y);
    }

    @Override void adjust(double x, double y) {
        var t = trial();
        if (handle == BRUSH) {
            int watts = Math.clamp((int) Math.round((x - 66) / 18), 0, 4) * Thermopile.RATED_W / 4;
            if (watts == t.watts()) return;
            preview().settingAt(3, watts);
            setCycle(false);
        } else {
            int step = Math.clamp((int)Math.round((94 - y) / 3), 0, 16);
            int amt = Math.round(step * (handle == COLD_HANDLE ? COLD : POT) / 16f);
            if (preview().setting(handle, handle == COLD_HANDLE ? COLD : POT) == amt) return;
            preview().settingAt(handle, amt);
            setCycle(true);
        }
    }

    @Override int keyAt(double x, double y) {
        return inside(x,y,3,103,43,16) ? NEW : inside(x,y,158,103,43,16) ? LADLE : -1;
    }

    @Override void pressKey(int key) {
        if (key == NEW) seed(COLD, POT, 0, Thermopile.RATED_W);
        else if (key == LADLE) {
            int hot = trial().at(preview().frame(now()).phase()).lavaMb();
            MachineBook.open(Machine.THERMAL.recipeId("ladle"), page -> {
                if (page instanceof LadlePlate lever) lever.seed(hot, 0);
            });
        }
    }

    @Override Component stage(double phase) {
        return Component.literal(EngineeringUnits.energy(trial().at(phase).reserveJ()));
    }

    @Override Component inspectionLabel(double phase) {
        var t = trial();
        return t.active() ? Component.literal(EngineeringUnits.duration(t.seconds() * phase)) : DASH;
    }

    @Override void describePosition(ITooltipBuilder tip, double phase) {
        var left = trial().at(phase);
        tip.add(text("thermal.left", EngineeringUnits.volume(left.waterMb()), EngineeringUnits.volume(left.lavaMb())));
        if (left.storedJ() > 0) tip.add(text("thermal.saved", EngineeringUnits.energy(left.storedJ())));
    }

    @Override void describeMode(ITooltipBuilder tip, boolean quick, Ratings ratings) {
        tip.add(text("thermal.speed"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        if (keyAt(x,y) == NEW) tip.add(text("thermal.new"));
        else if (keyAt(x,y) == LADLE) tip.add(text("thermal.from_pot"));
        else if (regulator(x,y)) {
            if (x >= 40 && x <= 164) tip.add(text("thermal.load"));
            else {
                var t = trial();
                tip.add(text("thermal.fill", EngineeringUnits.volume(x < 40 ? t.waterMb() : t.lavaMb())));
                int offset = t.lavaMb() * Thermopile.WATER_PER_LAVA - t.waterMb();
                if (offset != 0) tip.add(text(offset > 0 ? "thermal.need_water" : "thermal.need_lava",
                        EngineeringUnits.volume(offset > 0 ? offset : -offset / Thermopile.WATER_PER_LAVA)));
            }
        } else if (y > 89 && x > 45 && x < 159) {
            var t = trial();
            int watts = t.watts();
            if (t.active()) {
                tip.add(text("thermal.time", EngineeringUnits.energy(t.reserveJ()),
                        EngineeringUnits.power(watts), EngineeringUnits.duration(t.seconds())));
                double hotRate = (double)watts / Thermopile.J_PER_MB;
                tip.add(text("thermal.flows", EngineeringUnits.flow(hotRate*Thermopile.WATER_PER_LAVA),
                        EngineeringUnits.flow(hotRate)));
            } else tip.add(text(stateKey(t)));
        }
    }

    private static String stateKey(ThermalBench sample) {
        return sample.watts() == 0 ? "thermal.idle" : sample.lavaMb() == 0 ? "thermal.dry_hot" : "thermal.dry_cold";
    }

    // Two beds share the same drawn metalwork. Recesses are laid down below
    // JEI's slots; no decorative duplicate or second hit box covers an item.
    static void sheet(GuiGraphicsExtractor g, MachineRecipe recipe) {
        g.fill(0,0,204,122,INK);
        g.fill(1,19,203,121,BED);
        g.fill(2,20,202,21,0xFF314951);
        if (recipe.id().equals(Machine.THERMAL.recipeId("ladle"))) {
            LadlePlate.bed(g);
            return;
        }
        for (int left : new int[]{6,188}) {
            rim(g,left,24,10,12);
            int x = left == 6 ? 16 : 174;
            glassFrame(g,x,46,48);
            // Fixed bus and stacked hot/cold fins face the central junction.
            int sign = left == 6 ? 1 : -1;
            int bar = sign > 0 ? 31 : 117;
            g.fill(bar,64,bar+56,76,OIL);
            g.fill(bar,66,bar+56,74,sign > 0 ? 0xFF31697B : 0xFF894226);
            g.fill(bar,66,bar+56,67,sign > 0 ? WATER : GOLD);
            for (int i=0;i<7;i++) {
                int u = 99 - sign * (16 + 6*i);
                int inset = Math.abs(2-i);
                g.fill(u-1,56+inset,u+5,82-inset,OIL);
                g.fill(u,57+inset,u+4,80-inset,sign > 0 ? 0xFF387186 : 0xFFAC5134);
                g.fill(u,57+inset,u+1,77-inset,sign > 0 ? 0xFF7CC2D0 : 0xFFED944C);
                g.fill(u,57+inset,u+4,58+inset,sign > 0 ? 0xFFAEE1E0 : 0xFFF9C988);
            }
            g.fill(bar + (sign>0?3:49),62,bar+(sign>0?7:53),78,EDGE);
            g.fill(bar+(sign>0?3:49),62,bar+(sign>0?7:53),64,BRASS);
        }
        rim(g,94,61,16,16);
        for (int i=0;i<=16;i++) {
            int x = 66 + Math.round(4.5f*i);
            int y = arc(x);
            g.fill(x-1,y,x+1,y+(i%4==0?6:2), i%4==0?BRASS:STEEL);
        }
        g.fill(52,92,152,93,0xFF36535D);
        g.fill(51,94,153,117,OIL);
        g.fill(102,97,103,114,STEEL);
    }

    static void rim(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x-2,y-2,x+w+2,y+h+2,STEEL);
        g.fill(x-1,y-1,x+w+1,y+h+1,OIL);
        g.fill(x,y+h+1,x+w,y+h+2,0xFF698185);
    }

    static void glassFrame(GuiGraphicsExtractor g, int x, int y, int h) {
        g.fill(x-3,y-3,x+17,y+h+3,OIL);
        g.fill(x-2,y-1,x+16,y+h+1,STEEL);
        for (int edge=0;edge<2;edge++) {
            int v = edge == 0 ? y-5 : y+h;
            g.fill(x-4,v,x+18,v+5,EDGE);
            g.fill(x-4,v+1,x+18,v+3,BRASS);
            g.fill(x-2,v+1,x+2,v+2,PAPER);
            g.fill(x+13,v+1,x+16,v+4,0xFF73432B);
        }
    }

    static void pad(GuiGraphicsExtractor g, int x, int y, int w, Component title, boolean bright, int ink) {
        g.fill(x,y+1,x+w,y+15,OIL);
        g.fill(x+1,y,x+w-1,y+13,bright?0xFF456364:0xFF253D43);
        g.fill(x+1,y,x+w-1,y+1,bright?ink:STEEL);
        ProcessArt.text(g,title,x+w/2,y+3,w-4,bright?PAPER:ink);
    }

    private static int arc(int x) { return 23 + (x-102)*(x-102)/115; }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var t = trial();
        var left = t.at(frame.phase());
        gauge(g,16,46,48,left.waterMb(),COLD,t.waterMb());
        vessel(g,174,46,48,left.lavaMb(),POT,t.lavaMb(),true);
        ProcessArt.text(g, Component.literal(EngineeringUnits.volume(left.waterMb())),40,26,41,WATER);
        ProcessArt.text(g, Component.literal(EngineeringUnits.volume(left.lavaMb())),164,26,41,GOLD);

        // The white cursor moves with the limiting charge; liquid above
        // the paired level really is left behind when the run ends.
        int cap = Math.min(left.waterMb()/Thermopile.WATER_PER_LAVA, left.lavaMb());
        int y = 94 - Math.round(48f*cap / POT);
        for (int x : new int[]{8,190}) {
            g.fill(x-1,y-2,x+7,y+3,OIL);
            g.fill(x,y-1,x+6,y+2,left.reserveJ()>0?PAPER:RED);
            g.fill(x+(x<100?5:-1),y-2,x+(x<100?7:1),y+3,BRASS);
        }
        int u = 66 + Math.round(72f*t.watts()/Thermopile.RATED_W);
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(102,43);
        pose.rotate((float)Math.atan2(u-102,43-arc(u)));
        int len=(int)Math.round(Math.hypot(102-u,43-arc(u)));
        g.fill(-1,-len,1,1,PAPER);
        g.fill(-2,-len,2,-len+3,GOLD);
        pose.popMatrix();
        g.fill(99,40,105,45,EDGE);
        g.fill(100,40,104,43,GOLD);
        ProcessArt.text(g, Component.literal(EngineeringUnits.power(t.watts())),102,47,57,t.active()?MINT:SILVER);

        if (t.active() && left.reserveJ()>0) {
            for (int i=0;i<7;i++) {
                float turn = (float)(frame.phase()*t.seconds() * 2 - i*.13);
                if (turn - Math.floor(turn) > .24) continue;
                int x = 47 + i*6;
                g.fill(x,66,x+2,75,WATER);
                g.fill(202-x,66,204-x,75,GOLD);
            }
        }
        rail(g,55,87,94,frame.phase(),MINT);
        int color = t.active() ? PAPER : SILVER;
        ProcessArt.text(g,text("thermal.remaining"),76,96,45,SILVER);
        ProcessArt.text(g,Component.literal(EngineeringUnits.energy(left.reserveJ())),76,106,45,color);
        ProcessArt.text(g,text("thermal.support"),128,96,45,SILVER);
        ProcessArt.text(g, t.active() ? Component.literal(EngineeringUnits.duration(left.seconds())) : text(stateKey(t)),
                128,106,45,t.active()?MINT:GOLD);
        pad(g,3,104,43,text("thermal.refill"),overKey(NEW),WATER);
        pad(g,158,104,43,text("thermal.next"),overKey(LADLE),GOLD);
    }

    /// An enamelled thermal junction rather than a shrunken block item.
    static final class Mark implements IDrawable {
        @Override public int getWidth() { return 16; }
        @Override public int getHeight() { return 16; }
        @Override public void draw(GuiGraphicsExtractor g, int x, int y) {
            g.fill(x+1,y+7,x+15,y+13,OIL);
            g.fill(x+5,y+10,x+11,y+12,BRASS);
            for (int i=0;i<2;i++) {
                int a=x+1+10*i;
                g.fill(a-1,y+3,a+5,y+14,OIL);
                g.fill(a,y+4,a+4,y+13,i==0?0xFF397C97:RUST);
                g.fill(a,y+5,a+2,y+13,i==0?WATER:GOLD);
                g.fill(a,y+3,a+4,y+4,PAPER);
            }
            g.fill(x+8,y+1,x+10,y+5,PAPER);
            g.fill(x+7,y+3,x+9,y+6,PAPER);
            g.fill(x+6,y+5,x+10,y+7,PAPER);
            g.fill(x+7,y+7,x+9,y+9,PAPER);
        }
    }
}
