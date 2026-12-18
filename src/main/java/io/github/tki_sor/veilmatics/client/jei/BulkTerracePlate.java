package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.YardCascade;
import java.util.List;
import mezz.jei.api.gui.builder.*;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// A cross-section, not a second production recipe: the 16 approaching pieces
/// remain the same gravel. Raising a physical sill changes which bench gets it.
final class BulkTerracePlate extends ProcessPlate{
    static MachineRecipe recipe(){
        var P=MachineRecipe.Port.TOP;return MachineRecipes.card(MachineRecipe.Machine.WAREHOUSING,"stockyard_spillway","yard_weir.title",List.of(),List.of(
            stack(P,STOCKYARD_SPILLWAY_ITEM.get(),1),stack(P,STOCKYARD_APRON_ITEM.get(),1),stack(P,STOCKYARD_REVETMENT_ITEM.get(),1),
            stack(P,TOE_RECLAIMER_ITEM.get(),1)),List.of(),ProcessStats.unpowered(YardCascade.STEP_TICKS),text("yard_weir.rule"),text("yard_weir.drive"));
    }
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){for(int i=0;i<4;i++)b.addSlot(RecipeIngredientRole.CRAFTING_STATION,5+19*i,98).addItemStacks(r.kept().get(i).displayStacks());}
    static void paint(GuiGraphicsExtractor g,MachineRecipe r){
        // Long high bench, retaining wall and true lower apron, seen in section.
        g.fill(5,56,102,62,0xff48565a);g.fill(5,60,100,64,0xff26383e);g.fill(91,58,101,89,0xff465357);
        g.fill(101,84,199,90,0xff47585c);g.fill(101,89,199,92,0xff26383e);
        for(int x=11;x<91;x+=14)g.fill(x,61,x+1,64,0xff6b7777);
        for(int x=106;x<197;x+=15)g.fill(x,87,x+1,90,0xff687875);
    }
    BulkTerracePlate(MachineRecipe r){super(r,null,new Track(90,111,105));preview().cycleTicks(95,now());}
    private boolean high(){return preview().setting(0,0)==1;}
    @Override int keyAt(double x,double y){return ProcessIndicators.inside(x,y,78,21,48,25)?0:-1;}
    @Override void pressKey(int n){if(n==0){preview().settingAt(0,high()?0:1);preview().seek(0,now());}}
    @Override void describeProcess(ITooltipBuilder tips,double x,double y){
        if(keyAt(x,y)==0){tips.add(text("yard_weir.adjust"));tips.add(text("yard_weir.ledge",YardCascade.kept(0),YardCascade.kept(1)));}
        else if(y>=44&&y<93)tips.add(text("yard_weir.rule"));
    }
    private static void pile(GuiGraphicsExtractor g,int mid,int bottom,int count){
        for(int n=0;n<count;n++){
            // Layers of individually countable aggregate, stacking inward.
            int tier=n<8?0:n<14?1:2, col=n-(tier==0?0:tier==1?8:14);
            int x=mid+(tier*4)+col*7,y=bottom-tier*4;g.fill(x,y-4,x+7,y,0xff877f72);g.fill(x+1,y-4,x+5,y-3,0xffc3b9a5);g.fill(x+5,y-2,x+7,y,0xff635e57);
        }
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        int keep=YardCascade.kept(high()?1:0),n=Math.min(16,(int)(f.phase()*19)),top=Math.min(keep,n),down=n-top;
        if(high())g.fill(92,42,102,57,0xff657173);
        int lipY=high()?40:50;g.fill(88,lipY,106,lipY+4,0xffaa7958);g.fill(102,lipY+3,110,lipY+7,0xffbd865c);
        pile(g,24,56,top);
        // The low toe has drawn off each piece. Its receiving stock is
        // counted after delivery, not falsely presented as in-flight material.
        pile(g,130,84,down);
        if(!high()&&n>8&&f.phase()<.83){double k=(f.phase()*19)%1;int x=106+(int)(15*k),y=57+(int)(24*k*k);g.fill(x,y,x+3,y+3,0xffcbbda4);}
        ProcessArt.text(g,text("yard_weir.input",n),35,22,66,PAPER);
        g.fill(78,21,126,38,0xff293f44);g.fill(78,36,126,38,GOLD);
        ProcessArt.text(g,text(high()?"yard_weir.high":"yard_weir.low"),102,25,44,PAPER);
        ProcessArt.text(g,text("yard_weir.held",top),40,68,75,SILVER);ProcessArt.text(g,text("yard_weir.out",down),163,63,76,MINT);
    }
}
