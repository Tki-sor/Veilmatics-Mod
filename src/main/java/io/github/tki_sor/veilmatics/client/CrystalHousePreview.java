package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.client.processscene.*;
import io.github.tki_sor.veilmatics.server.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/// The open middle is a real passage between the two receiving sides. The
/// example uses the same racks, minerals and sorted outlets as a working yard.
final class CrystalHousePreview {
    private record Tile(BlockPos p,BlockState s){}
    private final List<Tile> visible;
    private final int angle;
    private static BlockState header(Direction d,int kind){
        return BRINE_HEADER.get().defaultBlockState().setValue(BrineWorksBlock.Port.FACING,d).setValue(BrineWorksBlock.Port.MODE,kind);
    }
    CrystalHousePreview(String focus){
        angle=focus.equals("brine_header")?142:-40;
        var cells=new LinkedHashMap<BlockPos,BlockState>();var p=BlockPos.ZERO;
        for(int x=0;x<5;x++)for(int z=0;z<3;z++)if(x==0||x==4||z==0||z==2)cells.put(p.offset(x,0,z),PLANT_FRAME.get().defaultBlockState());
        cells.put(p.east(2),BRINE_WORKS.get().defaultBlockState());
        cells.put(p.offset(2,1,0),BRINE_VAT.get().defaultBlockState());cells.put(p.offset(2,2,0),BRINE_VAT.get().defaultBlockState());
        cells.put(p,header(Direction.WEST,0));cells.put(p.east(4),header(Direction.EAST,0));
        for(int k=1;k<=2;k++){
            cells.put(p.offset(2*k-1,1,0),GROWTH_RACK.get().defaultBlockState().setValue(BrineWorksBlock.Rack.SEED,k));
            cells.put(p.offset(4*(k-1),0,2),header(Direction.SOUTH,k+1));
        }
        var list=new ArrayList<Tile>();
        cells.forEach((pos,s)->{
            var model=s.setValue(VoxelPlantBlock.FORMED,true);boolean outside=false;
            for(var face:Direction.values()){boolean neighbor=cells.containsKey(pos.relative(face));outside|=!neighbor;
                model=model.setValue(switch(face){case EAST->BlockStateProperties.EAST;case WEST->BlockStateProperties.WEST;case NORTH->BlockStateProperties.NORTH;
                    case SOUTH->BlockStateProperties.SOUTH;case UP->BlockStateProperties.UP;case DOWN->BlockStateProperties.DOWN;},neighbor);}
            if(outside)list.add(new Tile(pos,model));
        });visible=List.copyOf(list);
    }
    ResearchScene.Layout layout(){return new ResearchScene.Layout(angle,29,5,3,3,.04f);}
    BenchStand stand(){return new BenchStand(5,3,-1.5);}
    void draw(BenchRenderer.Canvas c,float ticks){
        double t=WorkshopMotion.reduced()?.62:(ticks%160)/160;
        for(var tile:visible){
            var p=tile.p();var s=tile.s();
            if(s.getBlock() instanceof BrineWorksBlock.Vat){
                int fill=(int)(t<.28?8*t/.28:t<.78?8-2*(t-.28)/.5:6*(1-(t-.78)/.22));
                s=s.setValue(BrineWorksBlock.Vat.LEVEL,Math.clamp(fill-4*(p.getY()-1),0,4));
            }
            if(s.getBlock() instanceof BrineWorksBlock.Rack){
                int kind=s.getValue(BrineWorksBlock.Rack.SEED),stage=t<.28||t>.9?0:2*(kind-1)+(t<.64?1:2);
                s=s.setValue(BrineWorksBlock.Rack.GROWTH,stage);
            }
            c.block(s,2.-p.getX(),p.getY()-1.,1.-p.getZ(),1.);
        }
    }
}
