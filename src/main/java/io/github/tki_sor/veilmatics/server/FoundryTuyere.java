package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/// A water jacket with a flange on each exposed side. The jacket has no tank;
/// the real coolant lives in the one furnace core attached to the structure.
public final class FoundryTuyere extends VoxelPlantBlock {
    public FoundryTuyere(BlockBehaviour.Properties p){super(p,"foundry","coolant",false);}
    private record Drains(VoxelPlant.Snapshot graph,java.util.List<BlockPos> outside){}
    private static final java.util.Map<ProcessBuffer,Drains> DRAINS=new java.util.WeakHashMap<>();
    static void recover(ServerLevel l,ProcessBuffer core,VoxelPlant.Snapshot expected,int spent){
        if(core.isRemoved() || spent<=0 || VoxelPlant.read(l,core.getBlockPos())!=expected || !expected.formed())return;
        var drain=DRAINS.get(core);
        if(drain==null || drain.graph()!=expected){
            var candidates=new java.util.TreeSet<BlockPos>();
            for(var part:expected.parts().values()) if(part.state().getBlock() instanceof FoundryTuyere)
                for(var d:Direction.values())if(part.exposed(d))candidates.add(part.pos().relative(d));
            drain=new Drains(expected,java.util.List.copyOf(candidates));DRAINS.put(core,drain);
        }
        if(!drain.outside().isEmpty())RefluxStillBlock.captureAt(l,spent,drain.outside());
    }
    @Override protected void shellChanged(ServerLevel level,BlockPos pos,BlockState state){
        FluidPipeBlock.refreshMachinePorts(level,pos,state);
        LoomContact.refresh(level,pos);
        for(var side:Direction.values()){
            var q=pos.relative(side);var a=PowerCableBlock.loaded(level,q);
            if(a!=null&&a.getBlock() instanceof WashGalleryBlock){
                var fresh=WashGalleryBlock.connections(level,q,a);
                if(fresh!=a)level.setBlock(q,fresh,UPDATE_CLIENTS|UPDATE_KNOWN_SHAPE);
            }
        }
    }
    static @Nullable BlockPos owner(ServerLevel l,BlockPos p,@Nullable Direction face){
        if(face==null||!PowerCableBlock.activePosition(l,p))return null;
        var state=l.getBlockState(p);
        if(!(state.getBlock() instanceof FoundryTuyere))return null;
        var shape=VoxelPlant.read(l,p);
        var part=shape.parts().get(p);
        return shape.formed()&&part!=null&&part.exposed(face)&&shape.core()!=null
                &&PowerCableBlock.activePosition(l,shape.core())
                &&l.getBlockState(shape.core()).is(ContentRegistry.INDUCTION_HEARTH.get())?shape.core():null;
    }
    static @Nullable Tap port(ServerLevel l,BlockPos p,@Nullable Direction face){
        var core=owner(l,p,face);
        return core==null||face==null?null:new Tap(l,p.immutable(),face,core);
    }
    record Tap(ServerLevel level,BlockPos pos,Direction face,BlockPos core) implements ResourceHandler<FluidResource>{
        private @Nullable ResourceHandler<FluidResource> target(int slot){
            if(slot!=0||!core.equals(owner(level,pos,face)))return null;
            var buf=ProcessBuffer.get(level,core,false);
            return buf==null?null:buf.handler(null,false);
        }
        @Override public int size(){return 1;}
        @Override public long getAmountAsLong(int slot){var h=target(slot);return h==null?0:h.getAmountAsLong(0);}
        @Override public FluidResource getResource(int slot){return getAmountAsLong(slot)>0?FluidResource.of(Fluids.WATER):FluidResource.EMPTY;}
        @Override public long getCapacityAsLong(int slot,FluidResource fluid){var h=target(slot);return h==null?0:h.getCapacityAsLong(0,fluid);}
        @Override public boolean isValid(int slot,FluidResource fluid){var h=target(slot);return h!=null&&h.isValid(0,fluid);}
        @Override public int insert(int slot,FluidResource fluid,int n,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(fluid,n);
            var h=target(slot);return h==null?0:h.insert(0,fluid,n,tx);
        }
        @Override public int extract(int slot,FluidResource fluid,int n,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(fluid,n);return 0;
        }
    }
    @Override protected InteractionResult useItemOn(ItemStack item,BlockState s,Level level,BlockPos p,Player who,
                                                   InteractionHand hand,BlockHitResult hit){
        if(!ProcessBuffer.bucket(item))return super.useItemOn(item,s,level,p,who,hand,hit);
        if(!(level instanceof ServerLevel l))return InteractionResult.SUCCESS;
        var tap=port(l,p,hit.getDirection());
        if(tap==null||!(who instanceof ServerPlayer actor)||!MachinePorts.permitted(actor,l,p)
                ||!l.mayInteract(actor,tap.core())||!item.isComponentsPatchEmpty()
                ||Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return InteractionResult.FAIL;
        if(!FluidUtil.interactWithFluidHandler(actor,hand,p,tap,null))actor.sendOverlayMessage(readStatus(l,p,s));
        return InteractionResult.SUCCESS;
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState state){
        var shape=VoxelPlant.read(l,p);
        if(!shape.formed()||shape.core()==null)return shape.message();
        return Component.translatable("status.veilmatics.foundry_tuyere.fill",ProcessBuffer.water(l,shape.core()),
                ContentRegistry.INDUCTION_HEARTH.get().tankCapacity());
    }
}
