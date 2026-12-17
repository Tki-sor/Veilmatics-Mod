package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.InertiaRotor;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.util.Arrays;
import java.util.HashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// Only the physical spindle owns energy. Structural parts contain no duplicate
/// reserve. A clutch has a flow limit of its own; observers never spend a tooth.
public final class KineticStore extends EnergyBuffer {
    private InertiaRotor rotor=InertiaRotor.EMPTY;
    VoxelPlant.@Nullable Snapshot survey;
    private java.util.List<BlockPos> intakes=java.util.List.of();
    java.util.List<BlockPos> intakes(){return intakes;}
    private int joules;
    private long delivered, checked=Long.MIN_VALUE, epoch, slot=Long.MIN_VALUE;
    private int speed;
    private float angle;
    private boolean formed, free;
    private final HashMap<Long,Integer> bought=new HashMap<>();
    KineticStore(BlockPos p,BlockState s){super(p,s);}
    public InertiaRotor rotor(){return rotor;} public int reserve(){return joules;}
    public long delivered(){return delivered;} public boolean visible(){return formed;}
    int signal(){return rotor.capacity()==0||joules==0?0:(int)Math.min(15,Math.ceilDiv(15L*joules,rotor.capacity()));}
    public float turns(long time,float partial){return (float)((angle+Math.max(0,time-epoch+partial)*speed/1024d)%1);}
    private void refreshSpeed(ServerLevel l,boolean force){
        int next=formed&&free&&joules>0?(int)Math.clamp(Math.round(10*Math.sqrt((double)joules/Math.max(1,rotor.capacity()))),1,10):0;
        if(!force&&next==speed)return;
        long now=l.getGameTime();angle=turns(now,0);epoch=now;speed=next;var s=getBlockState();
        l.sendBlockUpdated(worldPosition,s,s,Block.UPDATE_CLIENTS);
    }
    void formed(ServerLevel l,VoxelPlant.Snapshot s){
        if(survey==s)return;
        survey=s;intakes=s.formed()?s.parts().values().stream().filter(p->p.state().getBlock() instanceof InertiaBlock.Clutch&&p.state().getValue(InertiaBlock.Clutch.WINDING)).map(VoxelPlant.Part::pos).toList():java.util.List.of();checked=Long.MIN_VALUE;boolean before=formed;int priorSignal=signal();formed=s.formed();
        // A chunk boundary or a conflicting machine isn't evidence of a lost weight.
        // Account only for a complete survey rooted at this physical bearing.
        if(worldPosition.equals(s.core())&&(s.phase()==VoxelPlant.Phase.INCOMPLETE||s.formed())){
            var next=InertiaPlant.survey(s);
            if(next.height()!=rotor.height()||next.fault()!=rotor.fault()||!Arrays.equals(next.pack(),rotor.pack())){
                if(rotor.capacity()>0)joules=(int)((long)joules*rotor.sharedCapacity(next)/rotor.capacity());
                else joules=0;
                rotor=next;free=false;refreshSpeed(l,true);setChanged();
            }
        }
        if(!formed)free=false;
        if(before!=formed)refreshSpeed(l,true);
        if(priorSignal!=signal())l.updateNeighbourForOutputSignal(worldPosition,getBlockState().getBlock());
    }
    boolean clear(ServerLevel l){
        if(!formed||survey==null)return false;
        long now=l.getGameTime();if(checked!=Long.MIN_VALUE&&now>=checked&&now-checked<PowerWindow.TICKS)return free;
        checked=now;boolean next=true;var cursor=new BlockPos.MutableBlockPos();
        scan:for(int y=1;y<=rotor.height();y++){
            double r=rotor.radius(y);if(r<=0)continue;int limit=(int)Math.ceil(r+.5);
            for(int x=-limit;x<=limit;x++)for(int z=-limit;z<=limit;z++){
                if(x==0&&z==0||Math.pow(Math.max(0,Math.abs(x)-.5),2)+Math.pow(Math.max(0,Math.abs(z)-.5),2)>=r*r)continue;
                cursor.setWithOffset(worldPosition,x,y,z);var piece=survey.parts().get(cursor);
                if(piece!=null&&(piece.role().equals("rim")||piece.role().equals("spoke")))continue;
                var st=PowerCableBlock.loaded(l,cursor);
                if(st==null||!st.isAir()){next=false;break scan;}
            }
        }
        if(next!=free){free=next;refreshSpeed(l,true);}return next;
    }
    void change(ServerLevel l,int delta){
        int next=Math.clamp(joules+delta,0,rotor.capacity());if(next==joules)return;
        int was=signal();joules=next;setChanged();refreshSpeed(l,false);
        if(was!=signal())l.updateNeighbourForOutputSignal(worldPosition,getBlockState().getBlock());
    }
    boolean canTurn(ServerLevel l,BlockPos port,int amount,boolean commit){
        if(amount<=0||amount>joules)return false;long frame=l.getGameTime()/PowerWindow.TICKS;
        if(frame!=slot){slot=frame;bought.clear();}
        long key=port.asLong();int old=bought.getOrDefault(key,0);
        if(old+amount>1000)return false;
        if(commit){bought.put(key,old+amount);delivered=Math.min(Long.MAX_VALUE-amount,delivered)+amount;change(l,-amount);}
        return true;
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);out.putIntArray("rim_cells",rotor.pack());out.putInt("axle_height",rotor.height());out.putInt("shape_fault",rotor.fault());
        out.putInt("inertia_j",joules);out.putLong("shaft_work",delivered);out.putBoolean("complete",formed);
        out.putLong("rotor_epoch",epoch);out.putFloat("phase",angle);out.putInt("rotation",speed);
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);rotor=InertiaRotor.build(in.getIntArray("rim_cells").orElseGet(()->new int[0]),in.getIntOr("axle_height",0),in.getIntOr("shape_fault",0));
        joules=Math.clamp(in.getIntOr("inertia_j",0),0,rotor.capacity());delivered=Math.max(0,in.getLongOr("shaft_work",0));
        formed=in.getBooleanOr("complete",false);epoch=in.getLongOr("rotor_epoch",0);angle=in.getFloatOr("phase",0);speed=Math.clamp(in.getIntOr("rotation",0),0,10);
        survey=null;checked=Long.MIN_VALUE;free=false;
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider regs){
        var tag=new CompoundTag();tag.putIntArray("rim_cells",rotor.pack());tag.putInt("axle_height",rotor.height());tag.putInt("shape_fault",rotor.fault());
        tag.putBoolean("complete",formed);tag.putLong("rotor_epoch",epoch);tag.putFloat("phase",angle);tag.putInt("rotation",speed);return tag;
    }
}
