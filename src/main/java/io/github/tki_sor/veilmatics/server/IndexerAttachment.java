package io.github.tki_sor.veilmatics.server;
import net.minecraft.core.*;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.*;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

/// A low roller saddle is not a full cube. Its end of the rotating
/// platen is solid only when attached to the actual formed table.
public final class IndexerAttachment extends Block {
    private final boolean ram;
    private static final VoxelShape FOOT=Shapes.or(box(1,0,1,15,1.5,15),box(2.4,1.5,2.4,13.6,4.3,13.6),box(4.5,4.3,6.3,11.5,5.05,9.7));
    private static final VoxelShape HEAD=Shapes.or(box(1.5,0,1.5,14.5,2,14.5),box(3.75,2,3.75,12.25,11.5,12.25));
    private static final VoxelShape[] TRACK=new VoxelShape[4];
    static{
        for(var d:Direction.Plane.HORIZONTAL){
            double x=8+4*d.getStepX(),z=8+4*d.getStepZ();
            TRACK[d.get2DDataValue()]=Shapes.or(FOOT,box(x-4,4,z-4,x+4,8,z+4));
        }
    }
    public IndexerAttachment(Properties p,boolean ram){super(p);this.ram=ram;}
    @Override protected VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext ctx){
        if(ram)return HEAD;
        for(var d:Direction.Plane.HORIZONTAL){
            if(level.getBlockEntity(pos.relative(d)) instanceof IndexCarrier c && c.formed())return TRACK[d.get2DDataValue()];
        }
        return FOOT;
    }
}
