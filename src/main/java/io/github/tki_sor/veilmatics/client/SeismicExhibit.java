package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.server.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/// A real narrow survey fan: the two receivers straddle the measured line. Its
/// ground contacts, lateral spread and two-frame drop mast all work in-world.
final class SeismicExhibit {
    private record Tile(BlockPos p,BlockState up,BlockState down){}
    private final List<Tile> tiles;
    SeismicExhibit(){
        var m=new LinkedHashMap<BlockPos,BlockState>();var h=BlockPos.ZERO;
        m.put(h,DROP_HAMMER.get().defaultBlockState());m.put(h.below(),Blocks.ANDESITE.defaultBlockState());
        for(int i=1;i<=2;i++)m.put(h.above(i),PLANT_FRAME.get().defaultBlockState());
        m.put(h.south(),SEISMIC_RECORDER.get().defaultBlockState().setValue(SeismicArray.FACE,Direction.SOUTH));
        for(int i=1;i<=5;i++)m.put(h.east(i),PLANT_FRAME.get().defaultBlockState());
        for(var p:List.of(h.east(5).south(),h.east(5).north())){
            m.put(p,GEOPHONE.get().defaultBlockState());m.put(p.below(),Blocks.ANDESITE.defaultBlockState());
        }
        m.put(h.south().east(),STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,Direction.WEST));
        var list=new ArrayList<Tile>();
        for(var t:m.entrySet()){
            var p=t.getKey();var s=t.getValue();
            if(s.getBlock() instanceof VoxelPlantBlock b){
                s=s.setValue(VoxelPlantBlock.FORMED,true);
                for(var f:Direction.values())s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(f),VoxelPlantBlock.structuralJoint(s,f,m.get(p.relative(f))));
                s=b.formSurface(s,p,m::get);
            }
            var down=s.getBlock() instanceof SeismicArray.Hammer?s.setValue(SeismicArray.STRUCK,true):s;
            list.add(new Tile(p,s,down));
        }tiles=List.copyOf(list);
    }
    void draw(BenchRenderer.Canvas c,float tick){
        boolean dropped=!WorkshopMotion.reduced()&&Math.floorMod((int)tick,100)>=94;
        for(var t:tiles){var p=t.p;c.block(dropped?t.down:t.up,2.5-p.getX(),p.getY()-.45,.0-p.getZ(),1);}
    }
}
