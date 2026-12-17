package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.*;

/// Open indexing cradle. Its horizontal turntable feeds either side or the
/// short vertical rack; every connected ordinary way must point into the cradle.
public final class TraverseIndexBlock extends VoxelPlantBlock implements ProcessBuffer.Host, TraverseTrack {
    private static final VoxelShape BODY=Shapes.or(box(1,3,1,15,6.5,15),box(3,6,3,13,8.8,13),
            box(1.5,1,1.5,4,12,4),box(12,1,12,14.5,12,14.5));
    public TraverseIndexBlock(Properties properties){super(properties,"precision","traverse",false);}
    @Override public boolean leads(BlockState state,Direction face){return true;}
    @Override public int tankCapacity(){return 0;}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){return BODY;}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState st){
        int edges=0;
        for(var face:Direction.values()){
            var n=PowerCableBlock.loaded(l,p.relative(face));if(n!=null&&TraverseTrack.joins(st,face,n))edges++;
        }
        var b=ProcessBuffer.get(l,p,false);
        return FormedBoring.guideStatus(l,p,Component.translatable(b!=null&&b.toolCar!=null?"status.veilmatics.traverse_index.occupied":"status.veilmatics.traverse_index.routes",edges));
    }
}
