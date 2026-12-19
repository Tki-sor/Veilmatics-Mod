package io.github.tki_sor.veilmatics.client.processscene;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.MetalworkExhibit;
import io.github.tki_sor.veilmatics.client.WorkshopMotion;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

/// A representative shop assembly, not a substitute for the selected recipe's ingredient/energy page.
public final class MetalworkBench extends BenchScreen {
    private enum Example { ROLLS, WIND, PAYOFF }
    private static Example example(Identifier id){
        if(id==null || !Veilmatics.MOD_ID.equals(id.getNamespace()))return null;
        return switch(id.getPath()){
            case "rolling/iron","rolling/plate","rolling/coil" -> Example.ROLLS;
            case "wirework/coil" -> Example.WIND;
            case "wirework/ingot","wirework/strip","wirework/payoff" -> Example.PAYOFF;
            default -> null;
        };
    }
    public static boolean supports(Identifier id){return example(id)!=null;}
    public static Screen create(Screen parent,Identifier id){return new MetalworkBench(parent,example(id));}
    private static ItemStack subject(Example e){return (switch(e){
        case ROLLS -> ROLL_STAND_ITEM.get(); case WIND -> WINDING_HEAD_ITEM.get(); case PAYOFF -> STRIP_PAYOFF_ITEM.get();
    }).getDefaultInstance();}
    private final MetalworkExhibit exhibit;
    private final ItemStack[] flow;
    private final int span;
    private MetalworkBench(Screen parent,Example e){
        super(parent,subject(e).getHoverName(),0,25,e==Example.ROLLS?GREEN:COPPER);
        exhibit=new MetalworkExhibit(subject(e));home(exhibit.yaw(),exhibit.pitch());
        flow=switch(e){
            case ROLLS -> new ItemStack[]{new ItemStack(Items.IRON_INGOT),new ItemStack(IRON_BLANK.get()),new ItemStack(IRON_PLATE.get())};
            case WIND -> new ItemStack[]{new ItemStack(COPPER_WIRE.get(),2),new ItemStack(MOTOR_COIL.get())};
            case PAYOFF -> new ItemStack[]{new ItemStack(COPPER_STRIP.get()),new ItemStack(COPPER_WIRE.get(),2),new ItemStack(MOTOR_COIL.get())};
        };
        span=switch(e){case ROLLS -> 80;case WIND -> 10;case PAYOFF -> 20;};
        if(WorkshopMotion.reduced())seek(.55);
    }
    @Override void controls(){}
    @Override int steps(){return span==80?5:2;}
    @Override double seconds(){return span/20.;}
    @Override float fit(){return exhibit.fit(frame.width(),frame.height(),yaw,pitch);}
    @Override BenchRenderer.Subject model(){float tick=Math.min(Math.nextDown((float)span),(float)(phase*span));return c->exhibit.draw(c,tick);}
    @Override void details(GuiGraphicsExtractor g,BenchProjection lens){
        int top=toolY()+4, left=split+5;
        label(g,left,top,dock-9,word("original"),STEEL);
        int stride=Math.clamp((room()-23)/flow.length,21,34);
        for(int i=0;i<flow.length;i++){
            int line=top+13+i*stride;
            if(line+17>foot-30)break;
            var stack=flow[i];g.item(stack,left,line);
            g.itemDecorations(font,stack,left,line);
            label(g,left+19,line+4,dock-29,stack.getHoverName(),i+1==flow.length?GREEN:INK);
            if(i+1<flow.length&&stride>=26)g.fill(left+7,line+17,left+8,line+stride-1,RIM);
        }
    }
}
