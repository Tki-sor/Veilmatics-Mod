package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.*;
import static io.github.tki_sor.veilmatics.simulation.HeadDrop.*;
import static io.github.tki_sor.veilmatics.simulation.RunnerTrial.*;
import io.github.tki_sor.veilmatics.client.jei.ServiceTag.Route;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.RunnerTrial;
import io.github.tki_sor.veilmatics.simulation.TowerHead;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/// The two switches remove electrical demand without disconnecting the
/// hydraulic branch. Orange spill is unavailable for later use.
final class RunnerPlate extends ProcessPlate {
    private static final Identifier TEETH = texture("head_scoops");
    private static final List<ServiceTag> LINKS = List.of(Route.BUFFER.at(166,25), Route.ARCH.at(185,25));
    private static final int STOCK = 0, FLOOR = 1, RISE = 2, DROP = 3;
    private int handle;
    private RunnerTrial trial;
    private int last = -1;
    private Component stock, rise, head, throughput, output, held, pieces;

    RunnerPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("runner.drive"), text("runner.open")), new Track(103,107,92), PERIOD);
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        retained(builder,recipe.kept().get(0),100,24,text("runner.seat"));
        retained(builder,recipe.kept().get(1),120,24,text("runner.price"));
        retained(builder,recipe.kept().get(2),140,24,text("runner.load"));
    }

    @Override List<ServiceTag> tags() { return LINKS; }
    void start(int source, int floor, int delta16) {
        preview().settingAt(STOCK,source);
        preview().settingAt(FLOOR,floor);
        preview().settingAt(RISE,Math.max(0,BASE_DELTA - delta16));
        preview().settingAt(DROP,Math.max(0,delta16 - BASE_DELTA));
        selectUpgrade(false);
    }
    RunnerTrial run() {
        var seed = new Setup(preview().setting(STOCK,TowerHead.MAX_MB),preview().setting(FLOOR,0),
                BASE_DELTA+preview().setting(DROP,0)-preview().setting(RISE,0),upgraded());
        if (trial == null || !trial.settings().equals(seed)) {
            trial = new RunnerTrial(seed);
            last = -1;
            int offset = seed.delta16()-BASE_DELTA;
            rise = text(offset>0 ? "runner.drop" : "runner.rise",number(Math.abs(offset)/16.0));
        }
        return trial;
    }

    @Override boolean regulator(double x, double y) {
        return inside(x,y,5,32,32,57) || inside(x,y,39,37,49,70);
    }
    @Override void beginAdjust(double x, double y) {
        handle = x >= 39 ? RISE : x < 13 ? FLOOR : STOCK;
        adjust(x,y);
    }
    @Override void adjust(double x, double y) {
        int amount = handle == RISE ? 4*Math.clamp(Math.round((101-y)*.4),0,20)
                : 1000*Math.clamp(Math.round(84-y),0,handle == STOCK ? 48 : 16);
        preview().settingAt(handle,amount);
    }
    @Override int keyAt(double x, double y) {
        return inside(x,y,7,90,31,26) ? 0 : -1;
    }
    @Override void pressKey(int key) {
        if (key==0) start(TowerHead.MAX_MB,0,BASE_DELTA);
    }
    @Override Component stage(double phase) {
        var p = run().at(RunnerTrial.tick(phase));
        String state = p.leftMb() <= trial.settings().protectedMb() ? "dry"
                : p.headSteps()==0 ? "lost" : p.filledMb()==8000 ? "full"
                : p.spilledUnits()>0 ? "spill" : "work";
        return text("runner."+state);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var sim = run();
        var seed = sim.settings();
        int t = RunnerTrial.tick(frame.phase());
        int index = t / TICKS;
        var p = sim.at(t);
        if (last!=index) {
            last = index;
            stock = Component.literal(volume(p.leftMb()));
            head = text("runner.head", number(p.headSteps()*.25));
            output = text("runner.energy",energy(p.suppliedJ()));
            throughput = text("runner.amount",volume(p.totalMb()));
            held = Component.literal(energy(p.storeJ()));
            pieces = text("runner.plates",p.plates());
        }
        ProcessArt.text(g,stock,27,24,39,WATER);
        ProcessArt.text(g,head,70,24,43,p.headSteps()>0 ? MINT : RED);
        ProcessArt.text(g,rise,63,39,39,adjusting()&&handle==RISE ? GOLD : PAPER);
        int source = 84-Math.round(p.leftMb()/1000f);
        if (source<84) {
            g.fill(14,source,32,84,0xFF196387);
            g.fill(17,source,28,84,0xFF298BA9);
            g.fill(15,source,17,84,0xFF5ABECA);
            g.fill(14,source,32,source+1,WATER);
        }
        for(int y=44;y<=68;y+=8) g.fill(13,y,33,y+1,0xFF344D56);
        int floor=84-seed.protectedMb()/1000;
        g.fill(6,floor-1,14,floor+1,GOLD);
        for (int x=14;x<31;x+=4) g.fill(x,floor,x+2,floor+1,GOLD);
        int valve = Math.clamp(Math.round(101-preview().setting(RISE,0)*.625f),51,101);
        boolean active = p.movedMb()>0;
        for(int k=3;k>=0;k--) {
            int ink = switch (k) {
                case 3 -> 0xFF355362;
                case 2 -> 0xFF0D151D;
                case 1 -> active ? 0xFF268FA9 : 0xFF153447;
                default -> active ? 0xFF66C7D2 : 0xFF244353;
            };
            g.fill(36,101-k,50+k,102+k,ink);
            g.fill(49-k,valve-k,50+k,102+k,ink);
            g.fill(49-k,valve-k,77+k,valve+k+1,ink);
            g.fill(76-k,valve-k,77+k,102+k,ink);
            g.fill(76-k,101-k,91+k,102+k,ink);
            g.fill(90-k,79-k,91+k,102+k,ink);
            g.fill(90-k,79-k,100,80+k,ink);
        }
        g.fill(58,valve-4,68,valve+4,0xFF733924);
        g.fill(58,valve-4,68,valve-2,GOLD);
        g.fill(60,valve-1,66,valve+2,active ? WATER : INK);
        float progress = (float)(frame.phase()*PERIOD);
        float turn = (p.totalMb()-p.movedMb()*(1-Math.clamp((progress-t)/TICKS+(t%TICKS)/(float)TICKS,0f,1f)))/1000f;
        int f = Math.floorMod(Math.round(turn*16),16);
        g.blit(GuiPipeline.TEXTURED,TEETH,10,90,(f%4)*32+4,(f/4)*32+4,24,24,128,128);
        if (overKey(0)) g.fill(12,113,34,114,GOLD);
        for(int col=0;col<2;col++) {
            int x=104+col*19;
            int y = 70-Math.round(p.filledMb()*20f/8000);
            if(y<70){
                g.fill(x,y,x+11,70,0xFF257991);
                g.fill(x+2,y,x+4,70,0xFF43A2BA);
                g.fill(x,y,x+11,y+1,WATER);
            }
            g.fill(x+1,51,x+3,60,0xFFB67A4A);
            g.fill(x+8,51,x+10,60,0xFFB67A4A);
        }
        int charged = Math.ceilDiv(8*p.storeJ(),CAPACITY_J);
        for(int i=0;i<charged;i++)g.fill(103+4*i,84,106+4*i,90,GOLD);
        ProcessArt.text(g,throughput,170,46,55,WATER);
        ProcessArt.text(g,output,170,58,55,upgraded()?SILVER:MINT);
        ProcessArt.text(g,pieces,170,70,54,PAPER);
        ProcessArt.text(g,held,170,83,55,p.spilledUnits()>0?RED:GOLD);
        chart(g,sim,t);
    }

    private static void chart(GuiGraphicsExtractor g, RunnerTrial sim, int t) {
        int previous=0;
        for(int k=TICKS; k<=PERIOD; k+=TICKS) {
            var p=sim.at(k);
            int x=102+Math.round(92f*k/PERIOD);
            int h= Math.round(12f*p.storeJ()/CAPACITY_J);
            if(h>0)g.fill(x-3,112-h,x,112,k<=t?GOLD:0xFF704A35);
            if(p.movedMb()>0)g.fill(x-3,113,x,115,k<=t?WATER:0xFF285668);
            if(p.spilledUnits()>previous)g.fill(x-3,99,x,101,k<=t?RED:0xFF724337);
            previous=p.spilledUnits();
        }
        int tick=103+Math.round(92f*t/PERIOD);
        g.fill(tick,99,tick+1,116,PAPER);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean unplugged, Ratings ignored) {
        tip.add(text(unplugged ? "runner.idle" : "runner.load"));
        var sim=run();
        var p=sim.settings().unplugged()==unplugged ? sim.at(PERIOD) : sim.comparison();
        tip.add(text("runner.summary",volume(p.totalMb()),energy(p.suppliedJ()),energy(p.storeJ())));
        tip.add(text("runner.loss",energy(p.spilledUnits()/16.0),p.plates()));
    }
    @Override void describePosition(ITooltipBuilder tip, double phase) {
        var p=run().at(RunnerTrial.tick(phase));
        tip.add(text("runner.summary",volume(p.totalMb()),energy(p.suppliedJ()),energy(p.storeJ())));
        tip.add(text("runner.loss",energy(p.spilledUnits()/16.0),p.plates()));
    }
    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        var s=run().settings();
        if (keyAt(x,y)==0) {
            tip.add(text("runner.reset"));
        } else if (regulator(x,y)) {
            if (x>=39) {
                tip.add(text("runner.crest",number(preview().setting(RISE,0)/16.0)));
                if (preview().setting(DROP,0)>0)
                    tip.add(text("runner.primed",number(preview().setting(DROP,0)/16.0)));
                tip.add(text("runner.price"));
            } else tip.add(text(x<13?"runner.floor":"runner.level",
                    volume(x<13?s.protectedMb():s.sourceMb())));
        } else {
            tip.add(text("runner.seat"));
            tip.add(text("runner.load"));
        }
    }
}
