package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.server.WireQuarry.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import org.jspecify.annotations.Nullable;

/// Two real waterboxes feed the travelling guide wheels from the fixed ends
/// of the rails. Their own fluid inventories are the entire water budget.
public final class QuarryCoolant extends VoxelPlantBlock implements ProcessBuffer.Host {
    static final String ROLE="wet_box"; public static final int DOSE=50;
    public QuarryCoolant(Properties p){super(p,FAMILY,ROLE,false);registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH));}
    @Override public int tankCapacity(){return 1000;}
    @Override public boolean waterFace(BlockState s,MachinePorts ignored,Direction side){return side!=null&&s.getValue(FORMED)&&!joined(s,side)&&s.getValue(FACE)!=side;}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACE);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getHorizontalDirection().getOpposite());}
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c){return box(.5,0,.5,15.5,9.9,15.5);}
    @Override protected void shellChanged(ServerLevel l,BlockPos p,BlockState s){FluidPipeBlock.refreshMachinePorts(l,p,s);LoomContact.refresh(l,p);}
    @Override protected InteractionResult useItemOn(ItemStack st,BlockState s,Level w,BlockPos p,Player player,InteractionHand h,BlockHitResult hit){
        if(!ProcessBuffer.bucket(st))return super.useItemOn(st,s,w,p,player,h,hit);
        return waterFace(s,null,hit.getDirection())?ProcessBuffer.interact(st,s,w,p,player,h,hit.getDirection()):InteractionResult.FAIL;
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){var tank=ProcessBuffer.get(l,p,false);return text("waterbox",tank==null?0:tank.waterMb());}
    record Pair(BlockPos a,BlockPos b) {
        boolean ready(ServerLevel l){var x=ProcessBuffer.get(l,a,false);var y=ProcessBuffer.get(l,b,false);return x!=null&&y!=null&&x.waterMb()>=DOSE&&y.waterMb()>=DOSE;}
    }
    private static @Nullable BlockPos at(VoxelPlant.Snapshot g,BlockPos guide){
        for(var dir:Direction.Plane.HORIZONTAL){var pos=guide.relative(dir);var p=g.parts().get(pos);
            if(p!=null&&p.role().equals(ROLE)&&p.state().getValue(FACE)==dir.getOpposite())return pos;}
        return null;
    }
    static @Nullable Pair of(VoxelPlant.Snapshot g,Span line){var a=at(g,line.owner());var b=at(g,line.homeEnd());return a==null||b==null||a.equals(b)?null:new Pair(a,b);}
}
