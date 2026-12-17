package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

/// Show two buildable configurations. Selecting a port shows the compact
/// foundry, selecting another crucible or winding shows the added upper bath.
/// Each cell uses the model picked by its actual joined faces, just as in-world.
final class FoundrySpecimen {
    record Tile(BlockPos pos, BlockState state){}
    private final int span;
    private final List<Tile> tiles;
    FoundrySpecimen(boolean expanded){this(expanded,false);}
    FoundrySpecimen(boolean expanded,boolean preheated){
        span=expanded?5:3;
        var blocks=new LinkedHashMap<BlockPos,Block>();
        for(int x=0;x<3;x++)for(int y=0;y<3;y++)for(int z=0;z<3;z++)
            if(y==0 || z==2&&(y==2||x==0||x==2))blocks.put(new BlockPos(x,y,z),PLANT_FRAME.get());
        blocks.put(BlockPos.ZERO,INDUCTION_HEARTH.get());
        blocks.put(new BlockPos(0,1,0),CHARGE_HATCH.get());
        blocks.put(new BlockPos(2,1,0),CASTING_TAP.get());
        blocks.put(new BlockPos(1,0,0),HEARTH_WINDING.get());
        blocks.put(new BlockPos(1,1,0),MELT_CRUCIBLE.get());
        if(preheated)blocks.put(new BlockPos(1,2,0),CHARGE_REGENERATOR.get());
        if(expanded){
            blocks.put(new BlockPos(3,0,2),PLANT_FRAME.get());
            for(int y=0;y<=4;y++)blocks.put(new BlockPos(4,y,2),PLANT_FRAME.get());
            blocks.put(new BlockPos(4,4,3),HEARTH_WINDING.get());
            blocks.put(new BlockPos(4,4,4),MELT_CRUCIBLE.get());
            // A contiguous upper bath actually spans these two vessels.
            blocks.put(new BlockPos(3,4,4),MELT_CRUCIBLE.get());
            blocks.put(new BlockPos(3,3,4),HEARTH_WINDING.get());
        }
        var list=new ArrayList<Tile>(blocks.size());
        blocks.forEach((pos,part)->{
            var shell=part.defaultBlockState().setValue(VoxelPlantBlock.FORMED,true);
            for(var d:Direction.values())if(blocks.containsKey(pos.relative(d)))shell=shell.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),true);
            shell=((VoxelPlantBlock)part).formSurface(shell,pos,q->{
                var neighbor=blocks.get(q);return neighbor==null?null:neighbor.defaultBlockState();
            });
            list.add(new Tile(pos,shell));
        });
        tiles=List.copyOf(list);
    }
    ResearchScene.Layout layout(){return new ResearchScene.Layout(-34,25,span,span,span,.02f);}
    BenchStand stand(){return new BenchStand(span,span,-span*.5);}
    void draw(BenchRenderer.Canvas c){
        double mid=(span-1)*.5;
        for(var t:tiles){var p=t.pos(); c.block(t.state(),mid-p.getX(),p.getY()-mid,mid-p.getZ(),1);}
    }
}
