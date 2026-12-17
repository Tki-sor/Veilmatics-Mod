package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.server.LunariumPart.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.VanillaContainerWrapper;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// The existing eight collection steps still buy one cell. Captured light
/// can keep the production hall running after sunrise.
public final class LunariumStore extends BlockEntity {
    private static final int CELL=MoonCycle.CAPACITY, BANK_CAPACITY=CELL*4, MAX=VoxelPlant.PART_LIMIT*BANK_CAPACITY;
    private int reserve, offset, roofCapacity;
    private boolean busy;
    private VoxelPlant.@Nullable Snapshot last;
    private List<VoxelPlant.Part> aperture=List.of(), intake=List.of(), outlet=List.of(), banks=List.of();
    private final SnapshotJournal<Integer> ledger=new SnapshotJournal<>() {
        @Override protected Integer createSnapshot(){return reserve;}
        @Override protected void revertToSnapshot(Integer n){reserve=n;}
        @Override protected void onRootCommit(Integer before){if(reserve!=before)setChanged();}
    };

    public LunariumStore(BlockPos p,BlockState s) {super(ContentRegistry.LUNARIUM_STORE.get(),p,s);}
    public int reserve(){return reserve;}
    static boolean night(ServerLevel l) {
        return l.dimension()==Level.OVERWORLD && MoonCycle.open(l.getOverworldClockTime());
    }
    private void refresh(VoxelPlant.Snapshot s) {
        if(last==s)return;
        var sort=Comparator.comparingLong((VoxelPlant.Part p)->p.pos().asLong());
        aperture=s.parts().values().stream().filter(p->p.role().equals(LIGHT)).sorted(sort).toList();
        intake=s.parts().values().stream().filter(p->p.role().equals(IN)).sorted(sort).toList();
        outlet=s.parts().values().stream().filter(p->p.role().equals(OUT)).sorted(sort).toList();
        roofCapacity=(int)aperture.stream().filter(p->p.exposed(Direction.UP)).count()*CELL;
        banks=s.parts().values().stream().filter(p->p.role().equals(STORAGE)).sorted(sort).toList();
        last=s;
    }
    private int capacity(){return roofCapacity+banks.size()*BANK_CAPACITY;}
    private void paintBanks(ServerLevel l){
        int remaining=Math.max(0,reserve-roofCapacity);
        for(var bank:banks){
            if(bank.exposed(Direction.WEST)||bank.exposed(Direction.EAST)
                    ||bank.exposed(Direction.NORTH)||bank.exposed(Direction.SOUTH))
                Bank.show(l,bank.pos(),Math.clamp((remaining+CELL-1)/CELL,0,4));
            remaining=Math.max(0,remaining-BANK_CAPACITY);
        }
    }
    private int gather(ServerLevel l,boolean active,boolean paint) {
        int open=0;
        int capacityLeft=paint?capacity()-reserve:Integer.MAX_VALUE;
        for(var p:aperture) {
            int path=-1;
            if(active && open<capacityLeft && p.exposed(Direction.UP) && !SignalLanes.held(l,p.pos()))
                path=MoonLensBlock.skyPath(l,p.pos(),paint);
            if(paint)Aperture.show(l,p.pos(),path>=0);
            if(path<0)continue;
            open++;
            // Real routed doses reserve the shared collector for this tick.
            // Looking at a meter never consumes anybody else's moonlight.
            if(paint && path>0)MoonLensBlock.collected(l,p.pos(),path);
        }
        return open;
    }
    int cycle(ServerLevel l,VoxelPlant.Snapshot s) {
        if(busy || Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return MoonCycle.STEP;
        refresh(s);
        boolean paused=SignalLanes.held(l,worldPosition);
        int admitted=gather(l,!paused && night(l) && reserve<capacity(),true);
        if(admitted>0){reserve=Math.min(capacity(),reserve+admitted);setChanged();}
        if(!paused && reserve>=CELL && !intake.isEmpty() && !outlet.isEmpty()){
            busy=true;
            try {
                int start=offset;
                for(int i=0;i<Math.min(8,outlet.size()) && reserve>=CELL;i++){
                    int n=(start+i)%outlet.size();
                    var incoming=first(l,ItemResource.of(ContentRegistry.MOON_CELL.get()));
                    if(incoming==null)break;
                    var target=handler(l,outlet.get(n));
                    if(target!=null && exchange(l,s,incoming,target))offset=(n+1)%outlet.size();
                }
            } finally {busy=false;}
        }
        paintBanks(l);
        return paused || !night(l) && reserve<CELL?40:MoonCycle.STEP;
    }
    private @Nullable ResourceHandler<ItemResource> handler(ServerLevel l,VoxelPlant.Part p) {
        var side=p.state().getValue(Socket.FACING);
        if(!p.exposed(side)||SignalLanes.held(l,p.pos()))return null;
        var at=p.pos().relative(side);
        var neighbor=PowerCableBlock.loaded(l,at);
        if(neighbor==null)return null;
        boolean feed=p.role().equals(IN);
        var pocket=Socket.pocket(l,p.pos(),feed,false);
        if(feed && pocket!=null && !pocket.isEmpty())return VanillaContainerWrapper.of(pocket);
        if(!feed && neighbor.getBlock() instanceof TransportBlock.Belt
                && (side==Direction.DOWN || side.getAxis().isHorizontal()
                    && neighbor.getValue(TransportBlock.FACING)!=side.getOpposite())
                && TransportBlockEntity.present(l,at) instanceof TransportBlockEntity){
            if(pocket==null)pocket=Socket.pocket(l,p.pos(),false,true);
            return pocket==null?null:VanillaContainerWrapper.of(pocket);
        }
        // A charged cell left waiting in the old belt mouth must be
        // reclaimed or leave through a reconnected belt before making more.
        if(!feed && pocket!=null && !pocket.isEmpty())return null;
        return l.getCapability(Capabilities.Item.BLOCK,at,side.getOpposite());
    }
    private record Cell(ResourceHandler<ItemResource> inv,int slot,ItemResource blank) {}
    private @Nullable Cell first(ServerLevel l,ItemResource blank) {
        for(var p:intake){
            var box=handler(l,p);
            if(box==null)continue;
            for(int i=0;i<box.size();i++)if(blank.equals(box.getResource(i)) && box.getAmountAsLong(i)>0)return new Cell(box,i,blank);
        }
        return null;
    }
    private boolean exchange(ServerLevel l,VoxelPlant.Snapshot expected,Cell cell,ResourceHandler<ItemResource> out) {
        var charged=ItemResource.of(ContentRegistry.CHARGED_MOON_CELL.get());
        try(var tx=Transaction.openRoot()){
            if(cell.inv.extract(cell.slot,cell.blank,1,tx)!=1)return false;
            boolean fit=false;
            for(int i=0;i<out.size() && !fit;i++)fit=out.insert(i,charged,1,tx)==1;
            if(!fit||isRemoved()||reserve<CELL||VoxelPlant.read(l,worldPosition)!=expected)return false;
            ledger.updateSnapshots(tx);
            reserve-=CELL;
            tx.commit();
            return true;
        }
    }
    Component status(ServerLevel l,VoxelPlant.Snapshot s) {
        refresh(s);
        return Component.translatable(STATUS+"running",reserve,capacity(),gather(l,night(l),false),aperture.size());
    }
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);o.putInt("stored_light",reserve);}
    @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);reserve=Math.clamp(i.getIntOr("stored_light",0),0,MAX);last=null;}
}
