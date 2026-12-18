package io.github.tki_sor.veilmatics.client.processscene;

import io.github.tki_sor.veilmatics.client.AssemblyGeometry.Mode;
import io.github.tki_sor.veilmatics.client.EtchingHallExhibit;
import io.github.tki_sor.veilmatics.server.EtchingGallery;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.VoxelPlant;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.LinkedHashMap;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// Same familiar assembly lens, applied to the player's pinned machine.
/// Neither an alternate placement tool nor a fabricated looping recipe.
public final class LiveEtchingBench extends BenchScreen {
    private static final String TEXT="workbench.veilmatics.assembly.";
    private final ClientLevel level;
    private final BlockPos anchor;
    private final EtchingGallery actual;
    private EtchingHallExhibit shape;
    private Mode mode=Mode.FORMED;
    private int revision=Integer.MIN_VALUE, layer=Integer.MAX_VALUE;
    private boolean ready;
    private long surveyed=Long.MIN_VALUE;
    private VoxelPlant.@Nullable Snapshot stable;

    public static boolean available(Minecraft client,@Nullable BlockPos pos){
        return pos!=null&&client.level!=null&&client.level.getBlockEntity(pos) instanceof EtchingGallery;
    }

    public static void open(Minecraft client,@Nullable BlockPos pos){
        if(pos==null||client.level==null)return;
        if(client.level.getBlockEntity(pos) instanceof EtchingGallery gallery)
            client.gui.setScreen(new LiveEtchingBench(client.level,pos,gallery));
    }

    private LiveEtchingBench(ClientLevel level,BlockPos core,EtchingGallery gallery){
        super(null,label("live"),-41,26,GREEN);
        this.level=level;anchor=core.immutable();actual=gallery;
        refresh();
    }

    private static Component label(String key,Object... args){return Component.translatable(TEXT+key,args);}
    private void refresh(){
        int current=actual.machineView().revision();long clock=level.getGameTime();
        if(shape!=null&&revision==current&&clock>=surveyed&&(clock-surveyed<(ready?24:12)))return;
        var surveyedShape=VoxelPlant.preview(anchor,p->PowerCableBlock.loaded(level,p));
        if(!surveyedShape.equals(stable)){
            var poses=new LinkedHashMap<BlockPos,BlockState>();
            surveyedShape.parts().forEach((pos,part)->poses.put(pos,part.state()));
            shape=new EtchingHallExhibit(poses,anchor);
            stable=surveyedShape;
        }
        ready=surveyedShape.formed()&&shape.structure().formed();
        surveyed=clock;revision=current;
        layer=Math.clamp(layer,shape.lowestLayer(),shape.highestLayer());
    }

    @Override public void tick(){
        var player=Minecraft.getInstance();
        if(level!=player.level||actual.isRemoved()||level.getBlockEntity(anchor)!=actual){onClose();return;}
        refresh();
    }

    @Override boolean playback(){return false;}
    @Override double seconds(){return 0;}
    @Override float fit(){return shape.fit(frame.width(),frame.height(),mode);}
    @Override void controls(){
        int left=split+1,w=dock-3,dy=Math.clamp((room()-82)/5,13,19), y=toolY();
        for(var way:Mode.values()){
            key(left,y+way.ordinal()*dy,w,dy-2,()->label(way.name().toLowerCase(Locale.ROOT)),
                    ()->mode=way,()->mode==way);
        }
        y+=4*dy+4;int half=w/2;
        key(left,y,half-1,dy-2,()->label("down"),()->slice(-1),()->false);
        key(left+half,y,w-half,dy-2,()->label("up"),()->slice(1),()->false);
    }
    private void slice(int offset){mode=Mode.SECTION;layer=Math.clamp(layer+offset,shape.lowestLayer(),shape.highestLayer());}

    @Override BenchRenderer.Subject model(){
        var view=shape;var filter=mode;int slice=layer;
        int water=actual.machineView().waterMb();
        return c->{view.stand().submit(c);view.drawLive(c,filter,slice,water);};
    }

    @Override void details(GuiGraphicsExtractor g,BenchProjection lens){
        var live=actual.machineView();var size=shape.structure().bounds();
        int loaded=0,moving=0;EtchingGallery.Clamp active=null;long now=level.getGameTime();
        for(var clamp:live.clamps()){
            if(clamp.item()!=0){loaded++;if(active==null)active=clamp;}
            if(!clamp.from().equals(clamp.to())&&clamp.until()>now){moving++;if(active==null)active=clamp;}
        }
        chip(g,frame.left()+7,frame.top()+7,label("live"),GREEN);
        if(!ready)chip(g,frame.left()+7,frame.top()+25,label("live_unloaded"),COPPER);
        if(mode==Mode.SECTION)
            chip(g,frame.left()+7,frame.bottom()-22,label("layer",layer-shape.lowestLayer()+1,shape.highestLayer()-shape.lowestLayer()+1),COPPER);
        else if(ready)
            chip(g,frame.left()+7,frame.bottom()-22,label("measure",size.x(),size.y(),size.z(),shape.vesselCount(),shape.guideSpans()),GREEN);
        int top=foot-72;
        pair(g,top,label("live_water"),EngineeringUnits.volume(Math.max(0,live.waterMb())),WATER);
        pair(g,top+13,label("holding"),Integer.toString(loaded),INK);
        pair(g,top+26,label("moving"),Integer.toString(moving),COPPER);
        if(active!=null){
            String phase=switch(active.phase()){
                case 0->"pickup";case 1->"travel";case 2->"lower";case 3->"etch";case 4->"raise";
                case 5->"transfer";case 6->"release";case 7,8->"return";default->"standby";
            };
            var p=active.bath();
            var point=lens.project(shape.screenX(p),shape.screenY(p)+.32,shape.screenZ(p));
            if((mode!=Mode.SECTION||p.getY()<=layer)&&frame.containsPoint(point.left(),point.top()))
                g.outline(point.left()-4,point.top()-4,9,9,COPPER);
            chip(g,frame.left()+7,frame.top()+42,label("phase_"+phase),COPPER);
        }
    }
}
