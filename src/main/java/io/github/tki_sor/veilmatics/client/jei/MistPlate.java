package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.*;
import static io.github.tki_sor.veilmatics.simulation.MistTrial.*;
import static io.github.tki_sor.veilmatics.simulation.ProcessWater.*;

import io.github.tki_sor.veilmatics.client.jei.ServiceTag.Route;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.CondensingJacket;
import io.github.tki_sor.veilmatics.simulation.MistTrial;
import io.github.tki_sor.veilmatics.simulation.TowerHead;
import io.github.tki_sor.veilmatics.simulation.WetCurtain;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.Fluids;

/// A flush of the retained water is a debit. Only the heat the pump actually
/// removed lights a wet strip; the dry loss is the adjacent bronze trace.
final class MistPlate extends ProcessPlate {
    private static final Identifier VANES = texture("mist_vanes");
    private static final int LID = 0, SCALE = 1, RESET = 2;
    private static final int[] SCALES = {4 * BUCKET_MB, RESERVE_MB, TowerHead.MAX_MB};
    private static final List<ServiceTag> LINKS = List.of(Route.JACKET.at(169,25), Route.BUFFER.at(186,25));
    private static final Component OPEN = text("mist.open"), CLOSED = text("mist.shut");
    private MistTrial trial;
    private int grabbed, lastReading = -1;
    private Component amount, debit, cooling, air;

    MistPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("mist.trim"), text("mist.flush")), new Track(8,108,112), TICKS);
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        retained(builder, recipe.kept().getFirst(), 125, 24, text("mist.reservoir"));
        retained(builder, recipe.kept().get(1), 145, 24, text("mist.mount"));
        // Keep native JEI ingredient shortcuts on the droplet, off the draggable glass.
        ProcessLayout.medium(builder, Fluids.WATER, bucket, "mist", 126, 45, 12, 11, text("mist.reservoir"));
    }

    @Override List<ServiceTag> tags() { return LINKS; }

    /// A one-seat trial. Cabin heat and overhead reserve are copied, but
    /// other outlets, refills and reheaters are not part of this closed run.
    void seed(Setup source) {
        preview().settingAt(0, source.waterMb());
        preview().settingAt(1, source.floorMb());
        preview().settingAt(2, source.residualJ());
        preview().settingAt(3, source.drySteps());
        int top = Math.max(source.waterMb(), source.floorMb());
        setState(top <= SCALES[0] ? 0 : top <= SCALES[1] ? 1 : 2, source.blocked());
        selectUpgrade(source.flush());
    }

    private void setState(int size, boolean blocked) {
        preview().settingAt(4, size * 2 + (blocked ? 1 : 0));
    }

    int scale() { return preview().setting(4, 0) / 2; }
    int limit() { return SCALES[scale()]; }
    boolean blocked() { return (preview().setting(4, 0) & 1) != 0; }
    Setup setup() {
        return new Setup(preview().setting(0, 3 * BUCKET_MB), preview().setting(1, BUCKET_MB),
                preview().setting(2, 0), preview().setting(3, 4), blocked(), upgraded());
    }

    MistTrial run() {
        var current = setup();
        if (trial == null || !trial.setup().equals(current)) {
            trial = new MistTrial(current);
            air = text("mist.air", power(current.dryW()));
            lastReading = -1;
        }
        return trial;
    }

    @Override boolean regulator(double x, double y) {
        return inside(x,y,4,35,29,58) || inside(x,y,123,74,77,21);
    }
    @Override void beginAdjust(double x, double y) {
        grabbed = x > 100 ? 3 : x < 13 ? 1 : 0;
        adjust(x,y);
    }
    @Override void adjust(double x, double y) {
        if (grabbed == 3) {
            preview().settingAt(3, Math.clamp(Math.round((x-131) / 8), 0, DRY_STEPS));
            return;
        }
        int unit = grabbed == 1 ? BUCKET_MB : Math.max(1, limit() / 32);
        int value = Math.clamp(Math.round((86-y) * limit() / (48.0 * unit)), 0, limit()/unit) * unit;
        preview().settingAt(grabbed, grabbed == 1 ? Math.min(RESERVE_MB,value) : value);
    }

    @Override int keyAt(double x, double y) {
        if (inside(x,y,50,22,66,70) || inside(x,y,128,98,72,20)) return LID;
        if (inside(x,y,6,21,42,14)) return SCALE;
        if (inside(x,y,139,43,61,29)) return RESET;
        return -1;
    }
    @Override void pressKey(int key) {
        switch (key) {
            case LID -> setState(scale(),!blocked());
            case SCALE -> {
                setState((scale()+1) % SCALES.length,blocked());
                preview().settingAt(0, Math.min(limit(),setup().waterMb()));
                preview().settingAt(1, Math.min(limit(),setup().floorMb()));
            }
            case RESET -> seed(new Setup(3*BUCKET_MB, BUCKET_MB, 0, 4, false, false));
        }
    }

    @Override Component stage(double phase) {
        var sim = run();
        int tick = MistTrial.tick(phase);
        var point = sim.at(tick);
        return text(point.wet(tick) ? "mist.paid" : point.waiting() ? "mist.wait" : "mist.fan");
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var sim = run();
        int t = MistTrial.tick(frame.phase());
        var now = sim.at(t);
        if (lastReading != t) {
            amount = Component.literal(volume(now.waterMb()));
            debit = Component.literal(volume(now.sprayMb()));
            cooling = Component.literal(energy(now.wetJ()));
            lastReading = t;
        }
        int level = 86 - Math.round(48f * now.waterMb() / limit());
        g.fill(14,38,28,86,0xFF112733);
        if (level < 86) {
            g.fill(14,level,28,86,0xFF276985);
            g.fill(16,level,25,86,0xFF348FAC);
            g.fill(17,level,18,Math.min(86,level+13),0xFF68BDCA);
            g.fill(14,level,28,level+1,WATER);
        }
        int lock = 86 - Math.round(48f * sim.setup().protectedMb() / limit());
        g.fill(5,lock-2,12,lock+3,INK);
        g.fill(6,lock-1,12,lock+2,GOLD);
        for (int x=13; x<28; x+=4) g.fill(x,lock,x+2,lock+1,GOLD);
        if (now.heatJ() != 0) {
            int height = Math.clamp(Math.round(48f * now.heatJ() / Math.max(1,now.capacityJ())), 1, 48);
            g.fill(37,86-height,41,86,now.heatJ() > now.capacityJ() ? RED : 0xFFD37546);
            g.fill(38,86-height,39,86,GOLD);
        }
        ProcessArt.text(g, amount,27,24,40,overKey(SCALE) ? GOLD : WATER);
        if (blocked()) part(g,58,24,194,overKey(LID) ? 15 : 1,51,9);
        if (now.wet(t)) {
            int f = ((t - now.lastShot()) * 8 / WetCurtain.PERIOD) % 8;
            int u = (f%4)*48, v = (f/4)*32;
            int width = Math.clamp(Math.ceilDiv(now.lastDose()*7,WetCurtain.DOSE_MB),1,7);
            int first = ((7 - width) / 2) * 6;
            part(g,62+first,69,u+first,v,width*6,14);
            part(g,62,23,u,v+20,42,10);
            g.fill(48,74,56,77,0xFF327F9D);
            int x = 48 + f*3%7;
            g.fill(x,74,x+2,76,WATER);
        }
        if (overKey(LID)) g.fill(66,33,99,34,blocked() ? RED : MINT);
        ProcessArt.text(g, debit,169,47,57,overKey(RESET) ? PAPER : WATER);
        ProcessArt.text(g, cooling,169,60,57,overKey(RESET) ? PAPER : GOLD);
        ProcessArt.text(g, air,161,77,73,SILVER);
        int mark = 131 + Math.min(DRY_STEPS,sim.setup().drySteps()) * 8;
        g.fill(mark-2,85,mark+3,93,INK);
        g.fill(mark-1,86,mark+2,92,adjusting() && grabbed == 3 ? GOLD : MINT);
        chart(g, sim, t);
        for (int k=0; k<now.fired(); ++k) {
            int x = 133 + k*7;
            g.fill(x,103,x+3,113,0xFFBE683F);
            g.fill(x,103,x+3,108,GOLD);
        }
        ProcessArt.text(g,blocked() ? CLOSED : OPEN,179,104,35,
                overKey(LID) ? PAPER : blocked() ? RED : MINT);
    }

    private static void chart(GuiGraphicsExtractor g, MistTrial sim, int t) {
        // Group adjacent pixels at the same level. Show the final forecast
        // in low contrast while the bright marker follows the scrubber.
        int cursor = Math.round(112f*t/TICKS);
        int before = -1, start = 0, last = 0, peak = 0;
        for (int i=0; i<=TICKS; i++) peak = Math.max(peak, sim.at(i).heatJ());
        for (int i=0; i<=112; i++) {
            var p = sim.at(Math.round(i*TICKS/112f));
            int next = 111-Math.round(p.heatJ()*10f/Math.max(peak,1));
            int color = i <= cursor ? GOLD : 0xFF895335;
            if (before != -1 && (next != before || i == cursor+1)) {
                g.fill(8+start,before,8+i,before+1,i-1<=cursor ? GOLD : 0xFF895335);
                start = i;
            }
            if (p.sprayMb() != last) g.fill(8+i,113,10+i,116,i<=cursor ? WATER : 0xFF295A6C);
            if (i == 112) g.fill(8+start,next,9+i,next+1,color);
            before = next;
            last = p.sprayMb();
        }
        g.fill(8+cursor,99,9+cursor,117,PAPER);
    }
    private static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED,VANES,x,y,u,v,w,h,256,128);
    }

    private static void compare(ITooltipBuilder tip, MistTrial sim) {
        var normal = sim.setup().flush() ? sim.other() : sim.at(TICKS);
        var express = sim.setup().flush() ? sim.at(TICKS) : sim.other();
        tip.add(text("mist.result", text("mist.trim"),normal.fired(),volume(normal.sprayMb())));
        tip.add(text("mist.result", text("mist.flush"),express.fired(),volume(express.sprayMb())));
    }

    @Override void describeMode(ITooltipBuilder tip, boolean fast, Ratings ignored) {
        tip.add(text(fast ? "mist.express" : "mist.saving"));
        compare(tip,run());
    }
    @Override void describePosition(ITooltipBuilder tip, double phase) {
        var s = run().at(MistTrial.tick(phase));
        tip.add(text("mist.history",s.fired(),volume(s.sprayMb()),energy(s.heatJ())));
        tip.add(text("mist.share",energy(s.wetJ()),energy(s.airJ())));
    }
    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var src = run();
        if (regulator(x,y)) {
            if (x > 100) tip.add(text("mist.vents",power(src.setup().dryW())));
            else tip.add(text(x < 13 ? "mist.reserve" : "mist.level",
                    volume(x < 13 ? src.setup().protectedMb() : src.setup().waterMb())));
        } else if (keyAt(x,y) == LID) {
            tip.add(text(blocked() ? "mist.unseal" : "mist.seal"));
            tip.add(text("mist.rule"));
        } else if (keyAt(x,y) == SCALE) {
            tip.add(text("mist.range",volume(limit())));
        } else if (keyAt(x,y) == RESET) {
            compare(tip,src);
            tip.add(text("mist.reset"));
        } else if (x >= 33 && x < 49 && y >= 34 && y < 90) {
            tip.add(text("mist.carry",energy(src.setup().residualJ())));
        }
    }
}
