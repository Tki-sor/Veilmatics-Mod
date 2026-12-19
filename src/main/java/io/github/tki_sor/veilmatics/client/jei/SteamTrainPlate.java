package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.*;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Mode;
import io.github.tki_sor.veilmatics.client.SteamTrainPreview;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.SteamTrainDrawings;
import io.github.tki_sor.veilmatics.server.SteamTrainDrawings.Arrangement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import net.minecraft.client.gui.GuiGraphicsExtractor;

final class SteamTrainPlate extends ProcessPlate {
    private final SteamTrainPreview view;
    private Mode mode=Mode.FORMED;
    private float yaw=142,pitch=29;
    private double oldX,oldY;
    static MachineRecipe cardFor(Arrangement layout) {
        var id=layout.name().toLowerCase(Locale.ROOT);
        var used=new java.util.LinkedHashMap<net.minecraft.world.item.Item,Integer>();
        var fitted=SteamTrainDrawings.build(layout);
        for(var state:fitted.raw().values())
            used.merge(state.getBlock().asItem(),1,Integer::sum);
        List<MachineRecipe.Stack> tools=new ArrayList<>();
        var ids=List.of(TRAIN_THRUST_BEARING_ITEM.get(),TRAIN_IMPULSE_WHEEL_ITEM.get(),
                TRAIN_EXPANSION_WHEEL_ITEM.get(),TRAIN_ALTERNATOR_ITEM.get(),TRAIN_FIELD_END_ITEM.get(),
                TRAIN_INLET_ITEM.get(),TRAIN_EXHAUST_ITEM.get(),TRAIN_STEAM_CHEST_ITEM.get());
        var ports=List.of(REAR,LEFT,LEFT,FRONT,FRONT,RIGHT,RIGHT,TOP);
        for(int i=0;i<ids.size();i++){
            int n=used.getOrDefault(ids.get(i),0);
            if(n>0)tools.add(stack(ports.get(i),ids.get(i),n));
        }
        return card(MachineRecipe.Machine.STEAM_POWER,"compound_"+id,"train."+id,List.of(),tools,List.of(),
                ProcessStats.unpowered(96),text("train.order"),text("train.recovery"));
    }
    SteamTrainPlate(MachineRecipe r) {
        super(r,null,new Track(20,91,114));
        var p=r.id().getPath();
        view=new SteamTrainPreview(p.endsWith("_starter")?Arrangement.STARTER:p.endsWith("_tower")?Arrangement.TOWER:p.endsWith("_offset")?Arrangement.OFFSET:Arrangement.FLOOR);
    }
    static void paint(GuiGraphicsExtractor g,MachineRecipe r){
        g.fill(0,0,204,122,INK);
        g.fill(6,21,145,89,0xff162b33);
        g.fill(147,21,198,95,0xff203b44);
        g.fill(147,70,198,71,0xff375258);
    }
    static void slots(IRecipeLayoutBuilder b,MachineRecipe r,long bucket){
        for(int i=0;i<r.kept().size();i++)ProcessIndicators.retained(b,r.kept().get(i),9+i*26,101,text("train.order"));
    }
    @Override void drawProcess(GuiGraphicsExtractor g,ProcessPreview.Frame f){
        view.drawPanel(g,7,21,137,67,mode,yaw,pitch,f.phase()*2);
        ProcessArt.text(g,text("train.stages",view.stages()),172,30,47,PAPER);
        ProcessArt.text(g,text("train.power",view.watts()),172,47,47,MINT);
        g.fill(150,73,196,91,overKey(0)?0xff335960:0xff273f47);
        ProcessArt.text(g,text("train."+mode.name().toLowerCase(Locale.ROOT)),173,77,43,GOLD);
        ProcessIndicators.rail(g,20,92,114,f.phase(),MINT);
    }
    @Override int keyAt(double x,double y){return x>=150&&x<196&&y>=73&&y<91?0:-1;}
    @Override void pressKey(int n){if(n==0)mode=mode.next();}
    @Override boolean regulator(double x,double y){return x>=7&&x<144&&y>=22&&y<88;}
    @Override void beginAdjust(double x,double y){oldX=x;oldY=y;}
    @Override void adjust(double x,double y){
        yaw=(float)Math.IEEEremainder(yaw+(x-oldX)*2,360);
        pitch=Math.clamp(pitch+(float)((y-oldY)*1.5),-70,70);
        oldX=x;oldY=y;
    }
    @Override void describeProcess(ITooltipBuilder tip,double x,double y){
        tip.add(text("train.layout"));tip.add(text("train.order"));tip.add(text("train.recovery"));
    }
}
