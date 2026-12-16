package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.ImpulsePlate.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.PressureBank;
import io.github.tki_sor.veilmatics.simulation.SteamTrial;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// The traces are the two actual turbine calls in each half-second.
/// A short trace is a partial delivery, not an all-or-nothing fault.
final class DrumPlate extends ProcessPlate {
    private static final int RETURN=0, VALVE=1, RESTORE=2;
    private static final int STEPS=SteamTrial.PEAK_WINDOWS, LEFT=12, PITCH=18;
    private static final int MAX=PressureBank.SLOTS;
    private static final int FULL=SteamTrial.initial(MAX).packed();
    private static final Component[] WATTS=new Component[2*PowerWindow.LINE_J/1000+1];
    private static final Component[] STORE=new Component[io.github.tki_sor.veilmatics.simulation.Expansion.BATCH_J/1000+1];
    static {
        for (int i=0;i<WATTS.length;i++) WATTS[i]=Component.literal(EngineeringUnits.power(Electrical.watts(i*1000,SteamTrial.PERIOD)));
        for (int i=0;i<STORE.length;i++) STORE[i]=Component.literal(EngineeringUnits.energy(i*1000));
    }
    private SteamTrial sample;

    static MachineRecipe card() {
        // This is a discharge test on a line that is already charged.
        // Its preparation belongs to the attached boiler, not a second fuel recipe.
        return MachineRecipes.card(Machine.STEAM_POWER,"header","peak.title",List.of(),List.of(
                stack(Port.TOP,ContentRegistry.STEAM_DRUM_ITEM.get(),1),
                stack(Port.LEFT,ContentRegistry.STEAM_GENERATOR_ITEM.get(),1),
                stack(Port.REAR,ContentRegistry.STEAM_DUCT_ITEM.get(),1),
                stack(Port.FRONT,ContentRegistry.IMPULSE_TURBINE_ITEM.get(),1),
                stack(Port.RIGHT,ContentRegistry.IMPULSE_TURBINE_ITEM.get(),1)),
                List.of(),ProcessStats.unpowered(SteamTrial.PEAK_TICKS),
                text("peak.equipment"),text("peak.balance"));
    }

    static void slots(IRecipeLayoutBuilder builder,MachineRecipe recipe,long bucket) {
        var parts=recipe.kept();
        retained(builder,parts.get(0),7,25,text("peak.tap"));
        retained(builder,parts.get(1),34,25,text("peak.boiler"));
        retained(builder,parts.get(2),61,25,text("peak.tee"));
        retained(builder,parts.get(3),178,28,text("peak.pair"));
        retained(builder,parts.get(4),178,63,text("peak.pair"));
    }

    private static final Scrubber TRACE=new Scrubber() {
        public boolean contains(double x,double y) { return x>=9 && x<195 && y>=88 && y<118; }
        public double fraction(double x,double y) { return Math.clamp((x-LEFT)/(PITCH*STEPS),0,1); }
    };

    DrumPlate(MachineRecipe recipe) {
        super(recipe,new Modes(text("peak.open"),text("peak.shut")),TRACE);
    }

    void snapshot(int packed,boolean locked) {
        preview().settingAt(1,PressureBank.read(packed).packed());
        preview().settingAt(0,preview().setting(1,FULL));
        selectUpgrade(locked);
    }

    private SteamTrial trial() {
        int packed=preview().setting(0,FULL);
        if (sample==null || !sample.fits(packed,!upgraded()))
            sample=new SteamTrial(PressureBank.read(packed),!upgraded());
        return sample;
    }

    @Override boolean regulator(double x,double y) { return x>=5 && x<40 && y>=45 && y<87; }
    @Override void adjust(double x,double y) {
        int count=Math.clamp((int)Math.round((82-y)/4.0),0,MAX);
        preview().settingAt(0,SteamTrial.initial(count).packed());
    }

    @Override int keyAt(double x,double y) {
        if (x>=43 && x<65 && y>=63 && y<84) return VALVE;
        if (x>=91 && x<116 && y>=20 && y<32) return RETURN;
        if (x>=25 && x<32 && y>=24 && y<43) return RESTORE;
        return -1;
    }

    @Override void pressKey(int key) {
        if (key==VALVE) selectUpgrade(!upgraded());
        else if (key==RETURN) MachineBook.open(Machine.STEAM_POWER.recipeId("expansion"));
        else if (key==RESTORE) preview().settingAt(0,preview().setting(1,FULL));
    }

    static void sheet(GuiGraphicsExtractor g,MachineRecipe recipe) {
        body(g);
        for (int x=7;x<=61;x+=27) well(g,x,25);
        // Accumulator posts, inlet from the boiler and a two-way trunk.
        g.fill(6,46,37,86,VOID);
        g.fill(8,48,11,84,STEEL);
        g.fill(31,48,34,84,STEEL);
        g.fill(6,46,37,49,COPPER);
        g.fill(7,46,36,47,GOLD);
        g.fill(6,82,37,86,COPPER);
        g.fill(6,82,37,83,GOLD);
        g.fill(38,44,47,59,SHADE);
        g.fill(40,44,45,59,INK);
        g.fill(39,52,89,60,STEEL);
        g.fill(40,54,85,58,INK);
        g.fill(35,69,88,77,STEEL);
        g.fill(35,71,85,75,INK);
        g.fill(82,33,90,80,STEEL);
        g.fill(84,35,88,79,INK);
        for (int y:new int[]{36,71}) {
            g.fill(87,y-3,131,y+4,STEEL);
            g.fill(86,y-1,131,y+2,INK);
            g.fill(146,y-3,180,y+4,STEEL);
            g.fill(146,y-1,180,y+2,INK);
            well(g,178,y-8);
        }
        g.fill(9,88,195,115,VOID);
    }

    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame frame) {
        var run=trial();
        var data=run.at(frame.phase());
        var bank=data.bank();
        float cursor=frame.phase()*STEPS;
        int index=Math.min(STEPS,(int)cursor);
        float step=cursor-index;

        for (int slot=0;slot<MAX;slot++) {
            int y=79-slot*4;
            int tint=slot>=bank.strokes()?FACE:bank.expanded(slot)?GOLD:SILVER;
            g.fill(12,y,30,y+3,tint);
            g.fill(13,y+1,29,y+3,slot>=bank.strokes()?TRAY:bank.expanded(slot)?COPPER:STEEL);
        }
        int mark=82-run.start().strokes()*4;
        g.fill(3,mark-1,10,mark+1,adjusting()?PAPER:MINT);
        g.fill(4,mark-2,7,mark+2,adjusting()?PAPER:MINT);
        int cap=82-bank.strokes()*4;
        g.fill(29,cap-1,36,cap+1,PAPER);
        g.fill(41,61,81,69,TRAY);
        ProcessArt.text(g,STORE[bank.energyJ()/1000],60,60,41,GOLD);
        if (data.live()) {
            g.fill(41,44,44,56,PAPER);
            wisp(g,42,55,45,step);
        }
        if (data.stored()) wisp(g,36,72,50,step);
        if (overKey(VALVE)) g.fill(44,66,64,82,EDGE);
        ProcessIndicators.lever(g,47,66,upgraded(),overKey(VALVE));
        g.fill(27,26,30,40,overKey(RESTORE)?GOLD:EDGE);
        g.fill(25,30,32,35,overKey(RESTORE)?PAPER:COPPER);
        g.fill(100,48,181,60,INK);
        g.fill(102,49,105,59,overKey(RETURN)?PAPER:GOLD);
        ProcessArt.text(g,WATTS[(data.aJ()+data.bJ())/1000],130,49,47,MINT);
        ProcessArt.text(g,Component.literal(EngineeringUnits.duration(Electrical.seconds(run.bothTicks()))),165,49,29,GOLD);

        for(int line=0;line<2;line++) {
            int y=36+35*line;
            int source=line==0?data.valveA():data.valveB();
            int paid=line==0?data.aJ():data.bJ();
            int color=source==SteamTrial.PRESSED?PAPER:source==SteamTrial.DRAWN?GOLD:STEEL;
            if (source!=0) {
                int origin=source==SteamTrial.PRESSED?55:72;
                g.fill(85,Math.min(origin,y),87,Math.max(origin,y)+1,color);
                wisp(g,88,y,36,step);
            }
            int previous=0;
            for (int t=0;t<index;t++) previous+=line==0?run.trace(t).aJ():run.trace(t).bJ();
            double turns=(previous+paid*step)/(2.0*PowerWindow.LINE_J);
            impeller(g,135,y,12,turns,paid>0);
            g.fill(149,y-5,176,y+6,INK);
            ProcessArt.text(g,WATTS[paid/1000],162,y-4,27,paid>0?MINT:EDGE);
        }
        int selected=overKey(RETURN)?PAPER:EDGE;
        g.fill(92,21,115,30,TRAY);
        g.fill(95,25,111,27,selected);
        g.fill(94,24,97,28,selected);
        g.fill(96,22,98,30,selected);

        for (int k=0;k<STEPS;k++) {
            int x=LEFT+k*PITCH;
            var pair=run.trace(k);
            g.fill(x,90,x+PITCH-1,107,k==index?FACE:TRAY);
            for (int branch=0;branch<2;branch++) {
                int cost=branch==0?pair.aJ():pair.bJ();
                int valve=branch==0?pair.valveA():pair.valveB();
                int y=98+8*branch;
                int ink=cost==0?SHADE:valve==SteamTrial.DRAWN?GOLD:valve==SteamTrial.PRESSED?SILVER:MINT;
                int amount=Math.max(1,Math.ceilDiv(7*cost,PowerWindow.LINE_J));
                g.fill(x+1,y-amount,x+PITCH-2,y,ink);
            }
        }
        ProcessIndicators.rail(g,LEFT,110,PITCH*STEPS,frame.phase(),MINT);
        for(int n=0;n<=5;n++) {
            int x=LEFT+n*PITCH*2;
            g.fill(x,115,x+1,118,EDGE);
        }
    }

    @Override Component stage(double phase) { return Component.literal(EngineeringUnits.power(trial().at(phase).watts())); }
    @Override void describeMode(ITooltipBuilder tip,boolean isolated,Ratings rates) {
        tip.add(text(isolated?"peak.cut":"peak.tap"));
    }
    @Override void describePosition(ITooltipBuilder tip,double phase) {
        tip.add(text("peak.legend"));
        var data=trial().at(phase);
        tip.add(text("peak.pair_load",EngineeringUnits.power(Electrical.watts(data.aJ(),SteamTrial.PERIOD)),
                EngineeringUnits.power(Electrical.watts(data.bJ(),SteamTrial.PERIOD))));
        tip.add(text("peak.stock",EngineeringUnits.energy(data.reserveJ()),EngineeringUnits.energy(data.carriedJ())));
    }

    @Override void describeProcess(ITooltipBuilder tip,double x,double y) {
        int key=keyAt(x,y);
        if (key==RESTORE) tip.add(text("peak.restore"));
        else if (key==RETURN) tip.add(text("peak.link"));
        else if (key==VALVE) tip.add(text("peak.valve"));
        else if (regulator(x,y)) {
            tip.add(text("peak.initial",EngineeringUnits.energy(trial().start().energyJ())));
            tip.add(text("peak.drag"));

        } else {
            tip.add(text("peak.duration",EngineeringUnits.duration(Electrical.seconds(trial().bothTicks()))));
            tip.add(text("peak.total",EngineeringUnits.energy(trial().totalJ())));
            tip.add(text("peak.balance"));
        }
    }
}
