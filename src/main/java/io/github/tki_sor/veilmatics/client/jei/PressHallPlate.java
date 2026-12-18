package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.*;

import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Mode;
import io.github.tki_sor.veilmatics.client.PressHallExhibit;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.server.PressDieWork;
import io.github.tki_sor.veilmatics.server.PressHallController;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.List;
import java.util.Locale;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;

/// Press cards describe real parts and material transactions. The orbiting
/// specimen is a legal layout, not an alternative production algorithm.
final class PressHallPlate extends ProcessPlate {
    private static final String K="press_hall.";
    private static final ScreenRectangle SCOPE=new ScreenRectangle(46,21,112,67);
    private final PressHallExhibit[] shapes=new PressHallExhibit[PressHallExhibit.PORTAL_CROWN+1];
    private final BenchRenderer.Models models=new BenchRenderer.Models();
    private Mode view=Mode.FORMED;
    private int shape;
    private final boolean broad;
    PressHallPlate(MachineRecipe r){
        super(r,null,new Track(46,117,112));
        broad=r.id().getPath().endsWith("hall_crown");
        shape=broad?PressHallExhibit.PORTAL_CROWN:PressHallExhibit.PORTAL_FIRST;
    }
    static List<MachineRecipe> cards(){return List.of(cardFor(PressDieWork.FLAT),cardFor(PressDieWork.CROWN));}
    private static MachineRecipe cardFor(PressDieWork job){
        boolean wide=job==PressDieWork.CROWN;
        var supplied=job.lot().stream().map(i->stack(LEFT,i,1)).toList();
        var tool=wide?List.of(stack(REAR,HALL_PRESS_BED_ITEM.get(),1),stack(TOP,FORMING_DIE_ITEM.get(),1)):
                List.of(stack(REAR,HALL_PRESS_BED_ITEM.get(),1));
        int cost=job.workJ(3), period=Math.ceilDiv(cost,PressHallController.BAY_J_PER_WINDOW)*PowerWindow.TICKS;
        return card(MachineRecipe.Machine.PRESS,wide?"hall_crown":"hall_plate",K+(wide?"crown":"flat"),supplied,tool,
                List.of(stack(RIGHT,job.product(),job.count())),new ProcessStats(ProcessStats.Power.GRID_IN,cost,period,0),
                text(K+"sample"),text(K+(wide?"wide_clearance":"stock_in")));
    }
    static void paint(GuiGraphicsExtractor g,MachineRecipe unused){
        g.fill(0,0,204,122,0xff12232b);
        g.fill(1,19,203,92,0xff182b33);
        g.fill(165,21,196,65,0xff0d1920);
        g.fill(4,92,200,93,0xff31535e);
        g.fill(4,112,200,122,0xff0f1e24);
    }
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long unused){
        for(int i=0;i<r.inputs().size();i++)b.addSlot(INPUT,9,23+i*21).addItemStacks(r.inputs().get(i).displayStacks());
        b.addSlot(OUTPUT,176,42).addItemStacks(r.outputs().getFirst().displayStacks());
        for(int i=0;i<r.kept().size();i++)b.addSlot(CRAFTING_STATION,165+i*19,73).addItemStacks(r.kept().get(i).displayStacks());
    }
    @Override int keyAt(double x,double y){return y>=94&&y<109?(x>=9&&x<94?0:x>=103&&x<194?1:-1):-1;}
    @Override void pressKey(int key){
        if(key==0){
            if(!broad)shape=shape+1>=PressHallExhibit.OPTIONS?PressHallExhibit.PORTAL_FIRST:shape+1;
        }else if(key==1)view=view.next();
    }
    void inspectPortal(int example){
        if(!broad&&example>=0&&example<PressHallExhibit.OPTIONS-PressHallExhibit.PORTAL_FIRST){
            shape=PressHallExhibit.PORTAL_FIRST+example;
            view=Mode.FORMED;
        }
    }
    private PressHallExhibit model(){
        if(shapes[shape]==null)shapes[shape]=new PressHallExhibit(shape);
        return shapes[shape];
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        var h=model();
        g.fill(45,20,159,89,0xff223e48);g.fill(46,21,158,88,0xff12232b);
        float yaw=140,pitch=28;
        double az=Math.toRadians(yaw), incl=Math.toRadians(pitch);
        double w=h.width*Math.abs(Math.cos(az))+h.depth*Math.abs(Math.sin(az));
        double d=h.depth*Math.abs(Math.cos(az))+h.width*Math.abs(Math.sin(az));
        double maxH=h.height*Math.cos(incl)+d*Math.sin(incl);
        float fit=(float)(.94*Math.min(SCOPE.width()/w,SCOPE.height()/maxH));
        if(view==Mode.EXPLODED)fit*=.82f;
        // JEI recipes are drawn in local coordinates, but a picture-in-picture
        // viewport is submitted to the host screen, not through that local matrix.
        var viewport=SCOPE.transformMaxBounds(g.pose());
        float pixels=Math.min((float)viewport.width()/SCOPE.width(),(float)viewport.height()/SCOPE.height());
        if(pixels>0)g.submitPictureInPictureRenderState(new BenchRenderer.View(viewport,yaw,pitch,fit*pixels,
                c->h.draw(models.current()?models.on(c):c,view,f.phase(),broad)));
        g.fill(9,94,94,109,overKey(0)?0xff355253:0xff273c44);
        g.fill(103,94,194,109,overKey(1)?0xff355253:0xff273c44);
        ProcessArt.text(g,text(K+"layout."+shape),51,98,78,PAPER);
        ProcessArt.text(g,text(K+view.name().toLowerCase(Locale.ROOT)),149,98,82,PAPER);
        ProcessIndicators.rail(g,46,117,112,f.phase(),MINT);
    }
    @Override void describeProcess(ITooltipBuilder t,double x,double y){
        switch(keyAt(x,y)){
            case 0 -> t.add(text(K+"choose",model().stations()));
            case 1 -> t.add(text(K+"switch_view"));
            default -> {
                if(x>158)t.add(text(K+"out"));
                else if(x<46)t.add(text(K+(broad?"wide_clearance":"stock_in")));
                else {
                    t.add(text(K+"sample"));
                    String label=shape==PressHallExhibit.PORTAL_CROWN?"crown_portal_energy":
                        model().sharedDrive()?"common_energy":"energy";
                    t.add(text(K+label,EngineeringUnits.energy(model().work(broad))));
                }
            }
        }
    }
}
