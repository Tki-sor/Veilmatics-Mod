package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// The keyed angle belongs to the physical work bed. Counting motion in eight
/// positions lets a partial motor charge survive a power cut or a chunk unload.
public final class TurnIndex {
    int rx,rz,step,previous,credit;long moved;private int lockedRadii;boolean hasRing,unloadRequested;int lastComparator;
    public boolean clampedRing(){return hasRing;}
    private @Nullable BlockPos blocked;
    private static final int[] NONE={};private int[] skew=NONE,lockedSkew=NONE;
    private int envelope;public int envelope(){return envelope;}
    public int[] skewArms(){return skew;}
    public static boolean singleArm(int code){return (code&Faceplate.SINGLE)!=0;}
    public static int armX(int code){return Faceplate.x(code);}
    public static int armZ(int code){return Faceplate.z(code);}
    private void envelopeChanged(){
        int a=Math.max(rx,rz);for(int code:skew)a=Math.max(a,(int)Math.ceil(Math.hypot(armX(code),armZ(code))));envelope=a;
    }
    private Direction hobFace=Direction.NORTH;private long cutTime;private int cutFrom,cutTo;
    public Direction hobFace(){return hobFace;}
    void pointAt(ProcessBuffer b,BlockPos tool){
        var p=b.getBlockPos();int x=tool.getX()-p.getX(),z=tool.getZ()-p.getZ();
        var actual=Math.abs(x)>Math.abs(z)?(x>0?Direction.EAST:Direction.WEST):(z>0?Direction.SOUTH:Direction.NORTH);
        if(actual!=hobFace){hobFace=actual;b.portalChanged();}
    }
    void cut(int before,int after,long tick){cutFrom=before;cutTo=after;cutTime=tick;}
    public float spindle(double now,boolean reduced){
        double f=reduced?1:Math.clamp((now-cutTime)/10d,0,1);
        return (float)(((cutFrom+(cutTo-cutFrom)*f)*.18)%360);
    }
    public float infeed(double now,boolean reduced){
        if(cutFrom==cutTo||now<cutTime||now-cutTime>=10||reduced)return 0;
        return (float)Math.min(1,Math.min((now-cutTime)/2.,(10-(now-cutTime))/2.));
    }
    public int reachX(){return rx;}public int reachZ(){return rz;}
    public double angle(double now,boolean snap){
        if(snap||previous==step||now<moved)return 45d*step;
        return 45d*(previous+Math.clamp((now-moved)/8d,0,1));
    }
    public @Nullable BlockPos blocked(){return blocked;}
    boolean fits(TurnWork.Ring r){return r!=null && (lockedRadii==0||lockedRadii==1+r.rx()*9+r.rz()&&java.util.Arrays.equals(lockedSkew,r.plan().skew()));}
    void lock(TurnWork.Ring r){lockedRadii=1+r.rx()*9+r.rz();lockedSkew=r.plan().skew();}
    void clear(){lockedRadii=0;lockedSkew=NONE;blocked=null;hasRing=false;unloadRequested=false;}
    void shape(ProcessBuffer b,TurnWork.Ring ring){
        if(b.getLevel() instanceof ServerLevel l)TurnClearance.register(l,b,ring);
        int x=ring==null?0:ring.rx(),z=ring==null?0:ring.rz();int[] next=ring==null?NONE:ring.plan().skew();if(rx==x&&rz==z&&java.util.Arrays.equals(next,skew))return;
        skew=next;
        if(lockedRadii==0)credit=0;
        rx=x;rz=z;envelopeChanged();blocked=null;b.portalChanged();
    }
    boolean engaged(){return lockedRadii!=0;}
    int advance(ServerLevel l,ProcessBuffer bed,TurnWork.Ring r,BlockPos drive,int goal,int peak,VoxelPlant.Snapshot s){
        if(!fits(r))return 0;
        if(step==goal){blocked=null;return 0;}
        blocked=r.obstruction(l,step);if(blocked==null)blocked=TurnClearance.occupied(l,bed,r.swept().get(step));if(blocked!=null)return 0;
        int tariff=r.tariff();int paid=credit>=tariff?0:PowerCableBlock.transfer(l,drive,null,Math.min(peak,tariff-credit),peak,true);
        if(bed.isRemoved())return 0;
        if(paid>0){credit+=paid;lock(r);bed.setChanged();}
        if(credit>=tariff&&VoxelPlant.read(l,drive)==s){
            credit-=tariff;previous=step;step=(step+1)%TurnWork.DETENTS;moved=l.getGameTime();bed.portalChanged();
        }
        // Even if the target index was just reached, cutting waits for the next
        // control window: a machine cannot bill an index and a cut in one stroke.
        return paid;
    }
    void save(ValueOutput o){o.putInt("table_x",rx);o.putInt("table_z",rz);if(skew.length>0)o.putIntArray("table_skew",skew);o.putInt("table_detent",step);
        o.putInt("table_hob_face",hobFace.get2DDataValue());if(hasRing)o.putBoolean("table_forged_ring",true);if(unloadRequested)o.putBoolean("table_exchange_requested",true);if(credit>0)o.putInt("table_drive_j",credit);if(lockedRadii>0){o.putInt("table_lock",lockedRadii);if(lockedSkew.length>0)o.putIntArray("table_lock_skew",lockedSkew);}}
    void sync(CompoundTag o){o.putInt("table_x",rx);o.putInt("table_z",rz);if(skew.length>0)o.putIntArray("table_skew",skew);o.putInt("table_detent",step);o.putInt("table_previous",previous);o.putLong("table_motion",moved);o.putInt("table_hob_face",hobFace.get2DDataValue());o.putLong("table_cut_t",cutTime);o.putInt("table_cut_lo",cutFrom);o.putInt("table_cut_hi",cutTo);if(hasRing)o.putBoolean("table_forged_ring",true);}
    static @Nullable TurnIndex read(ValueInput in){
        if(in.getIntOr("table_detent",-1)<0)return null;var r=new TurnIndex();
        r.rx=Math.clamp(in.getIntOr("table_x",0),0,TurnWork.LIMIT);r.rz=Math.clamp(in.getIntOr("table_z",0),0,TurnWork.LIMIT);
        r.step=Math.clamp(in.getIntOr("table_detent",0),0,7);r.previous=Math.clamp(in.getIntOr("table_previous",r.step),0,7);
        r.skew=Faceplate.checked(in.getIntArray("table_skew").orElse(NONE));r.lockedSkew=Faceplate.checked(in.getIntArray("table_lock_skew").orElse(NONE));
        r.credit=Math.clamp(in.getIntOr("table_drive_j",0),0,180+60*128*TurnWork.LIMIT);r.lockedRadii=Math.clamp(in.getIntOr("table_lock",0),0,81);
        r.hobFace=Direction.from2DDataValue(in.getIntOr("table_hob_face",Direction.NORTH.get2DDataValue())&3);r.cutTime=in.getLongOr("table_cut_t",0);r.cutFrom=Math.clamp(in.getIntOr("table_cut_lo",0),0,TurnWork.RIM_WORK);r.cutTo=Math.clamp(in.getIntOr("table_cut_hi",0),r.cutFrom,TurnWork.RIM_WORK);
        r.hasRing=in.getBooleanOr("table_forged_ring",false);r.unloadRequested=r.hasRing&&in.getBooleanOr("table_exchange_requested",false);
        r.moved=in.getLongOr("table_motion",0);r.envelopeChanged();return r;}
}
