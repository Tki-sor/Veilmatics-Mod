package io.github.tki_sor.veilmatics.client.jei;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import io.github.tki_sor.veilmatics.client.DynamoGallery;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.RotaryHall;
import java.util.*;
import mezz.jei.api.gui.builder.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.Item;
final class DynamoPlate extends ProcessPlate{
    private final DynamoGallery gallery;private final boolean works,switched;
    static MachineRecipe recipe(boolean large){
        var raw=RotaryHall.show(large).raw();java.util.function.ToIntFunction<Item> count=i->(int)raw.values().stream().filter(s->s.getBlock().asItem()==i).count();
        return card(MachineRecipe.Machine.STEAM_POWER,large?"rotary_generator":"rotary_motor",large?"rotary.alternator":"rotary.electric",List.of(),
          List.of(stack(REAR,DYNAMO_BEARING_ITEM.get(),1),stack(TOP,WOUND_YOKE_ITEM.get(),count.applyAsInt(WOUND_YOKE_ITEM.get())),stack(BOTTOM,FIELD_POLE_ITEM.get(),count.applyAsInt(FIELD_POLE_ITEM.get())),stack(FRONT,DYNAMO_BRUSH_ITEM.get(),1)),
          List.of(),ProcessStats.unpowered(100),text("rotary.return"),text("rotary.reversal"));
    }
    static MachineRecipe contactor(){
        return card(MachineRecipe.Machine.STEAM_POWER,"rotary_contactor","rotary.control",List.of(),
            List.of(stack(REAR,FIELD_CONTACTOR_ITEM.get(),1),stack(TOP,WOUND_YOKE_ITEM.get(),2),stack(BOTTOM,FIELD_POLE_ITEM.get(),4),stack(FRONT,SIGNAL_WIRE.get(),1)),
            List.of(),ProcessStats.unpowered(100),text("rotary.one_open"),text("rotary.bridge"));
    }
    static void slots(IRecipeLayoutBuilder b,MachineRecipe c,long k){int i=0;for(var v:c.kept())ProcessIndicators.retained(b,v,5,21+(i++)*23,text(c.id().getPath().endsWith("/rotary_contactor")?"rotary.one_open":"rotary.return"));}
    static void sheet(GuiGraphicsExtractor g,MachineRecipe c){g.fill(0,0,204,122,INK);g.fill(28,6,200,93,0xff182c35);g.fill(5,111,199,112,0xff30454b);}
    DynamoPlate(MachineRecipe r){super(r,null,new Track(42,96,121));works=r.id().getPath().endsWith("/rotary_generator");switched=r.id().getPath().endsWith("/rotary_contactor");gallery=switched?DynamoGallery.contactor():new DynamoGallery(works);}
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){gallery.panel(g,29,7,170,84,f.phase());ProcessIndicators.rail(g,42,96,121,f.phase(),works?MINT:GOLD);
        if(switched){ProcessArt.text(g,net.minecraft.network.chat.Component.translatable("jei.veilmatics.rotary.field_count",gallery.plant().plant().pairs().size(),2),114,107,164,PAPER);return;}ProcessArt.text(g,text(works?"rotary.recover":"rotary.drive"),114,107,164,PAPER);}
    @Override void describeProcess(ITooltipBuilder t,double x,double y){t.add(text(switched?"rotary.one_open":"rotary.return"));t.add(text(switched?"rotary.bridge":"rotary.reversal"));}
}
