package io.github.tki_sor.veilmatics.server;

import java.util.Arrays;
import java.util.Map;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/// An intake counter, not a generator. The only place rotation is bought is the installed driveshaft.
public final class GearHead extends EnergyBuffer {
    public static final int STILL_WHEEL=Integer.MIN_VALUE;
    /// Presentation flag in the existing pitch slot. The real wheel remains
    /// the same eight-tooth driver of the registered vertical joint.
    public static final int PINION_WITH_RISER=2;
    private static final GearTrain.Layout EMPTY=new GearTrain.Layout(GearTrain.NO_WHEELS,Map.of(),List.of(),Set.of(),Set.of());
    private VoxelPlant.@Nullable Snapshot structure;
    GearTrain.Layout layout=EMPTY;
    private long checked=Long.MIN_VALUE, window=Long.MIN_VALUE, receipt=Long.MIN_VALUE, totalTeeth;
    private boolean free,engaged,dirty=true;
    private int drawn,receiptSize;
    private record Follower(BlockPos outlet,GearTrain.Rotation speed){}
    // Only installed followers are visited when the shaft actually buys a stroke.
    private final Map<BlockPos,Follower> cams=new HashMap<>();
    private int[] scene=new int[0];
    private @Nullable AABB bounds;
    GearHead(BlockPos p,BlockState s){super(p,s);}
    void bind(ServerLevel l,VoxelPlant.Snapshot s){
        if(s==structure)return;structure=s;layout=s.formed()?GearTrain.inspect(s):EMPTY;checked=Long.MIN_VALUE;
        cams.clear();
        for(var p:s.parts().values())if(p.state().getBlock() instanceof GearCaseBlock.Port out&&!out.isPlantCore()){
            var key=p.pos().relative(p.state().getValue(GearCaseBlock.Port.FACING));trackCam(l,p.pos(),key);
        }
        int[] newScene=GearTrain.pose(layout,worldPosition);
        if(!Arrays.equals(newScene,scene)){scene=newScene;bounds=null;dirty=true;broadcast(l);}
    }
    void trackCam(ServerLevel l,BlockPos outlet,BlockPos cam){
        var ratio=layout.driven().get(outlet);
        if(ratio!=null&&TransportBlockEntity.present(l,cam) instanceof CamDrumEntity drum&&drum.faces(outlet)){
            cams.put(cam.immutable(),new Follower(outlet,ratio));
        }else cams.remove(cam);
    }
    private void tripCams(ServerLevel l,int teeth){
        for(var it=cams.entrySet().iterator();it.hasNext();){
            var e=it.next();var follower=e.getValue();
            if(TransportBlockEntity.present(l,e.getKey()) instanceof CamDrumEntity drum&&drum.faces(follower.outlet())){
                drum.shaft(l,teeth,follower.speed().exponent());
            }else it.remove();
        }
    }
    boolean clear(ServerLevel l){
        long now=l.getGameTime();
        if(checked!=Long.MIN_VALUE&&now>=checked&&now-checked<5)return free;
        checked=now;free=true;
        for(var p:layout.sweep()){var st=PowerCableBlock.loaded(l,p);if(st==null||!st.isAir()){free=false;break;}}
        return free;
    }
    MechanicalPressBlock.Drive workAt(ServerLevel l,BlockPos outlet,int teeth,MechanicalPressBlock.DriveIntent intent){
        var motion=layout.driven().get(outlet);
        if(motion==null||teeth<1||teeth>motion.maxTeeth()||engaged)return MechanicalPressBlock.Drive.CRANK_STANDBY;
        if(!(l.getBlockState(outlet).getBlock() instanceof GearShiftBlock)&&SignalLanes.held(l,outlet)||SignalLanes.held(l,worldPosition))return MechanicalPressBlock.Drive.MOTOR_PAUSED;
        long now=l.getGameTime(),quarter=now/10;int used=window==quarter?drawn:0;
        if(used+teeth>5)return MechanicalPressBlock.Drive.CRANK_STANDBY;
        // Recursion ends at a real prime mover or at a locked shaft. Prevent a circle of gearboxes
        // from seeing each other as an unmetered source, during either preview or payment.
        engaged=true;
        try {
            var got=MechanicalPressBlock.gearFeed(l,worldPosition,getBlockState().getValue(GearCaseBlock.Port.FACING),teeth,intent);
            if(!got.running())return got;
            boolean commit=intent==MechanicalPressBlock.DriveIntent.RUN||intent==MechanicalPressBlock.DriveIntent.RUN_STORED;
            if(commit){window=quarter;drawn=used+teeth;receiptSize=receipt==now?Math.min(5,receiptSize+teeth):teeth;receipt=now;
                totalTeeth=Math.min(Long.MAX_VALUE-teeth,totalTeeth)+teeth;tripCams(l,teeth);setChanged();broadcast(l);}
            return MechanicalPressBlock.Drive.CRANK_READY;
        }finally{engaged=false;}
    }
    long work(){return totalTeeth;}
    public int[] scene(){return scene;}
    public double turns(long now,float frac){
        long base=Math.floorMod(totalTeeth,8_503_056L); // 16 * 3^n, enough to keep reductions smooth across display wraps.
        double pending=receipt==Long.MIN_VALUE?0:receiptSize*(1.-Math.clamp((now-receipt+frac)/8.,0.,1.));
        return (base-pending)/16.;
    }
    public AABB extent(){
        if(bounds!=null)return bounds;var p=worldPosition;var b=new AABB(p);
        for(int i=0;i+4<scene.length;i+=5){
            var q=p.offset(scene[i],scene[i+1],scene[i+2]);int pitch=scene[i+3];
            if(pitch==PINION_WITH_RISER)pitch=1;
            double radius=pitch<0?.47:pitch*.5;
            b=b.minmax(new AABB(q).inflate(radius,0,radius));
        }
        return bounds=b;
    }
    private void broadcast(ServerLevel l){if(!isRemoved()){var st=getBlockState();l.sendBlockUpdated(worldPosition,st,st,Block.UPDATE_CLIENTS);}}
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);out.putLong("gear_work",totalTeeth);out.putLong("gear_window",window);out.putInt("gear_drawn",drawn);
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);totalTeeth=Math.max(0,in.getLongOr("gear_work",0));
        window=in.getLongOr("gear_window",Long.MIN_VALUE);drawn=Math.clamp(in.getIntOr("gear_drawn",0),0,5);
        digest(in);
    }
    private void digest(ValueInput in){
        totalTeeth=Math.max(0,in.getLongOr("gear_work",totalTeeth));receipt=in.getLongOr("gear_tick",Long.MIN_VALUE);receiptSize=Math.clamp(in.getIntOr("gear_pulse",0),0,5);
        in.getIntArray("gear_scene").ifPresent(a->{if(a.length%5==0&&a.length<=5*VoxelPlant.PART_LIMIT){scene=a;bounds=null;}});
    }
    @Override public void onDataPacket(net.minecraft.network.Connection connection,ValueInput in){digest(in);}
    @Override public void handleUpdateTag(ValueInput in){digest(in);}
    private CompoundTag snapshot(boolean include){var n=new CompoundTag();n.putLong("gear_work",totalTeeth);n.putLong("gear_tick",receipt);n.putInt("gear_pulse",receiptSize);
        if(include)n.putIntArray("gear_scene",scene);return n;}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider p){return snapshot(true);}
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){
        return ClientboundBlockEntityDataPacket.create(this,(e,p)->{boolean shape=dirty;dirty=false;return snapshot(shape);});
    }
}
