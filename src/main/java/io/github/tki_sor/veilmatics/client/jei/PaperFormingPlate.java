package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.ClayWorks;
import io.github.tki_sor.veilmatics.server.PaperMill;
import java.util.*;
import mezz.jei.api.gui.builder.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

/// The drawn section is the real stacking order: optional roll over the wire,
/// open receiving platen below. Alternate drying never changes the product.
final class PaperFormingPlate extends ProcessPlate {
  private static final String K="paper_floor.";
  private final boolean roller;
  static List<MachineRecipe> recipes(){return List.of(cardFor(false,false),cardFor(true,false),cardFor(false,true),cardFor(true,true));}
  static MachineRecipe cardFor(boolean bamboo,boolean roller){
    String id="paper_"+(bamboo?"bamboo":"cane")+(roller?"_rolled":"_air");
    var fixtures=new ArrayList<>(List.of(stack(LEFT,CLAY_WASHER_ITEM.get(),1),stack(TOP,FORMING_WIRE_ITEM.get(),1),stack(BOTTOM,FILTER_PLATEN_ITEM.get(),1)));
    if(roller)fixtures.add(stack(RIGHT,COUCH_ROLL_ITEM.get(),1));
    return card(MachineRecipe.Machine.CLAY_WASH,id,K+id,List.of(stack(REAR,bamboo?Items.BAMBOO:Items.SUGAR_CANE,bamboo?PaperMill.BAMBOO_COUNT:1)),List.copyOf(fixtures),
       List.of(stack(FRONT,Items.PAPER,1)),new ProcessStats(ProcessStats.Power.WHEEL,roller?2:1,3*ClayWorks.STEP,0),List.of(waterInput(PaperMill.WATER_MB)),
       text(K+(roller?"roller_rule":"sky_rule")),text(K+"shared"));
  }
  static boolean supports(MachineRecipe r){return r.id().getPath().startsWith("clay_floor/paper_");}
  private static boolean roller(MachineRecipe r){return r.id().getPath().endsWith("_rolled");}
  PaperFormingPlate(MachineRecipe r){super(r,null,new Track(39,92,128));roller=roller(r);}
  static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
    ProcessIndicators.stack(b,INPUT,r.inputs().getFirst(),9,42,text(K+"pulp"));
    ProcessLayout.liquid(b,r.liquids().getFirst(),bucket,"papermill_water",10,64,13,22).addRichTooltipCallback(ProcessLayout.hint(text(K+"water",PaperMill.WATER_MB)));
    ProcessIndicators.stack(b,OUTPUT,r.outputs().getFirst(),174,62,text(K+"output"));
    String[] hints={"pulp","mesh","outlet","roller_rule"};for(int i=0;i<r.kept().size();i++)ProcessIndicators.retained(b,r.kept().get(i),13+32*i,101,text(K+hints[i]));
  }
  static void paint(GuiGraphicsExtractor g,MachineRecipe r){
    // Cross-section, open felt deck on a dark lower outlet. Avoid an inventory of stand-ins.
    g.fill(2,20,202,88,0xff10242a);g.fill(43,50,161,66,0xff2c4144);
    g.fill(45,49,161,51,0xff92745a);g.fill(50,52,158,55,0xff576765);g.fill(54,55,155,58,0xff405253);
    for(int x=56;x<151;x+=8){g.fill(x,53,x+1,57,0xff6c7e77);}
    g.fill(56,66,61,77,0xff475657);g.fill(144,66,148,77,0xff475657);
    g.fill(136,70,166,73,0xff7a7567);g.fill(151,73,165,75,0xff475759);
    if(roller(r)){g.fill(75,39,79,51,0xff9a8167);g.fill(127,39,131,51,0xff9a8167);
      g.fill(73,36,134,39,0xff536367);g.fill(81,43,126,49,0xffa7ada0);g.fill(84,43,124,44,0xffc0c0a9);}
    else{g.fill(85,40,88,46,0xffb8a579);g.fill(98,37,101,43,0xffb8a579);g.fill(111,40,114,46,0xffb8a579);}
  }
  @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
    float t=f.phase();int left=55+Math.min(65,Math.round(68*t));int width=Math.min(43,4+Math.round(72*t));
    if(t<.76){int rgb=t<.29?0xff8b9e89:t<.53?0xffaeb8a1:0xffd3d1ab;
      g.fill(left,49-(t<.4?4:2),Math.min(153,left+width),49,rgb);}
    else{int at=141+Math.min(24,(int)((t-.76)*93));g.fill(at-5,69,at+7,71,0xffddd4b4);}
    ProcessArt.text(g,text(K+(roller?"roller_caption":"sky_caption")),104,23,126,SILVER);
    ProcessIndicators.rail(g,39,92,128,t,MINT);
  }
  @Override Component stage(double phase){return text(K+(phase<.28?"pulp":phase<.6?"mesh":phase<.77?(roller?"rolling":"drying"):"output"));}
  @Override Component inspectionLabel(double phase){return stage(phase);}
  @Override void describePosition(ITooltipBuilder tip,double phase){tip.add(stage(phase));}
  @Override void describeProcess(ITooltipBuilder tip,double x,double y){tip.add(text(K+(x<40?"water":roller?"roller_rule":"sky_rule"),PaperMill.WATER_MB));}
}
