package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/// A real starter yard and its extension. Models are baked once at selection;
/// the open zigzag and the bus's service aisle remain empty, as in a saved world.
final class SwitchyardPreview {
    private record Cell(int x,int y,int z,BlockState state){}
    private final List<Cell> cells;

    SwitchyardPreview(boolean large){
        int c=large?2:1;
        var map=new LinkedHashMap<BlockPos,BlockState>();
        var frame=PLANT_FRAME.get().defaultBlockState();var coil=BUS_WINDING.get().defaultBlockState();
        map.put(BlockPos.ZERO,terminal(SWITCHBOARD.get(),Direction.WEST));
        map.put(new BlockPos(0,0,1),STORAGE_BAY.get().defaultBlockState());
        map.put(new BlockPos(0,1,1),frame);map.put(new BlockPos(1,1,1),coil);
        map.put(new BlockPos(2,1,1),terminal(OUTGOING_FEEDER.get(),Direction.EAST));
        map.put(new BlockPos(0,1,2),frame);map.put(new BlockPos(0,2,2),frame);
        if(large){
            map.put(new BlockPos(0,2,3),frame);
            map.put(new BlockPos(0,2,4),terminal(INCOMING_FEEDER.get(),Direction.WEST));
            for(int x=1;x<=4;x++)map.put(new BlockPos(x,2,4),coil);
            map.put(new BlockPos(3,2,3),STORAGE_BAY.get().defaultBlockState());
            map.put(new BlockPos(4,3,4),coil);
            map.put(new BlockPos(4,4,4),terminal(OUTGOING_FEEDER.get(),Direction.EAST));
        }
        var out=new ArrayList<Cell>();map.forEach((pos,raw)->{
            var formed=raw.setValue(VoxelPlantBlock.FORMED,true);
            for(var d:Direction.values())formed=formed.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),map.containsKey(pos.relative(d)));
            out.add(new Cell(c-pos.getX(),pos.getY()-c,c-pos.getZ(),formed));
        });
        cells=List.copyOf(out);
    }

    private static BlockState terminal(Block b,Direction face){
        return b.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,face);
    }
    void render(BenchRenderer.Canvas c){
        for(var part:cells)c.block(part.state,part.x,part.y,part.z,1);
    }
}
