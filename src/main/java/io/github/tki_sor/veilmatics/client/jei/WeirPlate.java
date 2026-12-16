package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.inside;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.*;
import static io.github.tki_sor.veilmatics.simulation.HeadDrop.*;
import static io.github.tki_sor.veilmatics.simulation.WeirTrial.*;
import io.github.tki_sor.veilmatics.client.jei.ServiceTag.Route;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.WeirTrial;
import io.github.tki_sor.veilmatics.simulation.WeirBalance;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// The two sight glasses are actual volumes. The upper and lower halves
/// of the strip are amounts delivered during each half-second, not totals.
final class WeirPlate extends ProcessPlate {
    private static final List<ServiceTag> LINKS = List.of(Route.BUFFER.at(166,25), Route.RUNNER.at(185,25));
    private static final int MARK = 0, STARTING_WATER = 1;
    private static final List<Component> DETENTS = List.of(Component.literal("¼ B"),
            Component.literal("1 B"), Component.literal("2 B"), Component.literal("4 B"));
    private WeirTrial trial;
    private int last = -1;
    private Component source, blue, amber, first, lastDraw;

    WeirPlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("weir.level"), text("weir.rise")), new Track(12,107,180), PERIOD);
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        retained(builder,recipe.kept().get(0),7,23,text("weir.reservoir"));
        retained(builder,recipe.kept().get(1),27,23,text("weir.rule"));
        retained(builder,recipe.kept().get(2),47,23,text("weir.cells"));
    }

    @Override List<ServiceTag> tags() { return LINKS; }

    void start(int mark) {
        preview().settingAt(MARK,mark);
        preview().settingAt(STARTING_WATER,DEFAULT_MB);
        selectUpgrade(false);
    }

    WeirTrial run() {
        Setup seed = new Setup(preview().setting(MARK,1), preview().setting(STARTING_WATER,DEFAULT_MB), upgraded());
        if (trial == null || !trial.settings().equals(seed)) {
            trial = new WeirTrial(seed);
            last = -1;
        }
        return trial;
    }

    @Override boolean regulator(double x, double y) { return inside(x,y,5,48,25,43); }
    @Override void beginAdjust(double x, double y) { adjust(x,y); }
    @Override void adjust(double x, double y) {
        preview().settingAt(STARTING_WATER,125*Math.clamp(Math.round(85-y),0,32));
    }
    @Override int keyAt(double x, double y) {
        if (inside(x,y,67,22,96,18)) return Math.min(WeirBalance.LAST,(int)(x-67)/24);
        return inside(x,y,82,42,40,15) ? 4 : -1;
    }
    @Override void pressKey(int key) {
        if (key==4) start(1);
        else if (key>=0 && key<=WeirBalance.LAST) preview().settingAt(MARK,key);
    }

    @Override Component stage(double phase) {
        var p = run().at(WeirTrial.tick(phase));
        String status = p.full() ? "full" : p.primary()>0 && p.overflow()>0 ? "both"
                : p.overflow()>0 ? "amber" : p.cut() ? "cut" : p.blue()<trial.settings().target() ? "blue" : "top";
        return text("weir."+status);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        var sim=run();
        var seed=sim.settings();
        int t=WeirTrial.tick(frame.phase());
        int index=t/TICKS;
        var p=sim.at(t);
        if(last!=index) {
            last=index;
            source=Component.literal(volume(p.source()));
            blue=Component.literal(volume(p.blue()));
            amber=Component.literal(volume(p.amber()));
            first=Component.literal("+"+volume(p.primary()));
            lastDraw=Component.literal("+"+volume(p.overflow()));
        }
        for(int key=0;key<=WeirBalance.LAST;key++) {
            int x=67+24*key;
            boolean active=seed.mark()==key;
            if(active || overKey(key)) g.fill(x+2,35,x+21,37,active ? MINT : GOLD);
            ProcessArt.text(g,DETENTS.get(key),x+11,26,21,active ? MINT : overKey(key) ? GOLD : SILVER);
        }
        ProcessArt.text(g,source,102,45,36,overKey(4) ? GOLD : WATER);
        ProcessArt.text(g,blue,55,46,47,MINT);
        ProcessArt.text(g,amber,148,46,47,GOLD);
        ProcessArt.text(g,first,55,77,47,p.primary()>0 ? PAPER : SILVER);
        ProcessArt.text(g,lastDraw,148,77,47,p.overflow()>0 ? PAPER : SILVER);
        glass(g,11,p.blue());
        glass(g,178,p.amber());
        int seat=85-seed.target()/125;
        g.fill(5,seat,25,seat+1,MINT);
        g.fill(5,seat-1,10,seat+2,MINT);
        int initial=85-seed.initial()/125;
        g.fill(24,initial-1,30,initial+2,adjusting() ? PAPER : GOLD);
        int lever=78-seed.mark()*6;
        g.fill(95,lever,109,lever+3,0xFF854428);
        g.fill(95,lever,109,lever+1,GOLD);
        int beat=(int)Math.floor(frame.phase()*PERIOD*2)%20;
        path(g,false,p.primary(),beat);
        path(g,true,p.overflow(),beat);
        if(seed.raised()) {
            int color=p.cut()? RED:GOLD;
            for(int n=0;n<3;n++) {
                int x=139+6*n;
                g.fill(x,65-2*n,x+1,68-2*n,color);
                g.fill(x,65-2*n,x+7,66-2*n,color);
            }
            if(p.cut()) g.fill(157,58,159,73,RED);
        }
        for(int k=1;k<=PERIOD/TICKS;k++) {
            var point=sim.at(k*TICKS);
            int x=12+9*k;
            int above=Math.ceilDiv(point.primary()*8,STROKE_MB);
            int below=Math.ceilDiv(point.overflow()*8,STROKE_MB);
            if(above>0)g.fill(x-7,107-above,x,107,k<=index?MINT:0xFF254D52);
            if(below>0)g.fill(x-7,108,x,108+below,k<=index?GOLD:0xFF573C30);
        }
        int cursor=12+Math.round(180f*t/PERIOD);
        g.fill(cursor,98,cursor+1,117,PAPER);
    }

    private static void glass(GuiGraphicsExtractor g,int x,int water) {
        int y=85-Math.ceilDiv(water,125);
        if(y<85) {
            g.fill(x,y,x+15,85,0xFF216488);
            g.fill(x,y,x+15,y+1,WATER);
            g.fill(x+1,y,x+3,85,0xFF418DA2);
        }
        for(int mark=0;mark<=4;mark++) g.fill(x+11,85-mark*8,x+15,86-mark*8,SILVER);
    }

    private static void path(GuiGraphicsExtractor g,boolean right,int amount,int beat) {
        if(amount<=0)return;
        int height=Math.ceilDiv(amount*15,STROKE_MB);
        int lip=right?105:89;
        g.fill(lip,77-height,lip+10,77,0xFF17658C);
        g.fill(lip,77-height,lip+10,78-height,WATER);
        int x=right?118:36;
        g.fill(x,64,x+50,68,0xFF227BA1);
        int width=2+height/3;
        for(int i=beat;i<50;i+=20) {
            int end=Math.min(50,i+width);
            int left=right?x+i:x+50-end;
            g.fill(left,64,left+end-i,66,WATER);
        }
    }

    @Override void describeMode(ITooltipBuilder tip, boolean raised, Ratings ignored) {
        tip.add(text(raised ? "weir.high" : "weir.low"));
        var sim=run();
        Point p=sim.settings().raised()==raised ? sim.at(PERIOD) : sim.comparison();
        tip.add(text("weir.summary",volume(p.spent()),volume(p.blue()),volume(p.amber())));
    }
    @Override void describePosition(ITooltipBuilder tip, double phase) {
        var p=run().at(WeirTrial.tick(phase));
        tip.add(text("weir.shot",volume(p.primary()),volume(p.overflow())));
        tip.add(text("weir.summary",volume(p.spent()),volume(p.blue()),volume(p.amber())));
    }
    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        int key=keyAt(x,y);
        if(key==4) tip.add(text("weir.reset"));
        else if(key>=0) tip.add(text("weir.detent",volume(WeirBalance.setting(key))));
        else if(regulator(x,y))tip.add(text("weir.start",volume(run().settings().initial())));
        else {
            tip.add(text("weir.rule"));
            tip.add(text("weir.setup"));
        }
    }
}
