package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.ProcessIndicators.retained;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.Expansion.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Stack;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.SteamTrial;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// On the same fire, blank the admission main or let the three wheels
/// expand the steam. Rated output stays fixed; the extra arc is extra time.
final class ImpulsePlate extends ProcessPlate {
    static final int VOID=0xff071015, STEEL=0xff425763, EDGE=0xff65828a, COPPER=0xffc07944;
    static final int SHADE=0xff673d2b, FACE=0xff233942, TRAY=0xff122027, WARM=0xffee9854;
    private static final int BRANCH=0, CHANGE=1;
    private static final int CY=68, CX=105;
    private static final Component POWER=Component.literal(EngineeringUnits.power(RATED_W));
    private static final Component HIGH=Component.literal(EngineeringUnits.energy(BATCH_J));
    private static final Component SMALL=Component.literal(EngineeringUnits.energy(Electrical.STEAM_BATCH_J));
    private static final Component WATER_CHARGE=Component.literal(EngineeringUnits.volume(ProcessWater.STEAM_MB));
    private static final Component OPEN=Component.literal(EngineeringUnits.duration(Electrical.seconds(SteamTrial.PEAK_TICKS)));
    private static final Component SHORT=Component.literal(EngineeringUnits.duration(Electrical.seconds(SteamTrial.BYPASS_TICKS)));

    static MachineRecipe card() {
        return MachineRecipes.card(Machine.STEAM_POWER,"expansion","expand.title",
                List.of(new Stack(Port.TOP,List.of(Items.COAL,Items.CHARCOAL),1)),
                List.of(stack(Port.BOTTOM,ContentRegistry.STEAM_GENERATOR_ITEM.get(),1),
                        stack(Port.REAR,ContentRegistry.STEAM_DUCT_ITEM.get(),1),
                        stack(Port.FRONT,ContentRegistry.IMPULSE_TURBINE_ITEM.get(),1)),
                List.of(),new ProcessStats(ProcessStats.Power.GRID_OUT,BATCH_J,SteamTrial.PEAK_TICKS,0),
                List.of(MachineRecipes.waterInput(ProcessWater.STEAM_MB)),text("expand.fresh"),text("expand.dial"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        ProcessIndicators.stack(builder,RecipeIngredientRole.INPUT,recipe.inputs().getFirst(),34,24);
        ProcessLayout.liquid(builder,recipe.liquids().getFirst(),bucket,"water",8,25,11,13)
                .addRichTooltipCallback(ProcessLayout.hint(text("expand.water")));
        retained(builder,recipe.kept().get(0),22,68,text("expand.boiler"));
        retained(builder,recipe.kept().get(1),54,44,text("expand.route"));
        retained(builder,recipe.kept().get(2),138,44,text("expand.engine"));
    }

    ImpulsePlate(MachineRecipe recipe) {
        super(recipe,new Modes(text("expand.main"),text("expand.pass")),new Dial(CX,CY,28),SteamTrial.BYPASS_TICKS);
    }

    static void well(GuiGraphicsExtractor g,int x,int y) {
        g.fill(x-2,y-2,x+18,y+18,STEEL);
        g.fill(x-1,y-1,x+17,y+17,VOID);
        g.fill(x+1,y+17,x+15,y+18,EDGE);
    }

    static void body(GuiGraphicsExtractor g) {
        g.fill(0,0,204,122,INK);
        g.fill(1,19,203,121,TRAY);
        g.fill(2,20,202,21,0xff2a414a);
    }

    static void sheet(GuiGraphicsExtractor g,MachineRecipe recipe) {
        body(g);
        // Drop legs. Neither the names nor the animated faces obscure JEI slots.
        g.fill(11,39,16,63,VOID);
        g.fill(12,39,15,63,0xff5085a0);
        g.fill(38,40,46,62,SHADE);
        g.fill(39,40,41,62,COPPER);
        g.fill(6,60,52,98,VOID);
        g.fill(8,61,50,97,STEEL);
        g.fill(11,58,47,60,COPPER);
        g.fill(16,56,42,58,GOLD);
        g.fill(10,63,48,96,FACE);
        for (int x=10;x<49;x+=35) g.fill(x,65,x+2,94,EDGE);
        g.fill(5,23,22,40,EDGE);
        g.fill(6,24,21,39,VOID);
        well(g,34,24);
        well(g,22,68);
        g.fill(48,64,170,74,VOID);
        g.fill(49,65,169,72,STEEL);
        g.fill(49,66,169,71,INK);
        well(g,54,44);
        well(g,138,44);
        g.fill(160,40,199,100,VOID);
        g.fill(162,42,197,98,FACE);
        g.fill(164,44,195,96,INK);
        for (int i=0;i<6;i++) {
            int u=166+5*i;
            g.fill(u,62,u+3,76,SHADE);
            g.fill(u,63,u+1,73,COPPER);
            g.fill(u,64,u+2,67,GOLD);
        }
        g.fill(14,98,44,100,STEEL);
        g.fill(160,98,200,100,STEEL);
    }

    /// Indexed rays rather than rotating the entire recipe, so that
    /// individual key points can also be sought with the common dial.
    private static int rx(double turns,int r) { return (int)Math.round(Math.sin(turns*Math.TAU)*r); }
    private static int ry(double turns,int r) { return -(int)Math.round(Math.cos(turns*Math.TAU)*r); }

    static void disk(GuiGraphicsExtractor g,int x,int y,int radius,int color) {
        int previous=-1,start=-radius;
        for (int v=-radius;v<=radius;v++) {
            int width=(int)Math.sqrt((radius+.25)*(radius+.25)-v*v);
            if (width!=previous) {
                if (v>start) g.fill(x-previous,y+start,x+previous+1,y+v,color);
                previous=width;
                start=v;
            }
        }
        g.fill(x-previous,y+start,x+previous+1,y+radius+1,color);
    }

    static void impeller(GuiGraphicsExtractor g,int x,int y,int radius,double phase,boolean live) {
        disk(g,x,y,radius,VOID);
        disk(g,x,y,radius-1,live?COPPER:STEEL);
        disk(g,x,y,radius-3,INK);
        int length=radius-4;
        for (int blade=0;blade<7;blade++) {
            double a=phase+blade/7.0;
            for(int j=2;j<length;j+=2) {
                double angle=a+(double)(j-2)*.045/length;
                int u=x+rx(angle,j), v=y+ry(angle,j);
                int color=!live?STEEL:j<length/2?COPPER:blade==0?MINT:GOLD;
                g.fill(u-1,v-1,u+2,v+2,color);
            }
        }
        disk(g,x,y,3,live?GOLD:EDGE);
        g.fill(x-1,y-1,x+2,y+2,INK);
    }

    static void wisp(GuiGraphicsExtractor g,int x,int y,int width,float phase) {
        if (width<2) return;
        for (int i=-1;i<4;i++) {
            int u=(int)(14*phase)+i*14;
            if (u>=width || u+8<=0) continue;
            g.fill(x+Math.max(0,u),y,x+Math.min(width,u+8),y+2,SILVER);
        }
    }

    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame frame) {
        float phase=frame.phase();
        boolean bypass=upgraded();
        double position=phase;
        int notches=(bypass?SteamTrial.BYPASS_TICKS:SteamTrial.PEAK_TICKS)*2/5;
        int strokes=Math.max(0,ADMISSIONS-(int)(phase*ADMISSIONS));
        for(int i=0;i<ADMISSIONS;i++) {
            int x=14+i*4;
            g.fill(x,88,x+3,94,i<strokes?COPPER:INK);
            if (i<strokes) g.fill(x,88,x+3,90,GOLD);
        }
        ProcessArt.text(g,WATER_CHARGE,17,45,26,WATER);
        // The bypass is a different continuous shaft, not a second source.
        int wire=bypass ? MINT : EDGE;
        g.fill(48,90,52,107,wire);
        g.fill(49,106,180,110,VOID);
        g.fill(49,107,180,109,wire);
        g.fill(178,98,181,109,wire);
        for (int i=0;i<4;i++) {
            int x=53+i*28;
            g.fill(x,104,x+3,112,bypass?GOLD:STEEL);
        }
        if (!bypass) {
            wisp(g,49,67,32,phase*8%1);
            g.fill(130,68,160,70,MINT);
        } else wisp(g,50,107,127,phase*8%1);
        disk(g,CX,CY,27,VOID);
        disk(g,CX,CY,25,FACE);
        for (int tick=0;tick<notches;tick++) {
            double turns=(double)tick/notches;
            int u=CX+rx(turns,23),v=CY+ry(turns,23);
            int color=turns<position?(tick>=32 ? MINT:GOLD):tick>=32 && !bypass ? 0xff426f68 : STEEL;
            g.fill(u-1,v-1,u+2,v+2,color);
            if (tick%8==0) {
                u=CX+rx(turns,26);
                v=CY+ry(turns,26);
                g.fill(u-1,v-1,u+2,v+2,PAPER);
            }
        }
        impeller(g,CX,CY,19,bypass?0:phase*3,!bypass);
        int u=CX+rx(position,23),v=CY+ry(position,23);
        g.fill(u-2,v-2,u+3,v+3,PAPER);
        ProcessArt.text(g,bypass?SHORT:OPEN,CX,25,43,bypass?GOLD:MINT);
        ProcessArt.text(g,POWER,179,48,32,PAPER);
        ProcessArt.text(g,bypass?SMALL:HIGH,179,81,36,bypass?GOLD:MINT);
        g.fill(133,76,158,90,overKey(CHANGE)?EDGE:FACE);
        ProcessIndicators.lever(g,137,77,bypass,overKey(CHANGE));
        g.fill(146,22,199,38,overKey(BRANCH)?0xff31504d:INK);
        g.fill(148,36,197,37,MINT);
        ProcessArt.text(g,text("expand.link"),172,25,49,MINT);
        ProcessArt.text(g,text(bypass?"expand.pass":"expand.main"),26,104,40,bypass?MINT:GOLD);
    }

    @Override int keyAt(double x,double y) {
        if (x>=146 && x<199 && y>=22 && y<38) return BRANCH;
        if (x>=133 && x<158 && y>=76 && y<90) return CHANGE;
        return -1;
    }

    @Override void pressKey(int key) {
        if (key==CHANGE) selectUpgrade(!upgraded());
        else if (key==BRANCH) MachineBook.open(Machine.STEAM_POWER.recipeId("header"));
    }

    @Override Component stage(double phase) {
        return Component.literal(EngineeringUnits.energy((upgraded()?Electrical.STEAM_BATCH_J:BATCH_J)*phase));
    }

    @Override void describeMode(ITooltipBuilder tip,boolean bypass,Ratings ignored) {
        tip.add(text(bypass?"expand.direct":"expand.fresh"));
    }

    @Override void describePosition(ITooltipBuilder tip,double phase) {
        tip.add(text("expand.dial"));
    }

    @Override void describeProcess(ITooltipBuilder tip,double x,double y) {
        if (keyAt(x,y)==BRANCH) tip.add(text("expand.reserve"));
        else if (keyAt(x,y)==CHANGE) tip.add(text("expand.swap"));
        else if (x<52) tip.add(text("expand.water"));
        else if (x>158) tip.add(text(upgraded()?"expand.direct":"expand.fresh"));
        else tip.add(text("expand.route"));
    }
}
