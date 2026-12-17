package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/// Both the truss silhouette and the pick shape follow the actual assembly.
public final class WindMastBlock extends VoxelPlantBlock {
    private static final VoxelShape CENTER=box(4.5,5,4.5,11.5,11,11.5);
    private static final VoxelShape BARE=Shapes.or(CENTER,box(4,0,4,5.6,16,5.6),box(10.4,0,4,12,16,5.6),box(4,0,10.4,5.6,16,12),box(10.4,0,10.4,12,16,12));
    private static final net.minecraft.core.Direction[] SIDES=net.minecraft.core.Direction.values();
    private static final VoxelShape[] MASKS=new VoxelShape[64];
    static {
        var arms=Shapes.rotateAll(box(4.5,5,0,11.5,11,6));
        for(int n=0;n<MASKS.length;n++){
            var shape=CENTER;
            for (var face:SIDES) if((n & 1<<face.ordinal())!=0)shape=Shapes.or(shape,arms.get(face));
            MASKS[n]=shape;
        }
    }
    public WindMastBlock(Properties p){super(p,"wind","girder",false);}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){
        if(!s.getValue(FORMED))return BARE;
        int mask=0;
        for(var face:SIDES) if(s.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(face)))mask|=1<<face.ordinal();
        return MASKS[mask];
    }
}
