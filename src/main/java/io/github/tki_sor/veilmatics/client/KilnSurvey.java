package io.github.tki_sor.veilmatics.client;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.server.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;

/// Two open shafts of different heights. The cold lower header and hot upper
/// header are distinct physical paths; no furnace is hidden inside the gaps.
final class KilnSurvey{
    private record Tile(BlockPos p, BlockState idle,BlockState fire){}
    private final List<Tile> tiles;
    KilnSurvey(){this(false);}
    private final boolean external;
    KilnSurvey(boolean external){
        this.external=external;
        var m=new LinkedHashMap<BlockPos,BlockState>();var p=BlockPos.ZERO;var a=p.east();var b=p.offset(3,0,2);
        java.util.function.BiConsumer<BlockPos,Block> put=(pos,block)->m.put(pos,block.defaultBlockState());
        m.put(p,CALCINING_FIREBOX.get().defaultBlockState().setValue(FiringTower.FACE,Direction.NORTH));
        for(var at:List.of(p.south(),p.south(2),p.south(2).east(),p.south(2).east(2)))put.accept(at,KILN_CROSSFLUE.get());
        for(var at:List.of(a,b)){
            var facing=at==a?Direction.NORTH:Direction.EAST;int h=at==a?2:3;
            m.put(at,KILN_DRAW_ARCH.get().defaultBlockState().setValue(FiringTower.FACE,facing));
            for(int y=1;y<h;y++)put.accept(at.above(y),FIRING_COURSE.get());
            m.put(at.above(h),KILN_CHARGE_BELL.get().defaultBlockState().setValue(FiringTower.FACE,facing));
        }
        for(var q:List.of(a.offset(1,2,0),a.offset(2,2,0),a.offset(2,3,0),a.offset(2,3,1)))put.accept(q,KILN_CROSSFLUE.get());
        if(external){
            m.put(p.west(),KILN_RECUPERATOR.get().defaultBlockState().setValue(KilnRecuperator.IN,Direction.WEST));
            m.put(p.west(2),HEAT_BRIDGE.get().defaultBlockState().setValue(HeatBridgeBlock.FACING,Direction.EAST));
            m.put(p.west(3),ALLOY_FURNACE.get().defaultBlockState().setValue(AlloyFurnaceBlock.FACING,Direction.NORTH));
        }
        var results=new ArrayList<Tile>();
        for(var pair:m.entrySet()){var at=pair.getKey();var state=pair.getValue();
            if(!(state.getBlock() instanceof VoxelPlantBlock)){
                results.add(new Tile(at,state,state));continue;
            }
            state=state.setValue(VoxelPlantBlock.FORMED,true);
            for(var d:Direction.values())state=state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),VoxelPlantBlock.structuralJoint(state,d,m.get(at.relative(d))));
            state=((VoxelPlantBlock)state.getBlock()).formSurface(state,at,m::get);
            var hot=state.is(FIRING_COURSE.get())?state.setValue(FiringTower.LIT,true):state.is(KILN_RECUPERATOR.get())?state.setValue(KilnRecuperator.OPEN,true):state;results.add(new Tile(at,state,hot));}
        tiles=List.copyOf(results);
    }
    void draw(BenchRenderer.Canvas c,boolean second){for(var tile:tiles){var p=tile.p;
        c.block((second==(p.getX()==3))?tile.fire:tile.idle,(external?0:1.5)-p.getX(),p.getY()-1.1,1-p.getZ(),1);}}
}
