package io.github.tki_sor.veilmatics.client.jei;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.CenterLathe;
import java.util.List;
import mezz.jei.api.gui.builder.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/// A player can move all three fingers between the actual two cutting depths;
/// the same geometry classifier that seats a live roller decides whether it is usable.
final class CopyPassPlate extends ProcessPlate {
    static MachineRecipe tool(boolean groove){return MachineRecipes.card(MachineRecipe.Machine.GEARWORK,groove?"turn_grooved_die":"turn_beaded_die",groove?"copy_roll.groove":"copy_roll.bead",
        List.of(stack(LEFT,BENDING_ROLL_ITEM.get(),1)),List.of(stack(TOP,TURNING_HEADSTOCK_ITEM.get(),1),stack(REAR,TURNING_TAILSTOCK_ITEM.get(),1),stack(RIGHT,COPYING_STOP_ITEM.get(),3)),
        List.of(stack(FRONT,groove?GROOVED_FORM_ROLL_ITEM.get():BEADED_FORM_ROLL_ITEM.get(),1)),new ProcessStats(ProcessStats.Power.GRID_IN,14000,140,0),text("copy_roll.adjust"));}
    static MachineRecipe channel(){return MachineRecipes.card(MachineRecipe.Machine.ROLLING,"roll_wash_flumes","copy_roll.channel",
        List.of(stack(LEFT,IRON_PLATE.get(),1),stack(REAR,COPPER_STRIP.get(),2)),List.of(stack(TOP,BEADED_FORM_ROLL_ITEM.get(),1),stack(RIGHT,GROOVED_FORM_ROLL_ITEM.get(),2)),
        List.of(stack(FRONT,WASH_FLUME_ITEM.get(),1)),new ProcessStats(ProcessStats.Power.GRID_IN,1800,50,0),text("copy_roll.pair"));}
    static MachineRecipe track(){return MachineRecipes.card(MachineRecipe.Machine.ROLLING,"form_warehouse_tracks","copy_roll.track",
        List.of(stack(LEFT,STEEL_PLATE.get(),4),stack(REAR,IRON_PLATE.get(),2),stack(RIGHT,SHAFT_ITEM.get(),1)),List.of(stack(TOP,BEADED_FORM_ROLL_ITEM.get(),2),stack(RIGHT,GROOVED_FORM_ROLL_ITEM.get(),4)),
        List.of(stack(FRONT,WAREHOUSE_TRACK_ITEM.get(),4)),new ProcessStats(ProcessStats.Power.GRID_IN,4800,60,0),text("copy_roll.track_setup"));}
    private final boolean flume,groove,rail;
    CopyPassPlate(MachineRecipe r){super(r,null,new Track(42,105,120),r.stats().ticks());rail=r.id().getPath().endsWith("tracks");flume=rail||r.id().getPath().endsWith("flumes");groove=r.id().getPath().endsWith("grooved_die");}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){for(int i=0;i<r.inputs().size();i++)ProcessIndicators.stack(b,INPUT,r.inputs().get(i),9,41+i*21);ProcessIndicators.stack(b,OUTPUT,r.outputs().getFirst(),180,49);}
    static void background(GuiGraphicsExtractor g,MachineRecipe r){g.fill(0,19,204,120,0xff152932);}
    private int mask(){return preview().setting(0,groove?2:5);}
    private boolean good(){return flume||CenterLathe.profile(14|(mask()<<10))==(groove?CenterLathe.GROOVE:CenterLathe.RIB);}
    @Override int keyAt(double x,double y){if(flume||!ProcessIndicators.inside(x,y,61,37,80,32))return -1;return Math.clamp((int)((x-61)/27),0,2);}
    @Override void pressKey(int k){preview().settingAt(0,mask()^(1<<k));preview().load(good()?100:0,now());}
    @Override Component stage(double t){return text(rail?"copy_roll.pinning":flume?"copy_roll.drawing":good()?"copy_roll.turning":"copy_roll.nomatch");}
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        int ink=0xff81959c,shadow=0xff334955,metal=0xffbd906a; float t=good()?f.phase():0;
        if(!flume){g.fill(47,58,162,62,0xff819a9d);for(int i=0;i<3;i++){
            int x=61+27*i;boolean deep=(mask()&(1<<i))!=0;int radius=deep?4:8;
            g.fill(x,60-radius,x+27,60,ink);g.fill(x,60,x+27,60+radius,shadow);
            g.fill(x+10,34,x+15,deep?51:47,metal);g.fill(x+10,deep?50:46,x+15,deep?55:51,0xff76b3b4);}
            int tool=64+(int)(t*72);g.fill(tool,69,tool+4,76,metal);g.fill(52,76,153,79,shadow);
        }else if(rail){
            for(int x:new int[]{77,117}){
                g.fill(x-10,36,x+10,42,ink);g.fill(x-3,41,x+3,44,shadow);
                g.fill(x-10,62,x+10,68,ink);g.fill(x-3,62,x+3,64,0xff152932);
                int tip=44+Math.round(t*31);g.fill(x-3,44,x+3,tip,metal);}
            if(t>.46f){g.fill(77,52,117,54,ink);if(t>.77f)g.fill(77,68,117,70,ink);}
        }else{for(int[] q:new int[][]{{65,68},{139,68},{102,47}}){int x=q[0],y=q[1];g.fill(x-7,y-5,x+7,y+5,ink);g.fill(x-3,y-7,x+3,y+7,shadow);}
            int tip=63+(int)(85*t);g.fill(52,57,tip,60,metal);g.fill(136,59,156,62,ink);g.fill(136,55,140,60,ink);g.fill(152,55,156,60,ink);}
        ProcessIndicators.electric(g,8,22,54,rates().power(),false);ProcessArt.text(g,rates().duration(),170,28,52,SILVER);ProcessIndicators.rail(g,42,105,120,t,good()?MINT:GOLD);}
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){if(ProcessIndicators.inside(x,y,43,32,121,50))tip.add(text(rail?"copy_roll.track_setup":flume?"copy_roll.pair":"copy_roll.adjust"));}
}
