package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.processscene.ClayFloorExhibit;
import io.github.tki_sor.veilmatics.server.ClayWorks;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.gui.builder.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// The four real processing bills use one shaft stroke; the optional cutter
/// is a fitted component and never counted as a consumable.
final class ClayFloorPlate extends ProcessPlate {
    private static final String K="clay_floor.";
    private final boolean mud,wire;
    static List<MachineRecipe> recipes(){
        var all=new ArrayList<MachineRecipe>(4);
        for(boolean wet:new boolean[]{false,true})
            for(boolean cut:new boolean[]{false,true})all.add(recipe(wet,cut));
        return List.copyOf(all);
    }
    private static MachineRecipe recipe(boolean mud,boolean cut){
        var retained=new ArrayList<>(List.of(stack(LEFT,CLAY_WASHER_ITEM.get(),1),
                stack(TOP,SETTLING_BED_ITEM.get(),1),stack(BOTTOM,FILTER_PLATEN_ITEM.get(),1),
                stack(REAR,SHAFT_ITEM.get(),1)));
        if(cut)retained.add(stack(RIGHT,CLAY_CUTTER_ITEM.get(),1));
        String id="clay_"+(mud?"mud":"dirt")+(cut?"_cut":"");
        return card(MachineRecipe.Machine.CLAY_WASH,id,K+id,
                List.of(stack(REAR,mud?Items.MUD:Items.DIRT,1)),List.copyOf(retained),
                List.of(stack(FRONT,cut?Items.CLAY_BALL:Items.CLAY,cut?ClayWorks.PIECES:1)),
                new ProcessStats(ProcessStats.Power.WHEEL,1,ClayFloorExhibit.BATCH_TICKS,0),
                mud?List.of():List.of(waterInput(ClayWorks.WASH_MB)),
                rule(mud),text(K+(cut?"cutter":"platen")));
    }
    private static boolean wet(MachineRecipe r){return r.id().getPath().startsWith("clay_floor/clay_mud");}
    private static boolean split(MachineRecipe r){return r.id().getPath().endsWith("_cut");}
    private static Component rule(boolean wet){return wet?text(K+"wet"):text(K+"dry",ClayWorks.WASH_MB);}
    ClayFloorPlate(MachineRecipe r){super(r,null,new Track(42,91,124));mud=wet(r);wire=split(r);}
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        ProcessIndicators.stack(b,INPUT,r.inputs().getFirst(),12,43,rule(wet(r)));
        if(!wet(r))ProcessLayout.liquid(b,r.liquids().getFirst(),bucket,"sample_water",11,64,13,22)
                .addRichTooltipCallback(ProcessLayout.hint(rule(false)));
        ProcessIndicators.stack(b,OUTPUT,r.outputs().getFirst(),174,61,text(K+(split(r)?"cutter":"platen")));
        String[] hints={"feed","beds","platen","shaft_hint","cutter"};
        for(int i=0;i<r.kept().size();i++)ProcessIndicators.retained(b,r.kept().get(i),12+27*i,101,text(K+hints[i]));
    }
    static void paint(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(2,20,202,87,0xff162a32);
        g.fill(41,43,69,65,0xff475c60);g.fill(44,39,66,45,0xff8a6551);
        g.fill(68,47,124,54,0xff506260);g.fill(122,49,128,65,0xff617470);
        g.fill(124,62,161,68,0xff506260);g.fill(132,68,152,82,0xff40575e);
        g.fill(134,80,150,82,0xff9e765f);
        if(split(r)){g.fill(151,71,166,78,0xff926444);for(int x=154;x<165;x+=3)g.fill(x,71,x+1,77,0xffb7ae96);}
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        float phase=f.phase();
        if(!mud&&phase<.2f)g.fill(25,62,25+(int)(19*phase/.2f),64,0xff6ea3a2);
        int at=phase<.50f?72+(int)(49*phase/.50f):124+(int)(30*Math.min(1,(phase-.50f)/.38f));
        if(phase<.86f){
            int height=phase<.50f?49:64;
            g.fill(at,height,at+Math.max(3,(int)(phase*9)),height+2,phase>.53?0xffad8773:0xff7d6a63);
        }else if(wire){for(int i=0;i<4;i++)g.fill(157+3*i,78-(i%2)*2,159+3*i,80-(i%2)*2,0xff97a4a6);}
        else g.fill(154,74,161,80,0xff97a4a6);
        ProcessArt.text(g,rule(mud),107,24,122,SILVER);
        ProcessIndicators.rail(g,42,91,124,phase,MINT);
    }
    @Override Component stage(double p){return text(K+(p<.24?"charge":p<.69?"settle":"press"));}
    @Override Component inspectionLabel(double p){return stage(p);}
    @Override void describePosition(ITooltipBuilder tip,double p){tip.add(stage(p));tip.add(rule(mud));}
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){
        if(x<60)tip.add(rule(mud));
        else if(y<63)tip.add(text(K+"beds"));
        else tip.add(text(K+(wire?"cutter":"platen")));
    }
}
