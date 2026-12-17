package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.AlternatorBlock;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/// The two banks are independently removable. A lone pole stays copper but
/// the matching rotor does not contribute power; the wattmeter reads the pairs.
final class AlternatorPlate extends ProcessPlate {
    private static final int CY=63, BASE_X=54, PITCH=29;
    private static final int CU=0xffa35f40, EDGE=0xffe8a56d, IRON=0xff637d84, SHADE=0xff334f59, DARK=0xff101e26;
    private static final String POLES="dynamo.parts";
    static MachineRecipe card(){
        return MachineRecipes.card(Machine.STEAM_POWER,"shaft_alternator","alternator.title",List.of(),List.of(
            stack(Port.REAR,STEAM_ENGINE_ITEM.get(),1),stack(Port.TOP,ROTOR_BED_ITEM.get(),4),
            stack(Port.LEFT,FIELD_COIL_ITEM.get(),4),stack(Port.FRONT,SHAFT_ALTERNATOR_ITEM.get(),1)),List.of(),
            ProcessStats.unpowered(40),text("alternator.fit"),text("alternator.frac"));
    }
    static void slots(IRecipeLayoutBuilder b,MachineRecipe card,long bucket){
        for(int i=0;i<4;i++){
            var slot=ProcessIndicators.stack(b,CRAFTING_STATION,card.kept().get(i),7,26+i*24,text(i==2?"alternator.fit":"alternator.frac"));
            if(i==2)slot.setSlotName(POLES);
        }
    }
    static void sheet(GuiGraphicsExtractor g,MachineRecipe recipe){
        ImpulsePlate.body(g);for(int n=0;n<4;n++)ImpulsePlate.well(g,7,26+n*24);
        g.fill(32,CY-2,179,CY+3,IRON);g.fill(32,CY-1,179,CY,0xffb1c0b8);
        g.fill(172,53,186,74,SHADE);g.fill(175,57,188,70,IRON);g.fill(185,60,196,65,CU);
    }
    AlternatorPlate(MachineRecipe r){super(r,null,new Dial(177,CY,11),40);}
    int bits(){return preview().setting(0,51);}
    @Override int keyAt(double x,double y){
        int row=y>=31&&y<=49?0:y>=76&&y<=94?1:-1;
        if(row<0)return -1;
        for(int n=0;n<4;n++)if(Math.abs(x-(BASE_X+n*PITCH))<=10)return row*4+n;
        return -1;
    }
    @Override void pressKey(int k){if(k>=0&&k<8)preview().settingAt(0,bits()^(1<<k));}
    @Override boolean adjustable(IRecipeSlotDrawable slot){return POLES.equals(slot.getSlotName().orElse(""));}
    @Override void displayOrder(IRecipeSlotDrawable slot){
        int n=Integer.bitCount(bits());var stack=slot.getDisplayedItemStack().orElse(ItemStack.EMPTY);
        if(!stack.isEmpty() && stack.getCount()==n)return;
        slot.clearDisplayOverrides();slot.createDisplayOverrides().add(n==0?ItemStack.EMPTY:new ItemStack(FIELD_COIL_ITEM.get(),n));
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame frame){
        int bits=bits(),pairs=bits&(bits>>4)&15;
        for(int i=0;i<4;i++){
            int cx=BASE_X+i*PITCH;
            for(int row=0;row<2;row++){
                int y=row==0?40:85;boolean on=(bits&(1<<(row*4+i)))!=0,highlight=overKey(row*4+i);
                g.fill(cx-9,y-4,cx+10,y+5,highlight?EDGE:SHADE);
                g.fill(cx-7,y-3,cx+8,y+4,on?CU:DARK);
                if(on){for(int k=0;k<4;k++)g.fill(cx-6+k*4,y-3,cx-5+k*4,y+3,EDGE);g.fill(cx-5,row==0?45:75,cx+6,row==0?48:80,IRON);}
                else{g.fill(cx-2,y,cx+3,y+1,IRON);g.fill(cx,y-2,cx+1,y+3,IRON);}
            }
            boolean live=(pairs&(1<<i))!=0;
            g.fill(cx-8,CY-7,cx+9,CY+7,SHADE);g.fill(cx-7,CY-6,cx+8,CY+5,IRON);
            int offset=live?(int)(frame.phase()*21)%7:1;
            for(int k=-1;k<3;k++){int x=cx-7+k*7+offset;if(x>=cx-7&&x<cx+6)g.fill(x,CY-5,x+2,CY+4,live?EDGE:SHADE);}
            g.fill(cx-9,CY+8,cx+10,CY+10,live?MINT:SHADE);
        }
        int watts=Integer.bitCount(pairs)*AlternatorBlock.PAIR_W;
        ProcessArt.text(g,Component.literal(EngineeringUnits.power(watts)),120,103,75,watts>0?MINT:IRON);
    }
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){tip.add(text(keyAt(x,y)>=0?"alternator.fit":"alternator.frac"));}
}
