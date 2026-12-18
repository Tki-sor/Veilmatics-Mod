package io.github.tki_sor.veilmatics.server;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;
import static io.github.tki_sor.veilmatics.server.MechanicalPressBlock.Drive.*;
import static io.github.tki_sor.veilmatics.server.MechanicalPressBlock.DriveIntent.*;

/// One electromechanical energy account, irrespective of how many brush boxes
/// the player installs. Every turn has an actual paying side and a lower-value outlet.
public final class RotaryMachine extends EnergyBuffer {
    static final int INPUT_J=250,RETURN_J=150;
    private VoxelPlant.@Nullable Snapshot body;RotaryField.@Nullable Plan plan;
    private List<BlockPos> sweep=List.of();private long inspected=Long.MIN_VALUE;private boolean clear,busy;
    private final long[] ticks=new long[10];private final int[] teeth=new int[10];
    private boolean coupled;public boolean coupled(){return coupled;}
    private int motorCredit,generatorCredit,phase,delta,visible,shown,length;private long sent=Long.MIN_VALUE,since;
    private long imported,exported,shaftIn,shaftOut;private int[] rotor=new int[0];private AABB bounds;
    RotaryMachine(BlockPos p,BlockState s){super(p,s);Arrays.fill(ticks,Long.MIN_VALUE);bounds=new AABB(p);}
    static @Nullable RotaryMachine at(ServerLevel l,BlockPos p){
        var v=VoxelPlant.read(l,p);if(!v.formed()||v.core()==null||!"rotary_machine".equals(v.family())||!(TransportBlockEntity.present(l,v.core()) instanceof RotaryMachine m))return null;
        if(m.body!=v)m.bind(l,v);return m.plan==null?null:m;
    }
    public int[] rotors(){return rotor;}public int length(){return length;}public AABB bounds(){return bounds;}
    boolean generating(){return getBlockState().getValue(RotaryParts.Bearing.GENERATING);}
    public Direction outward(){return getBlockState().getValue(RotaryParts.Face.FACE);}
    private void rebuildBounds(){bounds=new AABB(worldPosition);for(int i=0;i+2<rotor.length;i+=3){int r=rotor[i+2];var p=worldPosition.relative(outward().getOpposite(),rotor[i]);bounds=bounds.minmax(new AABB(p).inflate(r));}}
    void bind(ServerLevel l,VoxelPlant.Snapshot v){if(body==v)return;body=v;plan=v.formed()?RotaryField.read(v):null;
        var cells=new HashSet<BlockPos>();var parts=new ArrayList<Integer>();length=plan==null?0:plan.hubs().size();coupled=plan!=null&&through()!=null;
        if(plan!=null)for(var pair:plan.rotor()){
            int index=plan.hubs().indexOf(pair.hub())+1;parts.add(index);parts.add(pair.radial().get3DDataValue());parts.add(pair.radius());
            var d=pair.radial();Direction e=null;for(var f:List.of(Direction.EAST,Direction.UP,Direction.SOUTH))if(f.getAxis()!=d.getAxis()&&f.getAxis()!=plan.out().getAxis())e=f;
            int r=pair.radius()-1;for(int x=-r;x<=r;x++)for(int y=-r;y<=r;y++){
                if(x==0&&y==0)continue;double dx=Math.max(0,Math.abs(x)-.5),dy=Math.max(0,Math.abs(y)-.5);
                if(dx*dx+dy*dy>(r+.4)*(r+.4))continue;var p=pair.hub().relative(d,x).relative(e,y);
                if(!RotaryField.role(v,p,"rotor_cheek"))cells.add(p);
            }}
        rotor=parts.stream().mapToInt(Integer::intValue).toArray();sweep=List.copyOf(cells);rebuildBounds();inspected=Long.MIN_VALUE;push(l);
    }
    private boolean free(ServerLevel l){
        long t=l.getGameTime();if(t==inspected)return clear;inspected=t;
        for(var p:sweep){var state=PowerCableBlock.loaded(l,p);if(state==null||!state.getCollisionShape(l,p).isEmpty())return clear=false;}
        return clear=true;
    }
    private int recentTeeth(long t){int paid=0;for(int i=0;i<10;i++)if(ticks[i]!=Long.MIN_VALUE&&t>=ticks[i]&&t-ticks[i]<10)paid+=teeth[i];return paid;}
    /// Half a second of work actually delivered or received at the shaft, never the rating.
    int recentShaftW(long tick){return recentTeeth(tick)*200*2;}
    private int available(long t){return Math.max(0,plan.teeth()-recentTeeth(t));}
    private void pay(ServerLevel l,int number,boolean gen){if(number<=0)return;long t=l.getGameTime();int i=Math.floorMod(t,10);if(ticks[i]!=t){ticks[i]=t;teeth[i]=0;}teeth[i]+=number;
        if(gen)shaftIn+=(long)number*200;else shaftOut+=(long)number*200;
        phase=Math.floorMod(phase+(gen?-number:number),1200);delta+=gen?-number:number;setChanged();
        if(sent==Long.MIN_VALUE||t<sent||t-sent>=5)sync(l);else if(!l.getBlockTicks().hasScheduledTick(worldPosition,getBlockState().getBlock()))l.scheduleTick(worldPosition,getBlockState().getBlock(),(int)(5-(t-sent)));
    }
    private void push(ServerLevel l){var s=getBlockState();if(!isRemoved())l.sendBlockUpdated(worldPosition,s,s,Block.UPDATE_CLIENTS);}
    void sync(ServerLevel l){if(delta==0)return;shown=phase;visible=delta;delta=0;since=sent=l.getGameTime();push(l);}
    public double angle(long time,float partial){return 36.0*(shown-visible*(1-Math.clamp((time-since+partial)/5.0,0,1)));}
    private int electricity(ServerLevel l,int ask,boolean commit){
        if(ask<=0)return 0;for(var p:plan.terminals()){var s=PowerCableBlock.loaded(l,p);if(s==null)continue;var f=s.getValue(RotaryParts.Face.FACE);
            int rating=Math.min(4000,plan.teeth()*INPUT_J);int check=PowerCableBlock.transfer(l,p,f,ask,rating,false);if(check<ask)continue;
            return commit?PowerCableBlock.transfer(l,p,f,ask,rating,true):check;
        }return 0;
    }
    private @Nullable BlockPos through(){
        var tip=worldPosition.relative(outward().getOpposite(),plan.hubs().size()+1);
        return RotaryField.role(body,tip,"through_bearing")?tip:null;
    }
    static boolean output(ServerLevel l,BlockPos port,Direction face){
        var m=at(l,port);return m!=null&&!m.generating()&&m.mechanicalPort(port,face);
    }
    private boolean mechanicalPort(BlockPos port,Direction f){
        return worldPosition.equals(port)?outward()==f:port.equals(through())&&outward().getOpposite()==f;
    }
    private record ShaftPort(BlockPos p,Direction face,int ready){}
    private ShaftPort inlet(ServerLevel l,int max){
        var front=new ShaftPort(worldPosition,outward(),0);var rear=through();
        if(max<=0)return front;
        for(int n=max;n>0;n--){
            if(MechanicalPressBlock.gearFeed(l,worldPosition,outward(),n,PREVIEW).running())return new ShaftPort(worldPosition,outward(),n);
            if(rear!=null&&MechanicalPressBlock.gearFeed(l,rear,outward().getOpposite(),n,PREVIEW).running())return new ShaftPort(rear,outward().getOpposite(),n);
        }return front;
    }
    static MechanicalPressBlock.Drive turn(ServerLevel l,BlockPos p,Direction out,int asked,MechanicalPressBlock.DriveIntent intent){
        var m=at(l,p);if(m==null||m.generating()||m.busy||!m.mechanicalPort(p,out)||asked<=0||asked>m.plan.stroke()||asked>m.available(l.getGameTime())||!m.free(l))return CRANK_STANDBY;
        boolean commit=intent==RUN||intent==RUN_STORED;int need=Math.max(0,asked*INPUT_J-m.motorCredit);
        if((intent==LOCAL||intent==RELAY||intent==RUN_STORED)&&need!=0)return CRANK_STANDBY;
        m.busy=true;try{
            int paid=m.electricity(l,need,commit);if(commit&&paid>0){m.motorCredit+=paid;m.imported+=paid;m.setChanged();}
            if(paid<need)return CRANK_STANDBY;
            if(commit){m.motorCredit-=asked*INPUT_J;m.pay(l,asked,false);}return CRANK_READY;
        }finally{m.busy=false;}
    }
    int generate(ServerLevel l,int ask,boolean exact,boolean commit){
        if(plan==null||plan.strength()==0||!generating()||busy||ask<=0||!free(l))return 0;
        int available=Math.min(plan.stroke(),available(l.getGameTime()));int limit=Math.min(ask,generatorCredit+available*RETURN_J);
        if(limit==0||exact&&limit!=ask)return 0;busy=true;
        try{
            int required=Math.ceilDiv(Math.max(0,limit-generatorCredit),RETURN_J);
            var source=inlet(l,required);required=source.ready();
            int payable=Math.min(limit,generatorCredit+required*RETURN_J);
            if(payable==0||exact&&payable!=ask)return 0;if(!commit)return payable;
            if(required>0&&!MechanicalPressBlock.gearFeed(l,source.p(),source.face(),required,RUN).running())return 0;
            generatorCredit+=required*RETURN_J-payable;exported+=payable;pay(l,required,true);setChanged();return payable;
        }finally{busy=false;}
    }
    long shaftOut(){return shaftOut;}long shaftIn(){return shaftIn;}long bought(){return imported;}long sold(){return exported;}
    Component readout(){if(plan.strength()==0)return Component.translatable(RotaryParts.T+"idle_field");return Component.translatable(RotaryParts.T+"read",Component.translatable(RotaryParts.T+(generating()?"generator":"motor")),plan.hubs().size(),plan.pairs().size(),plan.stroke(),io.github.tki_sor.veilmatics.simulation.EngineeringUnits.power(plan.watts()));}
    @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);o.putInt("motor_paid",motorCredit);o.putInt("field_paid",generatorCredit);o.putInt("rotation",phase);
        o.putLong("imported",imported);o.putLong("exported",exported);o.putLong("shaft_in",shaftIn);o.putLong("shaft_out",shaftOut);int[] a=new int[30];
        for(int i=0;i<10;i++){a[i*3]=(int)(ticks[i]>>>32);a[i*3+1]=(int)ticks[i];a[i*3+2]=teeth[i];}o.putIntArray("power_history",a);}
    @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);motorCredit=Math.clamp(i.getIntOr("motor_paid",0),0,1250);generatorCredit=Math.clamp(i.getIntOr("field_paid",0),0,RETURN_J-1);phase=shown=Math.floorMod(i.getIntOr("rotation",0),1200);
        imported=i.getLongOr("imported",0L);exported=i.getLongOr("exported",0L);shaftIn=i.getLongOr("shaft_in",0L);shaftOut=i.getLongOr("shaft_out",0L);
        var a=i.getIntArray("power_history").orElse(new int[0]);if(a.length==30)for(int j=0;j<10;j++){ticks[j]=(long)a[j*3]<<32|a[j*3+1]&0xffffffffL;teeth[j]=Math.clamp(a[j*3+2],0,48);}}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider r){var n=new CompoundTag();n.putIntArray("magnet_rotor",rotor);n.putInt("length",length);n.putBoolean("tail_coupled",coupled);n.putInt("shown",shown);n.putInt("step",visible);n.putLong("since",since);return n;}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    private void receive(ValueInput i){var a=i.getIntArray("magnet_rotor").orElse(new int[0]);if(a.length<=STATIONS_MAX&&a.length%3==0){rotor=a;coupled=i.getBooleanOr("tail_coupled",false);length=Math.clamp(i.getIntOr("length",0),0,RotaryField.STATIONS);rebuildBounds();}shown=i.getIntOr("shown",0);visible=i.getIntOr("step",0);since=i.getLongOr("since",0L);}
    private static final int STATIONS_MAX=RotaryField.STATIONS*6;
    @Override public void onDataPacket(net.minecraft.network.Connection c,ValueInput i){receive(i);}
    @Override public void handleUpdateTag(ValueInput i){receive(i);}
}
