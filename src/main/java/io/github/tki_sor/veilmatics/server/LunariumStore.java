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
    private int reserve, offset, roofCapacity, bayCursor, lineCredit, hotCursor;
    private boolean busy;
    /// The charged shell is physically held at the input dock until its
    /// contacts retract. A blocked dock owns its shell, not another charge.
    private record Held(BlockPos clamp,BlockPos outlet,long admitted){}
    private final java.util.LinkedHashMap<BlockPos,Held> docks=new java.util.LinkedHashMap<>();
    private List<VoxelPlant.Part> springHeads=List.of();
    private final java.util.Map<BlockPos,Long> springMarks=new java.util.HashMap<>();
    private int nextSpring, engravingCursor;
    private List<ResonantEtchBlock.Rig> engraving=List.of();
    private final java.util.Set<BlockPos> engravingLights=new java.util.HashSet<>();
    long springUntil(BlockPos p){return springMarks.getOrDefault(p,0L);}
    private VoxelPlant.@Nullable Snapshot last;
    private List<VoxelPlant.Part> aperture=List.of(), intake=List.of(), outlet=List.of(), banks=List.of(), bays=List.of(), heatports=List.of();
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
        var fit=LunarAssembly.of(s);
        var sort=Comparator.comparingLong((VoxelPlant.Part p)->p.pos().asLong());
        aperture=s.parts().values().stream().filter(p->fit.roofs().contains(p.pos())).sorted(sort).toList();
        intake=s.parts().values().stream().filter(p->fit.intakes().contains(p.pos())).sorted(sort).toList();
        outlet=s.parts().values().stream().filter(p->fit.outlets().contains(p.pos())).sorted(sort).toList();
        roofCapacity=(int)aperture.stream().filter(p->p.exposed(Direction.UP)).count()*CELL;
        banks=s.parts().values().stream().filter(p->fit.banks().contains(p.pos())).sorted(Comparator.comparingInt((VoxelPlant.Part p)->p.pos().getY()).thenComparing(sort)).toList();
        bays=s.parts().values().stream().filter(LunarTemperBlock::reaches).sorted(sort).toList();
        if(!bays.isEmpty())bayCursor%=bays.size();
        heatports=s.parts().values().stream().filter(p->p.role().equals(LunarHeatReceiverBlock.ROLE)).sorted(sort).toList();
        if(!heatports.isEmpty())hotCursor%=heatports.size();
        if(last==null)for(var part:s.parts().values())
            if(part.state().getBlock() instanceof ResonantEtchBlock&&part.state().getValue(ResonantEtchBlock.ACTIVE))
                engravingLights.add(part.pos());
        engraving=ResonantEtchBlock.bind(s);
        if(!engraving.isEmpty())engravingCursor%=engraving.size();
        springHeads=s.parts().values().stream().filter(LunarSpring::focus).sorted(sort).toList();
        springMarks.keySet().retainAll(s.parts().keySet());
        last=s;
    }
    private int capacity(){return roofCapacity+banks.size()*BANK_CAPACITY;}
    private void paintBanks(ServerLevel l){
        int remaining=reserve;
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
            if(active && p.exposed(Direction.UP) && !SignalLanes.held(l,p.pos()))
                path=MoonLensBlock.skyPath(l,p.pos(),paint && open<capacityLeft);
            if(paint)Aperture.show(l,p.pos(),path>=0&&open<capacityLeft);
            if(path<0 || open>=capacityLeft)continue;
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
        int admitted=gather(l,!paused && night(l),true);
        if(admitted>0){reserve=Math.min(capacity(),reserve+admitted);setChanged();}
        if(!paused&&!heatports.isEmpty()&&reserve<capacity()){
            int checked=Math.min(8,heatports.size());
            for(int i=0;i<checked&&reserve<capacity();i++){
                if(LunarHeatReceiverBlock.accept(l,heatports.get((hotCursor+i)%heatports.size()))){
                    reserve++;
                    setChanged();
                }
            }
            hotCursor=(hotCursor+checked)%heatports.size();
        }
        if(!paused&&!springHeads.isEmpty()&&reserve>=LunarSpring.DOSES){
            int count=Math.min(4,springHeads.size());var used=new java.util.HashSet<BlockPos>();
            for(int i=0;i<count&&reserve>=LunarSpring.DOSES;i++)
                LunarSpring.pay(l,s,springHeads.get((nextSpring+i)%springHeads.size()),this,used,springMarks);
            nextSpring=(nextSpring+count)%springHeads.size();
        }
        int pending=0;
        if(!paused && !bays.isEmpty()){
            int count=Math.min(bays.size(),8);
            for(int i=0;i<count;i++){
                var bay=bays.get((bayCursor+i)%bays.size());
                if(TransportBlockEntity.present(l,bay.pos()) instanceof LunarTemperWork work){
                    work.step(l,s,this,bay);
                    if(work.progress()>0)pending++;
                }
            }
            bayCursor=(bayCursor+count)%bays.size();
        }
        var lights=new java.util.HashSet<BlockPos>();
        if(!paused&&!engraving.isEmpty()){
            int count=Math.min(8,engraving.size());
            for(int i=0;i<count;i++){
                var rig=engraving.get((engravingCursor+i)%engraving.size());
                if(TransportBlockEntity.present(l,rig.bed()) instanceof ResonantEtchWork work){
                    if(work.cycle(l,s,this,rig))lights.addAll(rig.positions());
                    if(work.progress()>0)pending++;
                }
            }
            engravingCursor=(engravingCursor+count)%engraving.size();
        }
        for(var p:engravingLights)if(!lights.contains(p))ResonantEtchBlock.light(l,p,false);
        for(var p:lights)ResonantEtchBlock.light(l,p,true);
        engravingLights.clear();engravingLights.addAll(lights);
        if(!paused && !docks.isEmpty())finishDocks(l,s);
        if(!paused && reserve>=CELL && !intake.isEmpty() && !outlet.isEmpty()){
            busy=true;
            try {
                int start=offset;
                for(int i=0;i<Math.min(8,outlet.size()) && reserve>=CELL;i++){
                    int n=(start+i)%outlet.size();
                    var dest=outlet.get(n);
                    if(docks.size()>=8 || docks.values().stream().anyMatch(job->job.outlet.equals(dest.pos())))continue;
                    var incoming=first(l,ItemResource.of(ContentRegistry.MOON_CELL.get()));
                    if(incoming==null)break;
                    var target=handler(l,outlet.get(n));
                    if(target!=null && admit(l,s,incoming,dest.pos(),target))offset=(n+1)%outlet.size();
                }
            } finally {busy=false;}
        }
        paintBanks(l);
        return paused || !night(l) && pending==0 && (springHeads.isEmpty() || reserve<LunarSpring.DOSES) && (bays.isEmpty()&&engraving.isEmpty()?reserve<CELL:reserve==0)?40:MoonCycle.STEP;
    }
    boolean spend(ServerLevel l,VoxelPlant.Snapshot expected,int amount,Transaction tx){
        if(amount<1 || reserve<amount || isRemoved() || VoxelPlant.read(l,worldPosition)!=expected)return false;
        ledger.updateSnapshots(tx);reserve-=amount;return true;
    }
    public int electricAvailable(){return reserve*LunarGridTapBlock.STEP_J+lineCredit;}
    int electrical(ServerLevel l,VoxelPlant.Snapshot expected,int joules,int reserved,boolean exact,boolean commit){
        if(joules<1 || isRemoved() || busy || VoxelPlant.read(l,worldPosition)!=expected)return 0;
        int granted=Math.min(joules,Math.max(0,electricAvailable()-reserved));
        if(granted==0||exact&&granted!=joules)return 0;
        if(commit){
            int steps=Math.ceilDiv(Math.max(0,granted-lineCredit),LunarGridTapBlock.STEP_J);
            reserve-=steps;
            lineCredit+=steps*LunarGridTapBlock.STEP_J-granted;
            setChanged();
        }
        return granted;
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
        var capability=l.getCapability(Capabilities.Item.BLOCK,at,side.getOpposite());
        if(capability!=null)return capability;
        // A rotary assembly fork unloads to a real nine-seat parts tray.
        // It is a container, not necessarily a NeoForge capability: link
        // just that known tray, rather than opening unrelated inventories.
        if(feed && neighbor.is(ContentRegistry.TRANSFER_TRAY.get())
                && TransportBlockEntity.present(l,at) instanceof net.minecraft.world.Container tray)
            return VanillaContainerWrapper.of(tray);
        return null;
    }
    private record Cell(BlockPos pos,ResourceHandler<ItemResource> inv,int slot,ItemResource blank) {}
    private @Nullable Cell first(ServerLevel l,ItemResource blank) {
        for(var p:intake){
            if(docks.containsKey(p.pos()))continue;
            var box=handler(l,p);
            if(box==null)continue;
            for(int i=0;i<box.size();i++)if(blank.equals(box.getResource(i)) && box.getAmountAsLong(i)>0)return new Cell(p.pos(),box,i,blank);
        }
        return null;
    }
    private static boolean deliver(ResourceHandler<ItemResource> out,Transaction tx){
        var charged=ItemResource.of(ContentRegistry.CHARGED_MOON_CELL.get());
        for(int i=0;i<out.size();i++)if(out.insert(i,charged,1,tx)==1)return true;
        return false;
    }
    private boolean admit(ServerLevel l,VoxelPlant.Snapshot expected,Cell cell,BlockPos outletPos,ResourceHandler<ItemResource> out) {
        // A full/absent outlet must not take a blank or borrow several
        // consumers' worth of light from the same bank.
        try(var probe=Transaction.openRoot()){if(!deliver(out,probe))return false;}
        try(var tx=Transaction.openRoot()){
            if(cell.inv.extract(cell.slot,cell.blank,1,tx)!=1 || !spend(l,expected,CELL,tx))return false;
            tx.commit();
        }
        docks.put(cell.pos,new Held(cell.pos,outletPos,l.getGameTime()));setChanged();
        ProcessBuffer.signal(l,cell.pos,ProcessBuffer.RUNNING,1,false);
        var socket=l.getBlockState(cell.pos).getBlock();l.scheduleTick(cell.pos,socket,8);
        return true;
    }
    void finishDocks(ServerLevel l,VoxelPlant.Snapshot s){
        if(busy || Transaction.getLifecycle()!=Transaction.Lifecycle.NONE || SignalLanes.held(l,worldPosition))return;
        busy=true;
        try{
            var iter=docks.values().iterator();
            while(iter.hasNext()){
                var job=iter.next();if(l.getGameTime()-job.admitted<8
                        || !LunarAssembly.of(s).intakes().contains(job.clamp))continue;
                var port=s.parts().get(job.outlet);
                // Keep the carrier reserved if its output is unplugged. A
                // deliberately relocated outlet can take over only once the
                // original socket is gone, not merely full.
                boolean gone=port==null || !OUT.equals(port.role());
                if(!gone&&!LunarAssembly.of(s).outlets().contains(port.pos()))port=null;
                if(gone)port=outlet.stream().filter(p->p.exposed(p.state().getValue(Socket.FACING))).findFirst().orElse(null);
                var target=port==null?null:handler(l,port);
                if(target!=null)try(var tx=Transaction.openRoot()){
                    if(deliver(target,tx)&&!isRemoved()&&VoxelPlant.read(l,worldPosition)==s){
                        tx.commit();iter.remove();setChanged();
                        stamp(l,job.clamp,ProcessBuffer.IDLE,0);
                        stamp(l,port.pos(),ProcessBuffer.RUNNING,3);continue;
                    }
                }
                stamp(l,job.clamp,ProcessBuffer.JAMMED,2);
            }
        }finally{busy=false;}
    }
    private static void stamp(ServerLevel l,BlockPos p,int mode,int code){
        var h=PowerCableBlock.loaded(l,p);
        if(h!=null&&h.getBlock() instanceof Socket)ProcessBuffer.signal(l,p,mode,code,false);
    }
    @Override public void preRemoveSideEffects(BlockPos p,BlockState state){
        if(level instanceof ServerLevel l){
            // Every retained cell already paid the whole eight-dose bill.
            // Dropping that finished cell returns the single real part.
            for(var job:docks.values())net.minecraft.world.level.block.Block.popResource(l,p,
                    new net.minecraft.world.item.ItemStack(ContentRegistry.CHARGED_MOON_CELL.get()));
            docks.clear();
        }
        super.preRemoveSideEffects(p,state);
    }
    Component status(ServerLevel l,VoxelPlant.Snapshot s) {
        refresh(s);
        return Component.translatable(STATUS+"running",reserve,capacity(),gather(l,night(l),false),aperture.size());
    }
    @Override protected void saveAdditional(ValueOutput o){
        super.saveAdditional(o);o.putInt("stored_light",reserve);o.putInt("line_credit",lineCredit);
        if(docks.isEmpty())return;int[] data=new int[docks.size()*8];int n=0;
        for(var h:docks.values()){
            for(var p:List.of(h.clamp,h.outlet)){data[n++]=p.getX();data[n++]=p.getY();data[n++]=p.getZ();}
            data[n++]=(int)(h.admitted>>32);data[n++]=(int)h.admitted;
        }o.putIntArray("charging_docks",data);
    }
    @Override protected void loadAdditional(ValueInput i){
        super.loadAdditional(i);reserve=Math.clamp(i.getIntOr("stored_light",0),0,MAX);
        lineCredit=Math.clamp(i.getIntOr("line_credit",0),0,LunarGridTapBlock.STEP_J-1);last=null;docks.clear();
        int[] a=i.getIntArray("charging_docks").orElseGet(()->new int[0]);
        for(int n=0;n+7<a.length&&docks.size()<8;n+=8){
            var clamp=new BlockPos(a[n],a[n+1],a[n+2]);var out=new BlockPos(a[n+3],a[n+4],a[n+5]);
            docks.put(clamp,new Held(clamp,out,(long)a[n+6]<<32 | Integer.toUnsignedLong(a[n+7])));
        }
    }
}
