package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/// No tick, no side inventory. A barrel supplies two plain wires once. They
/// belong to this mandrel until its second half-stroke has a real receiver.
public final class WindingCharge extends BlockEntity {
    private boolean loaded;
    private long changedAt=-100;
    public WindingCharge(BlockPos p,BlockState s){super(ContentRegistry.WINDING_CHARGE.get(),p,s);}
    public boolean loaded(){return loaded;}
    public long changedAt(){return changedAt;}
    /// Only an open machine instrument samples these neighboring spindles. Nothing
    /// is ticked or sent to other clients just to animate the drawing.
    static int instrument(ServerLevel level,BlockPos mill){
        int shown=0,loadedMask=0;long now=level.getGameTime();
        for(Direction side:Direction.values()){
            var h=at(level,mill,side);
            if(h==null)continue;
            if(h.loaded)loadedMask|=1<<side.ordinal();
            shown=Math.max(shown,Math.round(h.course(now,0)*24));
        }
        return (shown<<6)|loadedMask;
    }
    /// -1 is an empty mandrel. A half-wound workpiece remains on the spindle
    /// until the second paid stroke can discharge it, even across a reload.
    public float course(long now,float partial){
        float age=(now-changedAt)+partial;
        if(loaded)return .5f*Math.clamp(age/5f,0,1);
        return age>=0&&age<5?.5f+.5f*Math.clamp(age/3.4f,0,1):-1;
    }
    static WindingCharge at(Level level,BlockPos bench,Direction side){
        var p=bench.relative(side);
        var s=PowerCableBlock.loaded(level,p);
        if(s==null || !WindingHeadBlock.pointsAt(s,side.getOpposite()))return null;
        return level.getBlockEntity(p) instanceof WindingCharge h && !h.isRemoved()?h:null;
    }
    static int workMask(ServerLevel level,BlockPos bench,int physical,boolean held){
        int found=0;for(int bits=physical;bits!=0;bits&=bits-1){
            int bit=Integer.lowestOneBit(bits);
            var h=at(level,bench,StripPayoffBlock.side(bit));
            if(h!=null && h.loaded==held)found|=bit;
        }return found;
    }
    void change(boolean held,long now){
        loaded=held;changedAt=now;setChanged();
        if(level instanceof ServerLevel l){var s=getBlockState();l.sendBlockUpdated(worldPosition,s,s,Block.UPDATE_CLIENTS);}
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState s){
        if(loaded && level instanceof ServerLevel l){
            loaded=false;Block.popResource(l,pos,new ItemStack(ContentRegistry.COPPER_WIRE.get(),2));
        }
        super.preRemoveSideEffects(pos,s);
    }
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);o.putBoolean("held",loaded);o.putLong("changed_at",changedAt);}
    @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);loaded=i.getBooleanOr("held",false);changedAt=i.getLongOr("changed_at",-100);}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries){return saveWithoutMetadata(registries);}
}
