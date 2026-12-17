package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import io.github.tki_sor.veilmatics.server.WarehouseBlock;
import io.github.tki_sor.veilmatics.server.WarehouseLayouts;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/// A buildable warehouse section. Stock markings illustrate real storage
/// bands; this model never represents the player's live inventories.
final class WarehouseExhibit {
    private record Skin(BlockPos pos,BlockState state){}
    private final int n;
    private final List<Skin> visible;
    WarehouseExhibit(boolean expanded){
        this(WarehouseLayouts.example(expanded?5:3));
    }
    WarehouseExhibit(WarehouseLayouts.Example sample){
        n=sample.width();
        var cells=sample.cells();
        var skins=new ArrayList<Skin>();
        for(var entry:cells.entrySet()){
            var p=entry.getKey();
            var s=entry.getValue().setValue(VoxelPlantBlock.FORMED,true);
            boolean face=false;
            for(var d:Direction.values()){
                boolean joined=cells.containsKey(p.relative(d));
                s=s.setValue(switch(d){case DOWN->BlockStateProperties.DOWN;case UP->BlockStateProperties.UP;
                    case NORTH->BlockStateProperties.NORTH;case SOUTH->BlockStateProperties.SOUTH;
                    case WEST->BlockStateProperties.WEST;case EAST->BlockStateProperties.EAST;},joined);
                face|=!joined;
            }
            if(!face)continue;
            if(s.getBlock() instanceof WarehouseBlock.Bay){
                var band=Math.floorMod(sample.shelves().indexOf(p)+2,5);
                s=s.setValue(WarehouseBlock.Bay.BAND,band);
            }
            skins.add(new Skin(p,s));
        }
        visible=List.copyOf(skins);
    }
    ResearchScene.Layout layout(){return new ResearchScene.Layout(-37,34,n,n,n,.09f);}
    BenchStand stand(){return new BenchStand(n,n,-n*.5);}
    void draw(BenchRenderer.Canvas canvas){
        double mid=(n-1)*.5;
        for(var skin:visible){
            var p=skin.pos();
            canvas.block(skin.state(),mid-p.getX(),p.getY()-mid,mid-p.getZ(),1);
        }
    }
}
