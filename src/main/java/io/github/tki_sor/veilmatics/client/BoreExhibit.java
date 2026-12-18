package io.github.tki_sor.veilmatics.client;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.server.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/// Cut one side off the rock, not the operating circuit. The two sides of
/// each shoe still reach separate risers and each shoe touches real rock.
final class BoreExhibit {
    private record Tile(BlockPos p, BlockState state){}
    private final List<Tile> tiles;
    private final boolean field;
    BoreExhibit(boolean field){
        this.field=field;var m=new LinkedHashMap<BlockPos,BlockState>();var p=BlockPos.ZERO;
        var tube=GEOTHERMAL_CASING.get().defaultBlockState();var shoe=BORE_EXCHANGER.get().defaultBlockState();
        var state=Blocks.DEEPSLATE.defaultBlockState();
        m.put(p,GEOTHERMAL_WELLHEAD.get().defaultBlockState().setValue(GeothermalWell.FEED,Direction.NORTH));m.put(p.east(),PLANT_FRAME.get().defaultBlockState());
        var gate=WELL_STEAM_VALVE.get().defaultBlockState().setValue(GeothermalWell.OUT,Direction.EAST);m.put(p.east(2),gate);
        for(int x=0;x<=2;x+=2){m.put(p.offset(x,-1,0),tube);for(int z=0;z<=2;z++)m.put(p.offset(x,-2,z),tube);}
        m.put(p.offset(1,-2,2),shoe);m.put(p.offset(1,-3,2),state);m.put(p.offset(1,-2,3),state);
        var main=STEAM_DUCT.get().defaultBlockState().setValue(PipeBlock.WEST,true).setValue(PipeBlock.EAST,true);m.put(p.east(3),main);
        if(field){
            for(int x=0;x<=2;x+=2){for(int z=3;z<=4;z++)m.put(p.offset(x,-2,z),tube);m.put(p.offset(x,-3,4),tube);m.put(p.offset(x,-4,4),tube);}
            m.put(p.offset(1,-4,4),shoe);m.put(p.offset(1,-5,4),state);m.put(p.offset(1,-4,5),state);
            m.put(p.offset(3,-4,4),tube);for(int y=-4;y<0;y++)m.put(p.offset(4,y,4),tube);m.put(p.offset(4,0,4),gate);
        }
        var ts=new ArrayList<Tile>();for(var pair:m.entrySet()){
            var pos=pair.getKey();var s=pair.getValue();
            if(s.getBlock() instanceof VoxelPlantBlock part){s=s.setValue(VoxelPlantBlock.FORMED,true);
                for(var f:Direction.values())s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(f),VoxelPlantBlock.structuralJoint(s,f,m.get(pos.relative(f))));
                s=part.formSurface(s,pos,m::get);
            }ts.add(new Tile(pos,s));
        }tiles=List.copyOf(ts);
    }
    void draw(BenchRenderer.Canvas c){for(var tile:tiles){var pos=tile.p;c.block(tile.state,(field?2:1.5)-pos.getX(),(field?2.2:1.25)+pos.getY(),(field?2:1)-pos.getZ(),1);}}
}
