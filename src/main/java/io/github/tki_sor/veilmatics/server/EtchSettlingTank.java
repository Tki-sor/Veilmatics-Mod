package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/// Recovered rinse is installed in—and can only be pumped out of—this
/// physical trap. The rinse payment and captured amount share a root receipt.
public final class EtchSettlingTank extends BlockEntity {
    public static final int CAPACITY = 2000;
    public static final int RECOVERED_PER_BATCH = 125;
    private static final FluidResource WATER=FluidResource.of(Fluids.WATER);
    private int volume;
    private final SnapshotJournal<Integer> meter=new SnapshotJournal<>() {
        @Override protected Integer createSnapshot(){return volume;}
        @Override protected void revertToSnapshot(Integer before){volume=before;}
        @Override protected void onRootCommit(Integer before){
            if(before==volume||isRemoved())return;
            setChanged();display();
        }
    };

    public EtchSettlingTank(BlockPos p,BlockState state){super(ContentRegistry.ETCH_SETTLING_TANK.get(),p,state);}
    public int volume(){return volume;}

    private void display(){
        if(level instanceof ServerLevel l){
            var s=getBlockState();int band=Math.clamp(Math.ceilDiv(volume,CAPACITY/4),0,4);
            if(s.hasProperty(EtchingPart.Settler.WATER_LEVEL)&&s.getValue(EtchingPart.Settler.WATER_LEVEL)!=band)
                l.setBlock(worldPosition,s.setValue(EtchingPart.Settler.WATER_LEVEL,band),Block.UPDATE_CLIENTS);
        }
    }
    @Override public void onLoad(){super.onLoad();display();}

    static void collect(ServerLevel l,VoxelPlant.Snapshot shape,BlockPos bath,TransactionContext tx){
        var part=shape.parts().get(bath);var below=bath.below();
        if(part==null||!part.role().equals(EtchingPart.BATH)||part.exposed(Direction.DOWN))return;
        if(!shape.parts().containsKey(below)||SignalLanes.held(l,below))return;
        storePaid(l,below,tx);
    }

    static int connectedTrap(ServerLevel l,VoxelPlant.Snapshot shape,BlockPos destination,TransactionContext tx){
        var part=shape.parts().get(destination);
        if(part==null||!(part.state().getBlock() instanceof EtchingPart.Settler)||!EtchingPart.reaches(part)
                ||SignalLanes.held(l,destination))return 0;
        return storePaid(l,destination,tx);
    }

    private static int storePaid(ServerLevel l,BlockPos at,TransactionContext tx){
        if(!(TransportBlockEntity.present(l,at) instanceof EtchSettlingTank trap))return 0;
        int captured=Math.min(RECOVERED_PER_BATCH,CAPACITY-trap.volume);
        if(captured>0){trap.meter.updateSnapshots(tx);trap.volume+=captured;}
        return captured;
    }

    public static @Nullable Drain drain(ServerLevel l,BlockPos p,@Nullable Direction face){
        var block=PowerCableBlock.loaded(l,p);
        if(block==null||!(block.getBlock() instanceof EtchingPart.Settler)||!block.getValue(VoxelPlantBlock.FORMED))return null;
        var outlet=block.getValue(EtchingPart.Port.FACING);
        if(face!=null&&face!=outlet||VoxelPlantBlock.joined(block,outlet))return null;
        var shape=VoxelPlant.read(l,p);var part=shape.parts().get(p);
        if(!shape.formed()||part==null||!part.exposed(outlet)||SignalLanes.held(l,p)
                ||!(TransportBlockEntity.present(l,p) instanceof EtchSettlingTank tank))return null;
        return new Drain(l,p.immutable(),outlet,tank);
    }

    record Drain(ServerLevel level,BlockPos pos,Direction side,EtchSettlingTank owner) implements ResourceHandler<FluidResource>{
        private boolean valid(int slot){
            var now=slot==0?drain(level,pos,side):null;
            return now!=null&&now.owner==owner;
        }
        @Override public int size(){return 1;}
        @Override public FluidResource getResource(int slot){return getAmountAsLong(slot)>0?WATER:FluidResource.EMPTY;}
        @Override public long getAmountAsLong(int slot){return valid(slot)?owner.volume:0;}
        @Override public long getCapacityAsLong(int slot,FluidResource f){return isValid(slot,f)?CAPACITY:0;}
        @Override public boolean isValid(int slot,FluidResource f){return valid(slot)&&WATER.equals(f);}
        @Override public int insert(int slot,FluidResource f,int mb,TransactionContext tx){return 0;}
        @Override public int extract(int slot,FluidResource f,int mb,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(f,mb);
            if(!isValid(slot,f))return 0;
            int actual=Math.min(mb,owner.volume);
            if(actual>0){owner.meter.updateSnapshots(tx);owner.volume-=actual;}
            return actual;
        }
    }
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);o.putInt("wash_return",volume);}
    @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);volume=Math.clamp(i.getIntOr("wash_return",0),0,CAPACITY);}
}
