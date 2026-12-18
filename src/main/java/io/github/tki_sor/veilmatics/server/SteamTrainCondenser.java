package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

/// The cold end of a steam train works with the same finite steam account as
/// its rotor. Keep unsettled volume through removal/restart, and never let
/// a wet drum be withdrawn as cold water before its actual heat is removed.
public final class SteamTrainCondenser {
    static final String FIN="condenser_fin", DRAIN="unit_condensate_tap";
    static final FluidResource WATER=FluidResource.of(Fluids.WATER);
    private static final Direction[] FACES=Direction.values();
    private static final int LIMIT=1250+500*VoxelPlant.PART_LIMIT;
    public record Outlet(BlockPos pos,Direction side){}
    public record Span(BlockPos from,BlockPos to,boolean wet) {}
    public record Layout(List<VoxelPlant.Part> fins,List<Outlet> drains,Set<BlockPos> gallery,List<Span> routes) {
        int capacity(){return fins.isEmpty()?0:1250+fins.size()*500;}
    }
    static final Layout NONE=new Layout(List.of(),List.of(),Set.of(),List.of());
    private record Memo(java.lang.ref.WeakReference<VoxelPlant.Snapshot> snapshot,Layout layout){}
    private static final ThreadLocal<Memo> LAST=new ThreadLocal<>();

    private final SteamTrainRotor rotor;
    private final Draw journal=new Draw();
    private int hot,cold,turn;
    SteamTrainCondenser(SteamTrainRotor rotor){this.rotor=rotor;}

    static Layout layout(VoxelPlant.Snapshot shape,SteamTrainLayout.Plan shell) {
        if(!shape.formed()||shell.stages().isEmpty())return NONE;
        var old=LAST.get();
        if(old!=null&&old.snapshot.get()==shape)return old.layout;
        var fresh=find(shape,shell);
        LAST.set(new Memo(new java.lang.ref.WeakReference<>(shape),fresh));
        return fresh;
    }
    private static Layout find(VoxelPlant.Snapshot shape,SteamTrainLayout.Plan shell) {
        var start=shell.stages().getLast().pos();
        var forbidden=new HashSet<>(shell.steamChest());
        forbidden.add(shell.inlet().pos());
        var came=new HashMap<BlockPos,BlockPos>();var work=new ArrayDeque<BlockPos>();
        var fins=new ArrayList<VoxelPlant.Part>();var taps=new ArrayList<VoxelPlant.Part>();
        work.add(start);came.put(start,start);
        while(!work.isEmpty()){
            var here=work.removeFirst();var cell=shape.parts().get(here);
            for(var f:FACES) {
                var a=here.relative(f);
                if(came.containsKey(a)||forbidden.contains(a)||cell.exposed(f))continue;
                var b=shape.parts().get(a);
                if(b==null||b.exposed(f.getOpposite())||!(b.state().getBlock() instanceof SteamTrainBlock))continue;
                if(!b.role().equals(FIN)&&!b.role().equals(DRAIN)&&!b.role().equals(SteamTrainBlock.CHEST))continue;
                came.put(a,here);
                if(b.role().equals(FIN))fins.add(b);
                else if(b.role().equals(DRAIN)){taps.add(b);continue;}
                work.add(a);
            }
        }
        if(fins.isEmpty())return NONE;
        int gravity=fins.stream().mapToInt(f->f.pos().getY()).min().orElse(start.getY());
        var outlets=new ArrayList<Outlet>();var joined=new HashSet<BlockPos>();
        for(var f:fins)trace(came,start,joined,f.pos());
        for(var p:taps){
            var side=p.state().getValue(SteamTrainBlock.Port.FACE);
            if(p.pos().getY()>gravity||!p.exposed(side))continue;
            outlets.add(new Outlet(p.pos(),side));trace(came,start,joined,p.pos());
        }
        var path=joined.stream().sorted(Comparator.comparingLong(BlockPos::asLong))
                .map(p->new Span(came.get(p),p,!shape.parts().get(p).role().equals(DRAIN))).toList();
        return new Layout(List.copyOf(fins),List.copyOf(outlets),Set.copyOf(joined),path);
    }
    private static void trace(Map<BlockPos,BlockPos> links,BlockPos source,Set<BlockPos> visited,BlockPos at){
        for(var p=at;!p.equals(source)&&visited.add(p);p=links.get(p)){}
    }

    int hot(){return hot;}
    int cold(){return cold;}
    int stored(){return hot+cold;}
    int space(Layout l){return Math.max(0,l.capacity()-stored());}
    int accept(ServerLevel l,Layout geometry,int offered){
        if(Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return 0;
        int accepted=Math.min(Math.max(0,offered),space(geometry));
        if(accepted>0){hot+=accepted;rotor.setChanged();wake(l);}
        return accepted;
    }
    void wake(ServerLevel l){
        var p=rotor.getBlockPos();var s=rotor.getBlockState();
        if(stored()>0&&!l.getBlockTicks().hasScheduledTick(p,s.getBlock()))l.scheduleTick(p,s.getBlock(),4);
    }

    boolean work(ServerLevel l,VoxelPlant.Snapshot s,Layout formed){
        if(formed.capacity()==0||SignalLanes.held(l,rotor.getBlockPos())||Transaction.getLifecycle()!=Transaction.Lifecycle.NONE)return false;
        boolean progressed=false;
        if(hot>0){
            int condense=Math.min(hot,CondenserBody.cooling(l,s,formed.fins));
            if(condense>0){hot-=condense;cold+=condense;rotor.setChanged();progressed=true;}
        }
        if(cold==0||formed.drains.isEmpty())return progressed;
        var outlets=formed.drains;
        for(int i=0;i<outlets.size();i++){
            int n=Math.floorMod(turn+i,outlets.size());
            var end=outlets.get(n);
            var h=port(l,end.pos,end.side);
            if(h==null||h.owner!=this)continue;
            var side=end.side.getOpposite();var next=end.pos.relative(end.side);
            if(!PowerCableBlock.activePosition(l,next))continue;
            try(var tx=Transaction.openRoot()){
                int max=Math.min(250,cold);int delivered=FluidLine.fromPump(l,next,side).supply(max,tx);
                if(delivered==0){
                    var sink=l.getCapability(Capabilities.Fluid.BLOCK,next,side);
                    if(sink!=null)for(int slot=0;slot<sink.size()&&delivered==0;slot++)delivered=sink.insert(slot,WATER,max,tx);
                }
                if(delivered<=0||!h.live()||cold<delivered)continue;
                journal.spend(delivered,tx);tx.commit();turn=(n+1)%outlets.size();return true;
            }
        }
        return progressed;
    }

    static @Nullable ReturnPort port(ServerLevel l,BlockPos p,@Nullable Direction requested){
        var s=PowerCableBlock.loaded(l,p);
        if(s==null||!(s.getBlock() instanceof SteamTrainBlock.ReturnTap)||!s.getValue(SteamTrainBlock.IN_MODEL)||SignalLanes.held(l,p))return null;
        var face=s.getValue(SteamTrainBlock.Port.FACE);
        if(requested!=null&&requested!=face)return null;
        var owner=SteamTrainRotor.at(l,VoxelPlant.read(l,p));
        if(owner==null||SignalLanes.held(l,owner.getBlockPos())||
                owner.coolingLayout().drains.stream().noneMatch(t->t.pos.equals(p)&&t.side==face))return null;
        return new ReturnPort(l,p.immutable(),face,owner.condenser());
    }

    record ReturnPort(ServerLevel world,BlockPos pos,Direction side,SteamTrainCondenser owner) implements ResourceHandler<FluidResource>{
        boolean live(){var h=port(world,pos,side);return h!=null&&h.owner==owner;}
        BlockPos core(){return owner.rotor.getBlockPos();}
        int capacity(){return Math.max(owner.stored(),owner.rotor.coolingLayout().capacity());}
        int stock(){return owner.cold;}
        @Override public int size(){return 1;}
        @Override public FluidResource getResource(int slot){return slot==0&&live()&&stock()>0?WATER:FluidResource.EMPTY;}
        @Override public long getAmountAsLong(int slot){return slot==0&&live()?stock():0;}
        @Override public long getCapacityAsLong(int i,FluidResource f){return isValid(i,f)?capacity():0;}
        @Override public boolean isValid(int i,FluidResource f){return i==0&&(f.isEmpty()||WATER.equals(f))&&live();}
        @Override public int insert(int i,FluidResource f,int count,TransactionContext tx){return 0;}
        @Override public int extract(int i,FluidResource f,int count,TransactionContext tx){
            TransferPreconditions.checkNonEmptyNonNegative(f,count);
            if(!WATER.equals(f)||!isValid(i,f))return 0;
            int amount=Math.min(stock(),count);owner.journal.spend(amount,tx);return amount;
        }
    }
    private final class Draw extends SnapshotJournal<Integer>{
        @Override protected Integer createSnapshot(){return cold;}
        @Override protected void revertToSnapshot(Integer value){cold=value;}
        @Override protected void onRootCommit(Integer old){if(old.intValue()!=cold)rotor.setChanged();}
        void spend(int n,TransactionContext tx){if(n>0){updateSnapshots(tx);cold-=n;}}
    }
    void save(ValueOutput o){if(hot>0)o.putInt("train_hot_return",hot);if(cold>0)o.putInt("train_cold_return",cold);}
    void load(ValueInput i){
        hot=Math.clamp(i.getIntOr("train_hot_return",0),0,LIMIT);
        cold=Math.clamp(i.getIntOr("train_cold_return",0),0,LIMIT-hot);
    }
}
