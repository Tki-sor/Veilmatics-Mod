package io.github.tki_sor.veilmatics.client;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.server.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/// An example mounting, not a bounding-box recipe: the second blade stands
/// one story higher and faces across the first aisle. Use normal joined models.
final class DressingExhibit{
    private record Tile(BlockPos pos,BlockState state){}
    private final List<Tile> parts;
    private final boolean bridge;
    DressingExhibit(boolean bridge){this.bridge=bridge;
        var p=BlockPos.ZERO;var m=new LinkedHashMap<BlockPos,BlockState>();m.put(p,DRESSING_MOTOR.get().defaultBlockState());
        if(bridge){
            var h=p.east().above(2);
            for(var f:new BlockPos[]{p.above(),p.above(2),p.east(2),p.east(3)})m.put(f,PLANT_FRAME.get().defaultBlockState());
            m.put(p.east(),DRESSING_BED.get().defaultBlockState().setValue(DressingMill.FACE,Direction.NORTH));
            m.put(p.east(4),DRESSING_BED.get().defaultBlockState().setValue(DressingMill.FACE,Direction.SOUTH));
            m.put(h,TRAVELLING_SAW.get().defaultBlockState().setValue(DressingMill.FACE,Direction.NORTH));
            for(int i=1;i<=3;i++)m.put(h.east(i),SAW_RUNWAY.get().defaultBlockState().setValue(DressingBridge.Runway.AXIS,Direction.Axis.X));
        }else{
        m.put(p.west(),PLANT_FRAME.get().defaultBlockState());m.put(p.west().south(),PLANT_FRAME.get().defaultBlockState());
        for(var a:List.of(p.east(),p.west().south().above())){
            var d=a.getX()>0?Direction.NORTH:Direction.WEST;m.put(a,DRESSING_BED.get().defaultBlockState().setValue(DressingMill.FACE,d));
            m.put(a.above(),DRESSING_SAW.get().defaultBlockState().setValue(DressingMill.FACE,d));
        }
        }
        var all=new ArrayList<Tile>();for(var e:m.entrySet()){
            var s=e.getValue().setValue(VoxelPlantBlock.FORMED,true);var at=e.getKey();
            for(var d:Direction.values())s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),VoxelPlantBlock.structuralJoint(s,d,m.get(at.relative(d))));
            all.add(new Tile(at,((VoxelPlantBlock)s.getBlock()).formSurface(s,at,m::get)));
        }
        parts=List.copyOf(all);
    }
    void draw(BenchRenderer.Canvas c,float tick){
        for(var t:parts)c.block(t.state,(bridge?2:0)-t.pos.getX(),t.pos.getY()-.85,.35-t.pos.getZ(),1);
        if(bridge){bridgePass(c,tick);return;}
        pass(c,BlockPos.ZERO.east(),Direction.NORTH,Blocks.STONE,Blocks.STONE_SLAB,tick,2);
        pass(c,BlockPos.ZERO.west().south().above(),Direction.WEST,Blocks.ANDESITE,Blocks.POLISHED_ANDESITE,tick+18,1);
    }
    private void bridgePass(BenchRenderer.Canvas c,float tick){
        double t=(tick%120.)/120.,x=t<.25?0:t<.5?(t-.25)*12:t<.75?3:3-(t-.75)*12;
        boolean cutting=t<.25||t>=.5&&t<.75;
        var poses=c.pose();poses.pushPose();poses.translate(1-x,1.15,.35);poses.rotateDegrees(com.mojang.math.Axis.YP,180);poses.translate(0,-.5,0);
        poses.scale(1f/16,1f/16,1f/16);
        c.out().submitCustomGeometry(poses,net.minecraft.client.renderer.rendertype.RenderTypes.entitySolid(LiquidMesh.SPRITE),
            (p,v)->BridgeBladeView.carriage(p,v,net.minecraft.util.LightCoordsUtil.FULL_BRIGHT,cutting?tick*.38:0,true));poses.popPose();
        // One shared blade: only the workpiece underneath it becomes product.
        if(t<.25)c.block(Blocks.STONE.defaultBlockState(),1,-.04,.35+(.5-t*3)*.46,.53);
        else if(t<.41)c.block(Blocks.STONE_BRICKS.defaultBlockState(),1,-.04,.88+(t-.25)*2,.53);
        if(t>=.5&&t<.75)c.block(Blocks.SMOOTH_STONE.defaultBlockState(),-2,-.04,.05+(t-.5)*.9,.53);
        else if(t>=.75&&t<.92){c.block(Blocks.SMOOTH_STONE_SLAB.defaultBlockState(),-2,-.04,-.22-(t-.75)*2,.49);
           c.block(Blocks.SMOOTH_STONE_SLAB.defaultBlockState(),-2,-.04,.13-(t-.75)*2,.49);}
    }
    private void pass(BenchRenderer.Canvas c,BlockPos p,Direction d,Block raw,Block part,float tick,int count){
        double t=(tick%80)/80d,off=-.81+1.68*Math.min(1,t/.84);double x=-p.getX()-d.getStepX()*off,y=p.getY()-.51,z=.35-p.getZ()-d.getStepZ()*off;
        if(t<.5)c.block(raw.defaultBlockState(),x,y+.05,z,.55);
        else if(t<.88){c.block(part.defaultBlockState(),x,y,z,.49);if(count==2)c.block(part.defaultBlockState(),x-d.getStepX()*.42,y,z-d.getStepZ()*.42,.49);}
    }
}
