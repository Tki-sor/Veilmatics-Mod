package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.server.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/// A legal cutaway of a two-level winder. The main shipment goes north from the
/// tippler; pieces falling through the screen reach a separate line to the west.
final class PickingLandingExhibit {
    private record Tile(BlockPos p,BlockState idle,BlockState live){}
    private final List<Tile> tiles;
    PickingLandingExhibit(){
        var m=new LinkedHashMap<BlockPos,BlockState>();var f=BlockPos.ZERO;
        var h=f.above(2);var tip=h.north();var screen=tip.below();
        m.put(f.below(),Blocks.ANDESITE.defaultBlockState());
        m.put(f,SHAFT_COLLAR.get().defaultBlockState());
        m.put(f.above(),SKIP_GUIDE.get().defaultBlockState());
        m.put(h,HEAD_SHEAVE.get().defaultBlockState());
        m.put(f.east(),PIT_WINDER.get().defaultBlockState());
        m.put(f.east(2),STEAM_GENERATOR.get().defaultBlockState().setValue(SteamGeneratorBlock.FACING,Direction.WEST));
        m.put(tip,ORE_TIPPLER.get().defaultBlockState().setValue(PitWorks.Tippler.FACE,Direction.NORTH));
        m.put(screen,GANGUE_SCREEN.get().defaultBlockState().setValue(GangueScreen.FACE,Direction.WEST));
        m.put(tip.north(),WORKS_CRATE.get().defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING,Direction.UP));
        for(int y=0;y<2;y++)m.put(tip.north().below(y+1),PIER_COLUMN.get().defaultBlockState());
        m.put(screen.west(),BELT.get().defaultBlockState().setValue(TransportBlock.FACING,Direction.WEST));
        m.put(screen.west().below(),PIER_COLUMN.get().defaultBlockState());
        m.put(screen.west(2),WORKS_CRATE.get().defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING,Direction.UP));
        m.put(screen.west(2).below(),PIER_COLUMN.get().defaultBlockState());
        var ts=new ArrayList<Tile>();
        for(var e:m.entrySet()){
            var p=e.getKey();var s=e.getValue();
            if(s.getBlock() instanceof VoxelPlantBlock b){
                s=s.setValue(VoxelPlantBlock.FORMED,true);
                for(var d:Direction.values())s=s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),VoxelPlantBlock.structuralJoint(s,d,m.get(p.relative(d))));
                s=b.formSurface(s,p,m::get);
            }
            ts.add(new Tile(p,s,s.getBlock() instanceof PitWorks.Sheave?s.setValue(PitWorks.Sheave.ROLLING,true):s));
        }tiles=List.copyOf(ts);
    }
    void draw(BenchRenderer.Canvas c,float tick){
        for(var t:tiles){
            var p=t.p;var s=WorkshopMotion.reduced()?t.idle:t.live;
            double x=-p.getX(),y=p.getY()-.5,z=-1-p.getZ();
            if(s.is(BELT.get()))c.belt(s,Direction.WEST,Direction.EAST,x,y,z);else c.block(s,x,y,z,1);
        }
    }
}
