package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import io.github.tki_sor.veilmatics.client.processscene.*;
import io.github.tki_sor.veilmatics.server.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/// A marine steam head, a low effect and a second pair mounted above its condenser.
/// Only the components touch. The space between port, upper tube bank and shed stays open.
final class CoastalStillExhibit {
    private record Element(BlockPos pos,BlockState state){}
    private final List<Element> hull=new ArrayList<>();
    CoastalStillExhibit(){
        Map<BlockPos,BlockState> cells=new LinkedHashMap<>();var p=BlockPos.ZERO;var upper=p.east(2).above();
        cells.put(p,COASTAL_STILL.get().defaultBlockState());cells.put(p.east(),FLASH_VESSEL.get().defaultBlockState());
        cells.put(p.east(2),DISTILLER_BUNDLE.get().defaultBlockState());cells.put(upper,FLASH_VESSEL.get().defaultBlockState());
        cells.put(upper.south(),DISTILLER_BUNDLE.get().defaultBlockState());var port=DESAL_PORT.get().defaultBlockState();
        cells.put(p.east().south(),port.setValue(CoastalStillBlock.Port.FACING,Direction.DOWN));
        cells.put(p.east(2).south(),port.setValue(CoastalStillBlock.Port.FACING,Direction.DOWN).setValue(CoastalStillBlock.Port.MODE,2));
        cells.put(p.north(),port.setValue(CoastalStillBlock.Port.FACING,Direction.NORTH).setValue(CoastalStillBlock.Port.MODE,1));
        cells.forEach((pos,s)->{
            var mesh=s.setValue(VoxelPlantBlock.FORMED,true);
            for(var f:Direction.values())mesh=mesh.setValue(switch(f){case NORTH->BlockStateProperties.NORTH;case SOUTH->BlockStateProperties.SOUTH;case WEST->BlockStateProperties.WEST;case EAST->BlockStateProperties.EAST;case UP->BlockStateProperties.UP;case DOWN->BlockStateProperties.DOWN;},cells.containsKey(pos.relative(f)));
            hull.add(new Element(pos,mesh));
        });
    }
    ResearchScene.Layout layout(){return new ResearchScene.Layout(-48,25,4,3,4,.07f);}
    BenchStand stand(){return new BenchStand(4,3,-1.5);}
    void draw(BenchRenderer.Canvas c,float tick){
        for(var e:hull){var pos=e.pos;var s=e.state;
            float phase=WorkshopMotion.reduced()?.55f:((tick+120-20*pos.getY())%120)/120f;
            if(s.getBlock() instanceof CoastalStillBlock.Vessel)s=s.setValue(CoastalStillBlock.Vessel.CHARGE,phase<.16?0:phase<.42?1:phase<.60?2:3);
            if(s.getBlock() instanceof CoastalStillBlock.Bundle)s=s.setValue(CoastalStillBlock.Bundle.ACTIVE,phase>.60&&phase<.90);
            c.block(s,1-pos.getX(),pos.getY()-.65,-pos.getZ(),1);
        }
    }
}
