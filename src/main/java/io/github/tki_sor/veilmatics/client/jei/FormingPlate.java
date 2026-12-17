package io.github.tki_sor.veilmatics.client.jei;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.SwageBlock;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
final class FormingPlate extends ProcessPlate {
    private final boolean copper;
    static MachineRecipe recipe(boolean iron) {
        var die=iron?SwageBlock.Die.IRON:SwageBlock.Die.COPPER;
        return MachineRecipes.card(Machine.MINING,iron?"form_blank":"form_strip",iron?"forming.blank":"forming.strip",
                List.of(stack(Port.REAR,die.grain,SwageBlock.PIECES)),
                List.of(stack(Port.FRONT,SWAGE_MILL_ITEM.get(),1),stack(Port.BOTTOM,FORMING_DIE_ITEM.get(),1)),
                List.of(stack(Port.RIGHT,die.product(true),1)),
                new ProcessStats(ProcessStats.Power.GRID_IN,SwageBlock.WORK_J+SwageBlock.FORM_J,3*SwageBlock.CYCLE,0),text("forming.mount"));
    }
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket) {
        ProcessIndicators.stack(b,INPUT,r.inputs().getFirst(),10,47);
        ProcessIndicators.stack(b,OUTPUT,r.outputs().getFirst(),180,47);
        ProcessIndicators.retained(b,r.kept().get(0),44,79,text("forming.ram"));
        ProcessIndicators.retained(b,r.kept().get(1),117,79,text("forming.mount"));
    }
    static void paint(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(40,32,91,70,INK);g.fill(44,36,87,65,0xff34505d);g.fill(40,65,167,70,0xff52646a);
        g.fill(92,61,161,65,0xff906045);g.fill(109,35,120,63,0xff394e54);g.fill(148,35,156,63,0xff394e54);
        g.fill(107,30,159,37,0xff976947);g.fill(118,57,151,60,0xffaa8062);
    }
    FormingPlate(MachineRecipe r){super(r,null,new Track(60,113,99));copper=r.id().getPath().endsWith("strip");}
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){
        if(ProcessIndicators.inside(x,y,105,29,52,37))tip.add(text("forming.mount"));
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        float p=f.phase();int metal=copper?0xffe09761:0xffb2c5cb, y=38+(int)(13*Math.max(0,1-Math.abs(p-.58f)*6));
        for(int i=0;i<9&&p<.6f;i++){
            int x=48+i%3*7+(int)(Math.clamp((p-.13f)*3,0,1)*(75-i%3*5));
            int a=43+i/3*6+(int)(Math.clamp((p-.13f)*3,0,1)*(10-i/3*5));g.fill(x,a,x+3,a+2,metal);
        }
        g.fill(128,36,134,y,0xff8c9896);g.fill(119,y,144,y+4,0xffa87853);
        if(p>.6f){int x=123+(int)((p-.6f)*88);g.fill(x,54,x+13,57,metal);}
        ProcessArt.text(g,rates().power(),61,102,37,GOLD);ProcessArt.text(g,rates().duration(),127,102,44,SILVER);
        ProcessIndicators.rail(g,60,113,99,p,MINT);
    }
}
