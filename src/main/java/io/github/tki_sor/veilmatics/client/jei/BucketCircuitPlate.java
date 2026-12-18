package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.simulation.BucketCircuit;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// Section/elevation of one real chain. Both examples preserve the same pitch and
/// metre-per-second speed: adding rails affects first arrival, not steady throughput.
final class BucketCircuitPlate extends ProcessPlate {
    private static final String KEY="bucket_elevator.";
    private static final int NORTH=0xff364e5c, RIM=0xff70919a, COPPER=0xffc68654, ORE=0xffd9b08c, TEXT=0xffc8d8d4, MINT=0xff82beb5;
    private final BucketCircuit path;
    private final int unit;
    private final Component legend,arrival,cycle;
    BucketCircuitPlate(MachineRecipe recipe){
        super(recipe,null,new Track(99,109,85));path=new BucketCircuit(recipe.id().getPath().endsWith("_7")?7:4);
        unit=path.height()==4?11:8;
        legend=text(KEY+"rises",path.height());arrival=Component.literal(io.github.tki_sor.veilmatics.simulation.EngineeringUnits.duration(path.top()/20d));
        cycle=Component.literal(io.github.tki_sor.veilmatics.simulation.EngineeringUnits.energy(path.firstLoadWork()));
    }
    static MachineRecipe recipe(int rise){
        var c=new BucketCircuit(rise);var sample=rise==4?Items.RAW_IRON:Items.RAW_COPPER;
        return MachineRecipes.card(MachineRecipe.Machine.CONVEYING,"bucket_flight_"+rise,KEY+(rise==4?"short":"high"),
            List.of(stack(BOTTOM,sample,BucketCircuit.CAPACITY)),
            List.of(stack(BOTTOM,BUCKET_BOOT_ITEM.get(),1),stack(LEFT,BUCKET_CHAIN_SECTION_ITEM.get(),rise-1),stack(TOP,BUCKET_ELEVATOR_HEAD_ITEM.get(),1)),
            List.of(stack(TOP,sample,BucketCircuit.CAPACITY)),new ProcessStats(ProcessStats.Power.GRID_IN,c.firstLoadWork(),c.top(),0),
            text(KEY+"trip"),text(KEY+"feed"));
    }
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long unused){
        for(int i=0;i<3;i++)b.addSlot(CRAFTING_STATION,6+21*i,100).addItemStacks(r.kept().get(i).displayStacks());
        b.addSlot(INPUT,62,74).addItemStacks(r.inputs().getFirst().displayStacks()).addRichTooltipCallback(ProcessLayout.hint(text(KEY+"intake")));
        boolean tall=r.id().getPath().endsWith("_7");
        b.addSlot(OUTPUT,tall?55:151,tall?34:46).addItemStacks(r.outputs().getFirst().displayStacks()).addRichTooltipCallback(ProcessLayout.hint(text(KEY+"out")));
    }
    static void background(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(3,19,201,97,0xff152a34);
        for(int y=27;y<95;y+=13)for(int x=9;x<198;x+=13)g.fill(x,y,x+1,y+1,0xff233b46);
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        float phase=f.phase()*path.top();int h=path.height(),base=85,high=base-unit*h,x=111;
        g.fill(x-12,high-6,x+11,high+3,NORTH);
        g.fill(x-8,high-8,x+8,high-6,RIM);g.fill(x-13,base-2,x+13,base+5,NORTH);
        g.fill(x-12,base+3,x-8,base+5,RIM);g.fill(x+8,base+3,x+12,base+5,RIM);
        g.fill(x-10,high-1,x-7,base+2,RIM);g.fill(x+7,high-1,x+10,base+2,RIM);
        for(int i=0;i<h;i+=2){int yy=base-i*unit;g.fill(x-7,yy,x+8,yy+1,NORTH);}
        g.fill(79,82,x-11,85,NORTH);g.fill(81,81,x-10,82,COPPER);
        int e=high+2;for(int k=0;k<9;k++){int y=e+k,xx=h==7?x-14-3*k:x+11+3*k;g.fill(xx,y,xx+3,y+2,RIM);}
        for(int j=0;j<path.buckets();j++){
            var p=path.pose(phase+j*BucketCircuit.PITCH);
            int u=x+Math.round((p.x()-.5f)*22),v=base-Math.round((p.y()-.5f)*unit);
            boolean ascend=p.roll()<90||p.roll()>270;
            g.fill(u-3,v-1,u+3,v+2,ascend?0xff808f8d:0xff57717a);
            g.fill(u-2,v,u+2,v+1,0xff273d45);
            g.fill(u-3,v+(ascend?1:-2),u+3,v+(ascend?2:-1),COPPER);
            if(j==0&&phase<path.top()-.1f){g.fill(u-2,v-3,u+2,v-1,ORE);g.fill(u,v-4,u+2,v-3,ORE);}
        }
        for(int i=0;i<2;i++){int cy=i==0?high:base;g.fill(x-3,cy-3,x+3,cy+3,NORTH);g.fill(x-1,cy-1,x+1,cy+1,COPPER);}
        ProcessArt.text(g,legend,30,31,52,MINT);ProcessArt.text(g,arrival,30,50,50,TEXT);ProcessArt.text(g,cycle,30,64,50,TEXT);
        int x0=x-17;g.fill(x0,high,x0+1,base+1,RIM);g.fill(x0-2,high,x0+3,high+1,RIM);g.fill(x0-2,base,x0+3,base+1,RIM);
        ProcessIndicators.rail(g,99,109,85,f.phase(),MINT);
    }
    @Override Component stage(double t){return text(KEY+(t<.035?"intake":t<.94?"lift":"out"));}
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){
        if(y>=99)return;
        if(x<56){tip.add(text(KEY+"trip"));tip.add(text(KEY+"feed"));}
        else if(x<=127&&y>52)tip.add(text(KEY+"intake"));
        else tip.add(text(KEY+"out"));
    }
}
