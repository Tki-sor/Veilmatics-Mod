package io.github.tki_sor.veilmatics.client.processscene;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import io.github.tki_sor.veilmatics.client.WorkshopMotion;
import io.github.tki_sor.veilmatics.server.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/// Section through a sloping package line, not a fixed structure template. The
/// exposed head shows the common drum and the lower section shows optional roll.
public final class PaperFloorExhibit {
    private final Map<BlockPos,BlockState> cells;
    private final boolean pressure,bamboo;
    private final BlockPos work;
    public PaperFloorExhibit(boolean pressure,boolean bamboo){
        this.pressure=pressure;this.bamboo=bamboo;
        var head=BlockPos.ZERO;var lead=head.east();var bend=lead.south();work=bend.below();
        var map=new LinkedHashMap<BlockPos,BlockState>();
        map.put(head,CLAY_WASHER.get().defaultBlockState().setValue(ClayWorks.FACING,EAST));
        map.put(lead,FORMING_WIRE.get().defaultBlockState());map.put(bend,FORMING_WIRE.get().defaultBlockState());
        map.put(work,FORMING_WIRE.get().defaultBlockState());var drain=work.below();
        map.put(drain,FILTER_PLATEN.get().defaultBlockState().setValue(ClayWorks.FACING,SOUTH));
        // The loaded wire must have a real overhead roll or an unobstructed sky.
        // Place it one cell downstream of the drop, not beneath the feed wire.
        var out=work.south();map.remove(drain);
        map.put(out,FORMING_WIRE.get().defaultBlockState());map.put(out.below(),FILTER_PLATEN.get().defaultBlockState().setValue(ClayWorks.FACING,SOUTH));
        if(pressure)map.put(out.above(),COUCH_ROLL.get().defaultBlockState().setValue(ClayWorks.FACING,SOUTH));
        var formed=new LinkedHashMap<BlockPos,BlockState>();
        map.forEach((p,s)->{var shape=s.setValue(VoxelPlantBlock.FORMED,true);for(var d:Direction.values())shape=shape.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(d),map.containsKey(p.relative(d)));formed.put(p,shape);});
        var cooked=new LinkedHashMap<BlockPos,BlockState>();formed.forEach((p,s)->cooked.put(p,((VoxelPlantBlock)s.getBlock()).formSurface(s,p,formed::get)));
        cooked.put(head.south(),SHAFT.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS,Axis.Z));
        cooked.put(head.west(),Blocks.BARREL.defaultBlockState());
        cooked.put(head.north(),AQUEDUCT.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,SOUTH).setValue(AqueductBlock.WATER,1));
        cooked.put(out.below().south(),BELT.get().defaultBlockState().setValue(TransportBlock.FACING,SOUTH));
        cooked.put(out.below().south(2),Blocks.BARREL.defaultBlockState());
        cells=Collections.unmodifiableMap(cooked);
    }
    public BenchStand stand(){return new BenchStand(6,7,-2.51);}
    public void draw(BenchRenderer.Canvas c,float tick){drawPhase(c,Math.floorMod((int)tick,3*ClayWorks.STEP)/(float)(3*ClayWorks.STEP));}
    void drawPhase(BenchRenderer.Canvas c,float phase){
        float t=WorkshopMotion.reduced()?.68f:phase;
        int stage=t<.13?0:t<.4?1:t<.69?2:t<.9?3:0;var end=work.south();
        for(var e:cells.entrySet()){
            var p=e.getKey();var s=e.getValue();
            if(p.equals(end))s=s.setValue(ClayWorks.STAGE,stage).setValue(PaperMill.BAMBOO,bamboo&&stage==1);
            else if(pressure&&p.equals(end.above()))s=s.setValue(PaperMill.NIP,t>.65&&t<.86);
            if(s.is(BELT.get()))c.belt(s,SOUTH,NORTH,.4-p.getX(),.3+p.getY(),1.6-p.getZ());
            else c.block(s,.4-p.getX(),.3+p.getY(),1.6-p.getZ(),1);
        }
    }
}
