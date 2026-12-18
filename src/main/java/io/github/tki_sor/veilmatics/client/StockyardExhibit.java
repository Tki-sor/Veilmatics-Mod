package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.server.Stockyard;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/// Example of a retaining bay. Every visible level is the same material/height
/// state shovelable in the real world, not a tinted cube or an inventory number.
final class StockyardExhibit {
    record Cell(BlockPos pos,BlockState state){}
    private final List<Cell> machine;private final int[][] piles;
    StockyardExhibit(boolean high){
        var filled=new LinkedHashMap<BlockPos,BlockState>();var home=BlockPos.ZERO;
        for(int x=0;x<3;x++)for(int z=0;z<(high?3:1);z++)filled.put(home.offset(x,0,z),STOCKYARD_APRON.get().defaultBlockState());
        if(high)filled.put(home.offset(1,0,3),STOCKYARD_APRON.get().defaultBlockState());
        var loading=home.west();filled.put(loading,PLANT_FRAME.get().defaultBlockState());if(high)filled.put(loading.above(),STOCKYARD_REVETMENT.get().defaultBlockState());
        filled.put(loading.above(high?2:1),AGGREGATE_STACKER.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.WEST));
        for(int x=0;high&&x<3;x++){var b=home.offset(x,0,-1);filled.put(b,PLANT_FRAME.get().defaultBlockState());filled.put(b.above(),STOCKYARD_REVETMENT.get().defaultBlockState());}
        var toe=home.east(3);filled.put(toe,PLANT_FRAME.get().defaultBlockState());filled.put(toe.above(),TOE_RECLAIMER.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.EAST));
        var baked=new ArrayList<Cell>();for(var e:filled.entrySet()){
            var st=e.getValue().setValue(VoxelPlantBlock.FORMED,true);for(var d:Direction.values())st=st.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),VoxelPlantBlock.structuralJoint(st,d,filled.get(e.getKey().relative(d))));
            baked.add(new Cell(e.getKey(),((VoxelPlantBlock)st.getBlock()).formSurface(st,e.getKey(),filled::get)));
        }
        machine=List.copyOf(baked);
        // One reference loading profile, always below the edge-/wall-limited capacities of this mount.
        piles=high?new int[][]{{0,0,16},{1,0,12},{2,0,4},{0,1,4},{1,1,10},{2,1,4},{1,2,4}}:new int[][]{{0,0,4},{1,0,4},{2,0,4}};
    }
    void render(BenchRenderer.Canvas c,float time){
        for(var t:machine)put(c,t.state,t.pos);
        // The presentation cycles through a loading pass. No preview item is
        // offered as a real recipe output or claimed to be an infinite source.
        double wave=(1-Math.cos(time*.03))*.5;
        for(var xyz:piles){int units=(int)Math.round(xyz[2]*wave);if(units>0)put(c,AGGREGATE_HEAP.get().defaultBlockState().setValue(Stockyard.Heap.GRAIN,Stockyard.Grain.CRUSHED_COPPER).setValue(Stockyard.Heap.LAY,units),new BlockPos(xyz[0],1,xyz[1]));}
    }
    private static void put(BenchRenderer.Canvas c,BlockState s,BlockPos p){c.block(s,1.15-p.getX(),p.getY()-.83,1.1-p.getZ(),1);}
}
