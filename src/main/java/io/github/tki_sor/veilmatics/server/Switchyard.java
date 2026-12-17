package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// The shell locates the actual cupboards. No registry of energy for a whole build:
/// carry a cabinet to another rack and no old total can be spent by either board.
final class Switchyard {
    static final int CELL_J=Electrical.ACCUMULATOR_J, WINDING_W=2_000;
    private static final Map<ServerLevel,LinkedHashMap<Long,Rack>> CACHE=new WeakHashMap<>();

    record Rack(VoxelPlant.Snapshot shape,List<BlockPos> cells,int maxJ) {
        int stored(ServerLevel l) { int j=0; for(var p:cells)j+=energy(l,p); return j; }
        int uniqueJ(ServerLevel l,LongOpenHashSet used) {int j=0;for(var p:cells)if(used.add(p.asLong()))j+=energy(l,p);return j;}
        int room(ServerLevel l,int bound) {
            int free=0;for(var p:cells){if(PowerCableBlock.activePosition(l,p)&&TransportBlockEntity.present(l,p) instanceof EnergyBuffer b&&!b.isRemoved())free+=CELL_J-b.joules();if(free>=bound)break;}return Math.min(free,bound);
        }
        int transfer(ServerLevel l,int amount,boolean discharge,boolean commit) {
            int left=amount;
            for(var p:cells) {
                if(left==0)break;
                if(!PowerCableBlock.activePosition(l,p))continue;
                var s=l.getBlockState(p);
                if(!(s.getBlock() instanceof SwitchyardBlock.Cell))continue;
                var be=TransportBlockEntity.present(l,p);
                if(!(be instanceof EnergyBuffer b)||b.isRemoved())continue;
                int old=b.joules();
                int take=Math.min(left,discharge?old:CELL_J-old);
                if(take<=0)continue;
                if(commit){
                    int next=discharge?old-take:old+take;
                    b.store(next);
                    int band=next==0?0:Math.min(4,(next*4+CELL_J-1)/CELL_J);
                    if(band!=s.getValue(SwitchyardBlock.Cell.BAND)) {
                        l.setBlock(p,s.setValue(SwitchyardBlock.Cell.BAND,band),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
                        ComparatorOutput.update(l,p,s.getBlock());
                    }
                }
                left-=take;
            }
            return amount-left;
        }
        private static int energy(ServerLevel level,BlockPos p) {
            var state=PowerCableBlock.loaded(level,p);
            return state!=null&&state.getBlock() instanceof SwitchyardBlock.Cell?EnergyBuffer.storedJ(level,p,state):0;
        }
    }

    static @Nullable Rack rack(ServerLevel l,BlockPos site) {
        var s=VoxelPlant.read(l,site);
        if(!s.formed()||!"switchyard".equals(s.family())||s.core()==null)return null;
        var map=CACHE.computeIfAbsent(l,k->new LinkedHashMap<>(16,.75f,true));
        var previous=map.get(s.core().asLong());
        if(previous!=null&&previous.shape==s)return previous;
        var list=s.parts().values().stream().filter(p->p.state().getBlock() instanceof SwitchyardBlock.Cell)
                .map(VoxelPlant.Part::pos).sorted().toList();
        var result=new Rack(s,list,s.count("winding")*WINDING_W*PowerWindow.TICKS/Electrical.TICKS_PER_SECOND);
        if(map.size()>=64)map.pollFirstEntry();
        map.put(s.core().asLong(),result);
        return result;
    }

    static final class Meter extends EnergyBuffer {
        private long last=-1,gaugeTick=Long.MIN_VALUE;
        private @Nullable Rack gaugeShape;
        private int chargeReading;
        private final int[] sent=new int[PowerWindow.TICKS],received=new int[PowerWindow.TICKS];
        Meter(BlockPos p,BlockState s){super(p,s);}
        int spent(long now,boolean draw){
            if(now<last||now-last>=PowerWindow.TICKS)return 0;
            var bins=draw?sent:received;int j=0;
            for(long t=Math.max(0,now-PowerWindow.TICKS+1);t<=last;t++)j+=bins[(int)(t%bins.length)];
            return j;
        }
        void record(long now,int j,boolean draw){
            gaugeTick=Long.MIN_VALUE;
            int n=sent.length;
            if(now<last||now-last>=n){java.util.Arrays.fill(sent,0);java.util.Arrays.fill(received,0);}
            else for(long t=last+1;t<=now;t++){int i=(int)(t%n);sent[i]=0;received[i]=0;}
            (draw?sent:received)[(int)(now%n)]+=j;last=now;setChanged();
        }
        private static void readBins(ValueInput in,String name,int[] bins){
            int[] data=in.getIntArray(name).orElse(null);
            if(data==null||data.length!=bins.length)return;
            for(int i=0;i<bins.length;i++)bins[i]=Math.clamp(data[i],0,512*WINDING_W);
        }
        @Override protected void loadAdditional(ValueInput in){
            super.loadAdditional(in);last=in.getLongOr("yard_last_tick",-1);
            readBins(in,"yard_sent",sent);readBins(in,"yard_taken",received);
        }
        @Override protected void saveAdditional(ValueOutput out){
            super.saveAdditional(out);out.putLong("yard_last_tick",last);out.putIntArray("yard_sent",sent);out.putIntArray("yard_taken",received);
        }
    }

    /// All optional instruments mounted on a large station sample the same exact snapshot.
    /// A successful electrical transfer invalidates it immediately, even in the same tick.
    static int chargeForGauge(ServerLevel l,Rack r){
        var p=r.shape().core();
        if(p==null||!(TransportBlockEntity.present(l,p) instanceof Meter m)||m.isRemoved())return -1;
        if(m.gaugeShape!=r||m.gaugeTick!=l.getGameTime()){
            m.chargeReading=r.stored(l);m.gaugeTick=l.getGameTime();m.gaugeShape=r;
        }
        return m.chargeReading;
    }

    static @Nullable Meter meter(ServerLevel l,Rack r) {
        var p=r.shape.core();
        if(p==null||!PowerCableBlock.activePosition(l,p)||SignalLanes.held(l,p))return null;
        return TransportBlockEntity.present(l,p) instanceof Meter m && !m.isRemoved()?m:null;
    }
    static boolean charge(ServerLevel l,BlockPos p,BlockState state) {
        var r=rack(l,p);if(r==null||r.shape.core()==null||SignalLanes.held(l,p))return false;
        var m=meter(l,r);if(m==null)return false;
        int limit=Math.min(PowerWindow.LINE_J,r.maxJ), room=r.room(l,Math.clamp(r.maxJ-m.spent(l.getGameTime(),false),0,limit));
        if(room<=0)return false;
        var face=MachinePorts.resolved(l,p,MachinePorts.Role.POWER,state.getValue(SwitchyardBlock.FRONT));
        int input=PowerCableBlock.transfer(l,p,face,room,limit,true);
        if(input>0){
            int stored=r.transfer(l,input,false,true);
            m.record(l.getGameTime(),stored,false);
        }
        return input>0;
    }
    static int send(ServerLevel l, BlockPos p, BlockState s, Direction side, int request, boolean exact, boolean commit,int reserved) {
        var r=rack(l,p);if(r==null||!(s.getBlock() instanceof SwitchyardBlock.Feeder f)||SignalLanes.held(l,p)||!f.canServe(l,p,s,side))return 0;
        var m=meter(l,r);if(m==null)return 0;
        int allowed=Math.min(request,Math.max(0,r.maxJ-m.spent(l.getGameTime(),true)-reserved));
        // Several feeder contacts on the same circuit must not quote the same bank twice.
        int floor=r.cells.size()*CELL_J*s.getValue(SwitchyardBlock.Feeder.RESERVE)/4;
        int stored=r.transfer(l,allowed+reserved+floor,true,false);
        allowed=Math.min(allowed,Math.max(0,stored-reserved-floor));
        if(allowed==0||exact&&allowed<request||!commit)return exact&&allowed<request?0:allowed;
        int paid=r.transfer(l,allowed,true,true);if(paid>0)m.record(l.getGameTime(),paid,true);return paid;
    }
    private Switchyard(){}
}
