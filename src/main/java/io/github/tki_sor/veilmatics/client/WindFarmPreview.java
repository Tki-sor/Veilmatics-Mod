package io.github.tki_sor.veilmatics.client;

import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.server.RidgeTurbineBlock;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;

/// Two buildable examples in the same research exhibit, not scaled copies of a mesh.
/// Cells use the same face-aware blockstates and rotor renderer as the placed pieces.
final class WindFarmPreview {
    private record Cell(BlockPos p, BlockState state, boolean rotor, boolean wide) {}
    private final List<Cell> cells;
    private final int center;

    WindFarmPreview(boolean large) {
        center = large ? 2 : 1;
        var pieces = new LinkedHashMap<BlockPos,BlockState>();
        var cabinet=ContentRegistry.WIND_FOOT.get().defaultBlockState();
        var girder=ContentRegistry.WIND_MAST.get().defaultBlockState();
        var head=ContentRegistry.RIDGE_TURBINE.get().defaultBlockState().setValue(RidgeTurbineBlock.FACING,Direction.EAST);
        var broad=ContentRegistry.FOLDWING_TURBINE.get().defaultBlockState().setValue(RidgeTurbineBlock.FACING,Direction.EAST);
        pieces.put(BlockPos.ZERO,cabinet);
        for(var p:List.of(new BlockPos(0,1,0),new BlockPos(1,1,0),new BlockPos(2,1,0),
                new BlockPos(0,0,1),new BlockPos(0,0,2)))pieces.put(p,girder);
        pieces.put(new BlockPos(2,2,0),head);
        if(large) {
            for(var p:List.of(new BlockPos(1,0,2),new BlockPos(1,0,3),new BlockPos(2,0,3),
                    new BlockPos(3,0,3),new BlockPos(4,0,3),new BlockPos(4,0,4),new BlockPos(4,1,4),
                    new BlockPos(4,2,4),new BlockPos(4,3,4)))pieces.put(p,girder);
            pieces.put(new BlockPos(4,4,4),broad);
        }
        var built=new ArrayList<Cell>();
        pieces.forEach((pos,raw)->{
            var state=raw.setValue(VoxelPlantBlock.FORMED,true);
            for(var face:Direction.values())state=state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(face),pieces.containsKey(pos.relative(face)));
            built.add(new Cell(pos,state,raw.getBlock() instanceof RidgeTurbineBlock,RidgeTurbineBlock.wide(raw)));
        });
        cells=List.copyOf(built);
    }

    void draw(BenchRenderer.Canvas c,float tick) {
        var camera=ResearchScene.observer(c).pos;
        for(var cell:cells) {
            float x=cell.p.getX()-center,y=cell.p.getY()-center,z=cell.p.getZ()-center;
            c.block(cell.state,-x,y,-z,1);
            if(!cell.rotor)continue;
            var rotor=new HydroKinetics.State();
            rotor.show=rotor.wind=rotor.live=rotor.close=true;
            rotor.wide=cell.wide;
            rotor.yaw=-90;
            rotor.lightCoords=LightCoordsUtil.FULL_BRIGHT;
            rotor.turns=WorkshopMotion.reduced()?.13f:(tick/(cell.wide?80f:40f))%1;
            rotor.extension=1;
            var eye=SolidView.facing(camera.x-.5-x,camera.y-.5-y,camera.z-.5-z,1,0);
            rotor.eye=new SolidView(eye.x()-8,eye.y()-8,eye.z()-8);
            var pose=c.pose();pose.pushPose();
            pose.rotateDegrees(Axis.YP,180);pose.translate(x-.5f,y-.5f,z-.5f);
            HydroKinetics.draw(rotor,pose,c.out());pose.popPose();
        }
    }
}
