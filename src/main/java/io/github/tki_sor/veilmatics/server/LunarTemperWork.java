package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// Each physical clamp holds its actual committed plate, not a copy in a
/// central list. Pause, unload, rotate and reconnect preserve paid progress.
public final class LunarTemperWork extends BlockEntity {
    static final int FINISH=MoonCycle.steelTicks(false)/MoonCycle.STEP;
    private int progress;
    private long lastTurn;
    private final SnapshotJournal<Integer> work=new SnapshotJournal<>(){
        @Override protected Integer createSnapshot(){return progress;}
        @Override protected void revertToSnapshot(Integer old){progress=old;}
        @Override protected void onRootCommit(Integer old){if(old!=progress)setChanged();}
    };
    public LunarTemperWork(BlockPos p,BlockState s){super(ContentRegistry.LUNAR_TEMPER_WORK.get(),p,s);}
    int progress(){return progress;}
    private @Nullable ResourceHandler<ItemResource> port(ServerLevel level,Direction face){
        var at=worldPosition.relative(face);
        return PowerCableBlock.loaded(level,at)==null?null:level.getCapability(Capabilities.Item.BLOCK,at,face.getOpposite());
    }
    private boolean insert(ResourceHandler<ItemResource> output,ItemResource steel,Transaction tx){
        for(int i=0;i<output.size();i++)if(output.insert(i,steel,1,tx)==1)return true;
        return false;
    }
    void step(ServerLevel l,VoxelPlant.Snapshot hall,LunariumStore light,VoxelPlant.Part cell){
        if(isRemoved() || !LunarTemperBlock.reaches(cell) || SignalLanes.held(l,worldPosition)
                || Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return;
        long now=l.getGameTime();
        if(now-lastTurn<MoonCycle.STEP)return;
        lastTurn=now;
        var d=cell.state().getValue(LunarTemperBlock.FACING);
        var output=port(l,d);
        var steel=ItemResource.of(ContentRegistry.MOON_STEEL.get());
        if(progress==0) {
            if(light.reserve()==0 || output==null)return;
            try(var check=Transaction.openRoot()){
                if(!insert(output,steel,check))return; // roll back the preflight
            }
            var input=port(l,d.getOpposite());
            if(input==null)return;
            var plate=ItemResource.of(ContentRegistry.IRON_PLATE.get());
            try(var tx=Transaction.openRoot()){
                int source=-1;
                for(int i=0;i<input.size();i++) if(plate.equals(input.getResource(i))&&input.getAmountAsLong(i)>0){source=i;break;}
                if(source<0 || input.extract(source,plate,1,tx)!=1 || !light.spend(l,hall,1,tx))return;
                work.updateSnapshots(tx);
                progress=1;tx.commit();
            }
        } else if(progress<FINISH){
            progress++;setChanged();
        } else if(output!=null) {
            try(var tx=Transaction.openRoot()){
                if(!insert(output,steel,tx) || VoxelPlant.read(l,hall.core())!=hall || isRemoved())return;
                work.updateSnapshots(tx);
                progress=0;tx.commit();
            }
            FrontierOrders.steel(l,worldPosition);
        }
        LunarTemperBlock.gauge(l,worldPosition,Math.min(4,progress));
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state) {
        if(level instanceof ServerLevel l && progress>0){
            // A broken fixture returns its one physical workpiece, not the
            // already paid moonlight or an uncompleted piece of moonsteel.
            progress=0;
            Containers.dropItemStack(l,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,
                    ContentRegistry.IRON_PLATE.get().getDefaultInstance());
        }
        super.preRemoveSideEffects(pos,state);
    }
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);o.putInt("tempering_ticks",progress);}
    @Override protected void loadAdditional(ValueInput in){super.loadAdditional(in);progress=Math.clamp(in.getIntOr("tempering_ticks",0),0,FINISH);}
}
