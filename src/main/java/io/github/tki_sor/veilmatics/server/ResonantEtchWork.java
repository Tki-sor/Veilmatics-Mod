package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.item.Item;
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

/// Two physically clamped workpieces are owned by this one bench until delivery.
/// A detached pole cannot advance it and a clogged belt cannot eat or duplicate it.
public final class ResonantEtchWork extends BlockEntity {
    private static final int INLET_LIMIT=2;
    private int progress,steel,crystals;
    private record Stock(int phase,int steel,int crystals){}
    private Stock state(){return new Stock(progress,steel,crystals);}
    private final SnapshotJournal<Stock> work=new SnapshotJournal<>(){
        @Override protected Stock createSnapshot(){return state();}
        @Override protected void revertToSnapshot(Stock n){progress=n.phase;steel=n.steel;crystals=n.crystals;}
        @Override protected void onRootCommit(Stock old){if(!old.equals(state()))setChanged();}
    };
    public ResonantEtchWork(BlockPos p,BlockState s){super(ContentRegistry.RESONANT_ETCH_WORK.get(),p,s);}
    int progress(){return progress;}
    int etchedInTray(){return crystals;}
    int steelInTray(){return steel;}
    private @Nullable ResourceHandler<ItemResource> port(ServerLevel l,Direction side,boolean sending){
        var p=worldPosition.relative(side);
        if(!PowerCableBlock.activePosition(l,p))return null;
        var face=side.getOpposite();
        var container=l.getCapability(Capabilities.Item.BLOCK,p,face);
        return container!=null||!sending?container:BeltPortTransfer.at(l,p,face,true);
    }
    private static boolean take(ResourceHandler<ItemResource> inventory,Item item,Transaction tx){
        var resource=ItemResource.of(item);
        for(int slot=0;slot<inventory.size();slot++)if(resource.equals(inventory.getResource(slot))
            &&inventory.extract(slot,resource,1,tx)==1)return true;
        return false;
    }
    private void gather(ServerLevel l,Direction in){
        var belt=BeltPortTransfer.at(l,worldPosition.relative(in),in.getOpposite(),false);
        if(belt==null)return;
        var piece=belt.getResource(0);
        boolean plate=piece.equals(ItemResource.of(ContentRegistry.MOON_STEEL.get()));
        boolean crystal=piece.equals(ItemResource.of(ContentRegistry.ETCHED_CRYSTAL.get()));
        if((!plate||steel==INLET_LIMIT)&&(!crystal||crystals==INLET_LIMIT))return;
        try(var tx=Transaction.openRoot()){
            if(belt.extract(0,piece,1,tx)!=1)return;
            work.updateSnapshots(tx);
            if(plate)steel++; else crystals++;
            tx.commit();
        }
    }
    private boolean takeMaterial(@Nullable ResourceHandler<ItemResource> input,boolean plate,Transaction tx){
        if((plate?steel:crystals)>0){
            work.updateSnapshots(tx);
            if(plate)steel--;else crystals--;
            return true;
        }
        return input!=null&&take(input,plate?ContentRegistry.MOON_STEEL.get():ContentRegistry.ETCHED_CRYSTAL.get(),tx);
    }
    private static boolean deliver(ResourceHandler<ItemResource> inventory,Transaction tx){
        var chip=ItemResource.of(ContentRegistry.ARCANE_CHIP.get());
        for(int slot=0;slot<inventory.size();slot++)if(inventory.insert(slot,chip,1,tx)==1)return true;
        return false;
    }
    boolean cycle(ServerLevel l,VoxelPlant.Snapshot s,LunariumStore source,ResonantEtchBlock.Rig rig){
        if(isRemoved()||!getBlockState().getValue(VoxelPlantBlock.FORMED)||Transaction.getLifecycle()!=Transaction.Lifecycle.NONE
                ||rig.positions().stream().anyMatch(p->SignalLanes.held(l,p)))return false;
        var out=port(l,rig.out(),true);
        if(progress==0){
            if(source.reserve()<ResonantEtchBlock.DOSES||out==null)return false;
            try(var quote=Transaction.openRoot()){if(!deliver(out,quote))return false;}
            var inlet=rig.out().getOpposite();
            var in=port(l,inlet,false);
            if(in==null)gather(l,inlet);
            try(var tx=Transaction.openRoot()){
                if(!takeMaterial(in,false,tx)||!takeMaterial(in,true,tx)
                        ||!source.spend(l,s,ResonantEtchBlock.DOSES,tx))return false;
                work.updateSnapshots(tx);progress=1;tx.commit();
            }
            return true;
        }
        if(progress<ResonantEtchBlock.STROKES){
            progress++;setChanged();return true;
        }
        if(out==null)return false;
        try(var tx=Transaction.openRoot()){
            if(!deliver(out,tx)||VoxelPlant.read(l,s.core())!=s)return false;
            work.updateSnapshots(tx);progress=0;tx.commit();
        }
        FrontierOrders.arcaneChipDelivered(l);
        return false;
    }
    @Override public void preRemoveSideEffects(BlockPos p,BlockState s){
        if(level instanceof ServerLevel l){
            int bound=progress>0?1:0;
            drop(l,p,ContentRegistry.MOON_STEEL.get(),steel+bound);
            drop(l,p,ContentRegistry.ETCHED_CRYSTAL.get(),crystals+bound);
            progress=steel=crystals=0;
        }
        super.preRemoveSideEffects(p,s);
    }
    private static void drop(ServerLevel l,BlockPos p,Item item,int amount){
        if(amount>0)Containers.dropItemStack(l,p.getX()+.5,p.getY()+.5,p.getZ()+.5,new net.minecraft.world.item.ItemStack(item,amount));
    }
    @Override protected void saveAdditional(ValueOutput o){
        super.saveAdditional(o);o.putInt("resonant_etch_stroke",progress);
        o.putInt("resonant_belt_steel",steel);o.putInt("resonant_belt_crystal",crystals);
    }
    @Override protected void loadAdditional(ValueInput i){
        super.loadAdditional(i);progress=Math.clamp(i.getIntOr("resonant_etch_stroke",0),0,ResonantEtchBlock.STROKES);
        steel=Math.clamp(i.getIntOr("resonant_belt_steel",0),0,INLET_LIMIT);
        crystals=Math.clamp(i.getIntOr("resonant_belt_crystal",0),0,INLET_LIMIT);
    }
}
