package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;

import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.LunarSpring;
import io.github.tki_sor.veilmatics.server.LunariumPart;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import io.github.tki_sor.veilmatics.server.WaterworksBlock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/// Illustrative cutaway of the same loose vertical gaps, turn-down spouts
/// and connected storage used by the real commissioning scene.
final class SpringCascadeExhibit {
    private static final BlockPos LENS=new BlockPos(0,2,0);
    private static final BlockPos[] BOWLS={BlockPos.ZERO,new BlockPos(1,-1,0),
            new BlockPos(1,-2,1),new BlockPos(2,-3,1)};
    private static final Direction[] SPOUTS={EAST,SOUTH,EAST,EAST};
    private record Piece(BlockPos pos,BlockState shape,int bowl){}
    private record Drop(Vec3 from,Vec3 fall,Vec3 to){}
    private final List<Piece> pieces;
    private final List<Drop> drops;
    private final int count;
    private final double xCenter,yCenter,zCenter,bottom;

    SpringCascadeExhibit(int n){
        count=Math.clamp(n,1,LunarSpring.MAX_BOWLS);
        var cells=new LinkedHashMap<BlockPos,BlockState>();
        var front=new ArrayList<Piece>();
        var showers=new ArrayList<Drop>();
        var frame=PLANT_FRAME.get().defaultBlockState();
        var head=BlockPos.ZERO.north();
        cells.put(head,LUNARIUM.get().defaultBlockState());
        cells.put(head.above(),frame);cells.put(head.above(2),frame);
        cells.put(head.above(3),LUNAR_APERTURE.get().defaultBlockState().setValue(LunariumPart.Aperture.EXPOSED,true));
        cells.put(LENS,SPRING_LENS.get().defaultBlockState());
        showers.add(new Drop(point(LENS,.31),point(BOWLS[0],.6),point(BOWLS[0],.33)));
        for(int i=0;i<count;i++){
            var p=BOWLS[i];
            var d=SPOUTS[i];
            cells.put(p,SPRING_BOWL.get().defaultBlockState().setValue(LunarSpring.FACING,d));
            if(i+1<count){
                cells.put(p.below(),frame);
                showers.add(new Drop(point(p,.36),point(p,.36).add(d.getStepX()*.47,0,d.getStepZ()*.47),
                        point(BOWLS[i+1],.33)));
            }
        }
        skin(cells,front);
        var last=BOWLS[count-1];
        var outlet=SPOUTS[count-1];
        front.add(new Piece(last.relative(outlet),FLUID_PIPE.get().defaultBlockState()
                .setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(outlet),true)
                .setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(outlet.getOpposite()),true),-1));
        // The final neck connects to a different physical plant, not to
        // another decorative cup or to a supply icon floating in air.
        var socket=last.relative(outlet,2);
        var core=socket.relative(outlet).below();
        var receiver=new LinkedHashMap<BlockPos,BlockState>();
        receiver.put(socket,VESSEL_PORT.get().defaultBlockState().setValue(WaterworksBlock.Port.FACING,outlet.getOpposite()));
        receiver.put(socket.below(),frame);
        receiver.put(core,WATERWORKS_CORE.get().defaultBlockState());
        receiver.put(core.relative(outlet),VESSEL_CHAMBER.get().defaultBlockState());
        skin(receiver,front);
        pieces=List.copyOf(front);
        drops=List.copyOf(showers);
        xCenter=(count==1?2:3);
        yCenter=(3+core.getY())*.5;
        zCenter=count==1?-.5:0;
        bottom=core.getY()-yCenter-.5;
    }

    private static Vec3 point(BlockPos p,double y){return new Vec3(p.getX(),p.getY()+y-.5,p.getZ());}
    private static void skin(Map<BlockPos,BlockState> raw,List<Piece> finished){
        raw.forEach((p,block)->{
            var pane=block.setValue(VoxelPlantBlock.FORMED,true);
            for(var d:Direction.values())pane=pane.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),raw.containsKey(p.relative(d)));
            int bowl=-1;for(int i=0;i<BOWLS.length;i++)if(p.equals(BOWLS[i])&&block.is(SPRING_BOWL.get()))bowl=i;
            finished.add(new Piece(p,pane,bowl));
        });
    }
    ResearchScene.Layout layout(){
        return new ResearchScene.Layout(-37,27,count==1?5:7,count==1?5:8,count==1?2:3,.08f);
    }
    BenchStand stand(){return new BenchStand(count==1?5:7,count==1?2:3,bottom);}

    void draw(BenchRenderer.Canvas c,float tick){
        float phase=WorkshopMotion.reduced()?.6f:tick%116/116;
        for(var part:pieces){
            var p=part.pos();
            var block=part.shape();
            if(block.is(SPRING_LENS.get()))block=block.setValue(LunarSpring.ACTIVE,phase>=.18f&&phase<.76f);
            if(part.bowl()>=0){
                float reach=.26f+.105f*part.bowl();
                block=block.setValue(LunarSpring.ACTIVE,phase>=reach&&phase<.80f+.035f*part.bowl());
            }
            c.block(block,xCenter-p.getX(),p.getY()-yCenter,zCenter-p.getZ(),1);
        }
        if(phase<.19f||phase>.77f)return;
        c.out().submitCustomGeometry(c.pose(),RenderTypes.entityTranslucent(LiquidMesh.SPRITE),(p,v)->{
            for(int i=0;i<drops.size();i++)for(int n=0;n<3;n++){
                float age=(phase-(.20f+i*.115f+n*.028f))/.15f;
                if(age<0||age>1)continue;
                var d=drops.get(i);
                Vec3 w=age<.4f?d.from().lerp(d.fall(),age/.4f):d.fall().lerp(d.to(),(age-.4f)/.6f);
                float x=(float)(xCenter-w.x),y=(float)(w.y-yCenter),z=(float)(zCenter-w.z);
                float a=n==0?.035f:.018f;
                LiquidMesh.volume(p,v,LightCoordsUtil.FULL_BRIGHT,x-a,y-.035f,z-a,x+a,y+.022f,z+a,
                        0xbc63adb3,0xab47868e,0xa438747e);
            }
        });
    }
}
