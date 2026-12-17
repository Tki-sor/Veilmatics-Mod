package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.processscene.BenchRenderer;
import io.github.tki_sor.veilmatics.client.processscene.BenchStand;
import io.github.tki_sor.veilmatics.server.*;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/// Use the actual component meshes and the same two example bills as the furnace yard.
/// Hide interior-only frames. An empty maintenance aisle stays visibly empty from either end.
final class GlassworksExhibit{
    private record Tile(BlockPos p,BlockState s){}
    private final GlassworksLayouts.Sample body;
    private final List<Tile> hull;
    private final String pick;
    GlassworksExhibit(String pick){
        this.pick=pick;body=GlassworksLayouts.exhibit(BlockPos.ZERO,pick.endsWith("bath")||pick.endsWith("electrode")?3:5);
        var tiles=new ArrayList<Tile>();
        for(var e:body.cells().entrySet()){
            var p=e.getKey();var s=e.getValue().setValue(VoxelPlantBlock.FORMED,true);boolean outside=false;
            for(var side:Direction.values()){
                boolean wall=body.cells().containsKey(p.relative(side));outside|=!wall;
                s=s.setValue(switch(side){case EAST->BlockStateProperties.EAST;case WEST->BlockStateProperties.WEST;
                    case NORTH->BlockStateProperties.NORTH;case SOUTH->BlockStateProperties.SOUTH;case UP->BlockStateProperties.UP;case DOWN->BlockStateProperties.DOWN;},wall);
            }
            if(outside)tiles.add(new Tile(p,s));
        }hull=List.copyOf(tiles);
    }
    ResearchScene.Layout layout(){return new ResearchScene.Layout(pick.endsWith("mouth")?48:-57,25,body.size(),body.size(),body.size(),.065f);}
    BenchStand stand(){return new BenchStand(body.size(),body.size(),-.5*body.size());}
    void draw(BenchRenderer.Canvas c,float tick){
        double half=(body.size()-1)*.5, phase=WorkshopMotion.reduced()?.45:(tick%180)/180.;
        int n=body.baths().size();double total=phase<.64?phase/.64:phase<.78?1:1-(phase-.78)/.22;
        for(var part:hull){
            var p=part.p;var s=part.s;
            if(s.getBlock() instanceof GlassworksBlock.Bath){int i=body.baths().indexOf(p);s=s.setValue(GlassworksBlock.Bath.MELT,Math.clamp((int)(total*n*4)-4*i,0,4));}
            if(s.getBlock() instanceof GlassworksBlock.Electrode)s=s.setValue(GlassworksBlock.Electrode.LIT,phase<.64);
            c.block(s,half-p.getX(),p.getY()-half,half-p.getZ(),1);
        }
    }
}
