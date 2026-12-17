package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.GravityWash;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;

/// A supported stepped mill, not a stack of models floating on one another.
/// The two drops are true channels and the three discharge fronts remain open.
final class WashFloorExhibit {
    private record Tile(double x,double y,double z,BlockState idle,BlockState wet){}
    private final List<Tile> tiles;
    WashFloorExhibit(){
        var b=new LinkedHashMap<BlockPos,Block>();
        for(int y=0;y<2;y++){b.put(new BlockPos(0,y,0),PLANT_FRAME.get());b.put(new BlockPos(1,y,0),PLANT_FRAME.get());}
        b.put(new BlockPos(0,2,0),WASH_HEADWORKS.get());
        b.put(new BlockPos(1,2,0),GRAVITY_SCREEN.get());
        b.put(new BlockPos(2,2,0),WASH_FLUME.get());
        b.put(new BlockPos(2,1,0),GRAVITY_SCREEN.get());
        b.put(new BlockPos(2,0,0),PLANT_FRAME.get());
        // The second drop turns the line across the foreground.
        b.put(new BlockPos(3,1,0),WASH_FLUME.get());
        b.put(new BlockPos(3,1,1),WASH_FLUME.get());
        b.put(new BlockPos(3,0,1),MAGNETIC_DRUM.get());
        var rows=new ArrayList<Tile>(b.size());
        b.forEach((p,part)->{
            var base=part.defaultBlockState().setValue(VoxelPlantBlock.FORMED,true);
            for(var d:Direction.values())if(b.containsKey(p.relative(d)))base=base.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),true);
            base=((VoxelPlantBlock)part).formSurface(base,p,n->{var near=b.get(n);return near==null?null:near.defaultBlockState();});
            var wet=part instanceof GravityWash.Deck?base.setValue(GravityWash.Deck.MOVING,true):base;
            rows.add(new Tile(1.5-p.getX(),p.getY()-1,.5-p.getZ(),base,wet));
        });tiles=List.copyOf(rows);
    }
    ResearchScene.Layout layout(){return new ResearchScene.Layout(-28,23,4,3,2,.04f);}
    BenchStand stand(){return new BenchStand(4,2,-1.5f);}
    void draw(BenchRenderer.Canvas c,float tick){
        // One batch: screens use their drives for 40 ticks; the bottom drum runs to tick 100.
        int phase=Math.floorMod((int)tick,130);
        for(var t:tiles){boolean powered=phase<(t.idle.is(MAGNETIC_DRUM.get())?100:40);
            c.block(powered?t.wet:t.idle,t.x,t.y,t.z,1);}
    }
}
