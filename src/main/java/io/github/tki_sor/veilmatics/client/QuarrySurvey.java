package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.server.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/// Small open quarry on two terraces; the model is the normal block model
/// and the wire is the exact in-world mesh, not an invented animation.
final class QuarrySurvey{
    private record Tile(BlockPos at,BlockState state){}
    private final List<Tile> parts;
    private final boolean crossSlide,fill,paving,scraper;
    QuarrySurvey(boolean crossSlide,boolean wet,boolean fill,boolean stakes,boolean paving,boolean scraper){this.scraper=scraper;this.paving=paving;this.crossSlide=crossSlide;this.fill=fill;
        var p=BlockPos.ZERO;var m=new LinkedHashMap<BlockPos,BlockState>();
        m.put(p,WIRE_SAW_DRIVE.get().defaultBlockState().setValue(WireQuarry.FACE,Direction.WEST));
        var a=p.south();var b=a.east(4);
        for(int i=1;i<=4;i++)m.put(p.east(i),PLANT_FRAME.get().defaultBlockState());
        m.put(a,QUARRY_SHEAVE.get().defaultBlockState().setValue(WireQuarry.FACE,Direction.EAST));
        m.put(b,QUARRY_SHEAVE.get().defaultBlockState().setValue(WireQuarry.FACE,Direction.WEST));
        m.put(a.below(),QUARRY_SLIDE.get().defaultBlockState());m.put(b.below(),QUARRY_SLIDE.get().defaultBlockState());
        if(stakes){m.put(a.west(),QUARRY_GRADE_POST.get().defaultBlockState().setValue(WireQuarry.FACE,Direction.EAST));m.put(b.east(),QUARRY_GRADE_POST.get().defaultBlockState().setValue(WireQuarry.FACE,Direction.WEST));}
        if(scraper)m.put(b.east(),QUARRY_SCRAPER_DOCK.get().defaultBlockState().setValue(WireQuarry.FACE,Direction.EAST));
        if(paving)m.put(a.west(2),QUARRY_PAVING_RACK.get().defaultBlockState().setValue(WireQuarry.FACE,Direction.WEST));
        if(fill)m.put(stakes?p.north():a.west(),QUARRY_BACKFILL_CHUTE.get().defaultBlockState().setValue(WireQuarry.FACE,Direction.NORTH));
        if(wet){m.put(a.west(),QUARRY_WATER_BOX.get().defaultBlockState().setValue(WireQuarry.FACE,Direction.EAST));m.put(b.east(),QUARRY_WATER_BOX.get().defaultBlockState().setValue(WireQuarry.FACE,Direction.WEST));}
        if(crossSlide){for(var at:List.of(a.south(),b.south()))m.put(at,QUARRY_CROSS_SLIDE.get().defaultBlockState());}
        var finished=new ArrayList<Tile>();for(var e:m.entrySet()){
            var s=e.getValue().setValue(VoxelPlantBlock.FORMED,true);var q=e.getKey();
            for(var d:Direction.values())s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),VoxelPlantBlock.structuralJoint(s,d,m.get(q.relative(d))));
            finished.add(new Tile(q,((VoxelPlantBlock)s.getBlock()).formSurface(s,q,m::get)));
        }parts=List.copyOf(finished);
    }
    void draw(BenchRenderer.Canvas c,float tick){
        for(var t:parts){var p=t.at;c.block(t.state,2-p.getX(),p.getY()+.7,.5-p.getZ(),1);}
        float cycle=(tick%100)/100;int done=cycle<.15?0:Math.min(3,(int)((cycle-.15)*4));
        if(paving){for(int i=1;i<=3;i++){c.block(Blocks.STONE.defaultBlockState(),2-i,-.3,-.5,1);if(i<=Math.min(3,(int)(cycle*4)))c.block(Blocks.SMOOTH_STONE_SLAB.defaultBlockState(),2-i,.7,-.5,1);}return;}
        for(int i=1;i<=3;i++){if(fill&&cycle>.52&&i<=Math.min(3,(int)((cycle-.52)*8)))c.block(Blocks.COBBLESTONE.defaultBlockState(),2-i,-.3,-.5,1);else if(i>done)c.block((scraper?(i==2?Blocks.MUD:Blocks.GRASS_BLOCK):(i==2?Blocks.CLAY:Blocks.STONE)).defaultBlockState(),2-i,-.3,-.5,1);
            c.block(Blocks.STONE.defaultBlockState(),2-i,-1.3,-.5,1);}
        if(crossSlide)for(int i=1;i<=3;i++){if(cycle<.55||i>Math.min(3,(int)((cycle-.55)*9)))c.block(Blocks.GRANITE.defaultBlockState(),2-i,-.3,-1.5,1);c.block(Blocks.STONE.defaultBlockState(),2-i,-1.3,-1.5,1);}
        var strip=new QuarryWireView.State();strip.x=true;strip.span=3;strip.drop=1;strip.phase=Math.min(tick,Math.floor(tick/100)*100+92)*.65;strip.detail=true;if(crossSlide){strip.travel=cycle<.4?0:cycle<.55?(cycle-.4)/.15:cycle<.9?1:(1-cycle)/.1;strip.drop=strip.travel>0&&strip.travel<1?0:1;}
        if(scraper){strip.drop=0;strip.tool=1;strip.column=1+Math.min(2,(int)(cycle*3));strip.toolDepth=1;strip.retract=(cycle*3)%1;}
        double cp=Math.cos(Math.toRadians(c.pitch()));strip.eye=new SolidView(8000*Math.sin(Math.toRadians(c.yaw()))*cp,8000*Math.sin(Math.toRadians(c.pitch())),-8000*Math.cos(Math.toRadians(c.yaw()))*cp);strip.lightCoords=LightCoordsUtil.FULL_BRIGHT;
        var pose=c.pose();pose.pushPose();pose.translate(2,.7,-.5);pose.rotateDegrees(Axis.YP,180);pose.translate(-.5,-.5,-.5);
        QuarryWireView.wire(strip,pose,c.out());pose.popPose();
    }
}
