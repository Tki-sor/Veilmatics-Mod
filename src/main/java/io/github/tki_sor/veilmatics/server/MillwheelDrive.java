package io.github.tki_sor.veilmatics.server;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;
import static io.github.tki_sor.veilmatics.server.MechanicalPressBlock.*;
import static io.github.tki_sor.veilmatics.simulation.CrankTravel.TOOTH_J;

/// The energy and coarse phase for every bucket on this piece of shaft. No
/// individual paddle block ticks, stores water or transmits animation packets.
public final class MillwheelDrive extends EnergyBuffer{
 MillwheelForm.Layout form=MillwheelForm.NONE;private VoxelPlant.@Nullable Snapshot graph;private final WheelSweep sweep=new WheelSweep();
 String condition="waiting";int flux;
 private int fraction,nextJet,nextTail,drawn,advance;private long window=Long.MIN_VALUE,phase,turned=Long.MIN_VALUE,totalMb,totalOut;
 private boolean wet,dirty=true;private int[] scene=new int[0];private @Nullable AABB bounds;
 MillwheelDrive(BlockPos p,BlockState s){super(p,s);}
 int stored(){return Math.max(0,joules());}
 static @Nullable MillwheelDrive core(ServerLevel l,VoxelPlant.Snapshot g){var c=g.core();return c!=null&&g.formed()&&TransportBlockEntity.present(l,c) instanceof MillwheelDrive e?e:null;}
 void bind(ServerLevel l,VoxelPlant.Snapshot g){
  if(g==graph)return;graph=g;form=g.formed()?MillwheelForm.read(g):MillwheelForm.NONE;
  sweep.reset(l,form);var a=MillwheelForm.pose(form,worldPosition);if(!Arrays.equals(scene,a)){scene=a;bounds=null;dirty=true;sync(l);}
 }
 @Override public void setRemoved(){if(level instanceof ServerLevel l)sweep.forget(l);super.setRemoved();}
 private int capacity(){return Math.clamp(1200L*form.spoons(),0,48_000);}
 boolean pass(ServerLevel l){
  flux=0;condition="dry";if(wet||SignalLanes.held(l,worldPosition)){condition="held";return false;}
  if(!sweep.checked(l)){condition="obstructed";return false;}
  if(stored()>=capacity()){condition="charged";return false;}
  var jets=form.jets();var tails=form.tails();if(jets.isEmpty()||tails.isEmpty())return false;
  wet=true;
  try{
   // At most four jets and four drains per wake. Round-robin both lists so
   // large builds cannot indefinitely starve their last vessel or rotor row.
   var perRow=new IdentityHashMap<MillwheelForm.Row,Integer>();int used=0;
   int j0=Math.floorMod(nextJet,jets.size()),t0=Math.floorMod(nextTail,tails.size());
   for(int j=0;j<Math.min(4,jets.size());j++){
    var jet=jets.get((j+j0)%jets.size());if(SignalLanes.held(l,jet.p()))continue;
    var feed=MillwheelWater.supply(l,jet);if(feed==null||feed.available()<=0)continue;
    var row=jet.row();int remaining=row.sweep()-perRow.getOrDefault(row,0);
    for(int k=0;remaining>0&&k<Math.min(4,tails.size());k++){
     var tail=tails.get((k+t0)%tails.size());if(tail.p().getY()>row.hub().getY()||SignalLanes.held(l,tail.p()))continue;
     var line=FluidLine.makeup(l,tail.p().relative(tail.out()),tail.out().getOpposite());if(line.exhausted()||line.hot()||line.room()==0){condition="blocked";continue;}
     int packet=Math.min(remaining,Math.min(feed.available(),line.room()));int head=MillwheelWater.drop16(feed,line,jet,tail,packet);
     if(head<=0){condition="level";continue;}
     // Reduced bucket coverage cannot capture more than the same volume on
     // a full four-arm rotor. The unharvested head is lost in the tailrace.
     int step=head*row.paddles().size();int cap=capacity();int room=(cap-stored())*256-fraction;
     packet=Math.min(packet,room/step);if(packet<=0){condition="charged";continue;}
     int moved=feed.pass(line,packet);if(moved<=0)continue;
     if(isRemoved()||graph!=VoxelPlant.read(l,worldPosition))return false;
     int credit=fraction+moved*step;store(stored()+credit/256);fraction=credit%256;used+=moved;
     perRow.merge(row,moved,Integer::sum);t0=(k+t0+1)%tails.size();break;
    }
   }
   nextJet=(j0+Math.min(4,jets.size()))%jets.size();nextTail=(t0+1)%tails.size();
   if(used<=0)return false;flux=used;condition="running";totalMb=Math.min(totalMb,Long.MAX_VALUE-used)+used;
   // Bounded fixed-point turn at the fitted rim from real water only.
   advance=Math.clamp((long)used*128/(Math.max(1,form.diameter())*Math.max(1,form.rows().size())),1,12800);
   phase=Math.floorMod(phase+advance,1L<<30);turned=l.getGameTime();setChanged();sync(l);return true;
  } finally{wet=false;}
 }
 static Drive turn(ServerLevel l,BlockPos outlet,Direction side,int teeth,DriveIntent intent){
  var state=PowerCableBlock.loaded(l,outlet);if(state==null)return Drive.UNLOADED;if(!MillwheelBlock.Face.outlet(state)||state.getValue(MillwheelBlock.Face.FACING)!=side)return Drive.CRANK_AXIS;
  var g=VoxelPlant.read(l,outlet);var e=core(l,g);if(e==null)return Drive.CRANK_AXIS;e.bind(l,g);
  if(!e.form.outlets().contains(outlet))return Drive.CRANK_AXIS;
  if(SignalLanes.held(l,e.worldPosition)||SignalLanes.held(l,outlet))return Drive.MOTOR_PAUSED;
  long frame=l.getGameTime()/10;int used=frame==e.window?e.drawn:0;
  int toothLimit=Math.min(5,(e.form.diameter()+1)/2);int per=Math.max(1,(e.form.spoons()+1)/2);
  if(teeth<1||teeth>toothLimit||used+teeth>per||e.stored()<teeth*TOOTH_J||e.wet||!e.sweep.checked(l))return Drive.CRANK_STANDBY;
  if(intent==DriveIntent.RUN||intent==DriveIntent.RUN_STORED){int n=teeth*TOOTH_J;e.store(e.stored()-n);e.window=frame;e.drawn=used+teeth;e.totalOut=Math.min(e.totalOut,Long.MAX_VALUE-n)+n;e.setChanged();}return Drive.CRANK_READY;
 }
 public int[] scene(){return scene;}
 public double turns(long now,float partial){double pending=turned==Long.MIN_VALUE?0:advance*(1.-Math.clamp((now-turned+partial)/10.,0.,1.));return(Math.floorMod(phase,1L<<30)-pending)/65536.;}
 public AABB extent(){if(bounds!=null)return bounds;var b=new AABB(worldPosition);for(int i=0;i+4<scene.length;i+=5){var p=worldPosition.offset(scene[i],scene[i+1],scene[i+2]);int r=scene[i+4];b=b.minmax(new AABB(p).inflate(r+.5));}return bounds=b;}
 long water(){return totalMb;}long delivered(){return totalOut;}
 private void sync(ServerLevel l){if(!isRemoved())l.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);}
 @Override protected void saveAdditional(ValueOutput o){super.saveAdditional(o);o.putInt("head_fraction",fraction);o.putLong("wheel_flow",totalMb);o.putLong("wheel_out",totalOut);o.putLong("wheel_phase",phase);o.putLong("shaft_window",window);o.putInt("shaft_drawn",drawn);}
 @Override protected void loadAdditional(ValueInput i){super.loadAdditional(i);fraction=Math.clamp(i.getIntOr("head_fraction",0),0,255);totalMb=Math.max(0,i.getLongOr("wheel_flow",0));totalOut=Math.max(0,i.getLongOr("wheel_out",0));window=i.getLongOr("shaft_window",Long.MIN_VALUE);drawn=Math.max(0,i.getIntOr("shaft_drawn",0));digest(i);}
 private void digest(ValueInput i){phase=i.getLongOr("wheel_phase",phase);turned=i.getLongOr("turn_tick",Long.MIN_VALUE);advance=Math.max(0,i.getIntOr("motion",0));i.getIntArray("paddles").ifPresent(a->{if(a.length%5==0&&a.length<=5*VoxelPlant.PART_LIMIT){scene=a;bounds=null;}});}
 private CompoundTag snapshot(boolean parts){var n=new CompoundTag();n.putLong("wheel_phase",phase);n.putLong("turn_tick",turned);n.putInt("motion",advance);if(parts)n.putIntArray("paddles",scene);return n;}
 @Override public void handleUpdateTag(ValueInput i){digest(i);}@Override public void onDataPacket(net.minecraft.network.Connection n,ValueInput i){digest(i);}
 @Override public CompoundTag getUpdateTag(HolderGetter.Provider ctx){return snapshot(true);}
 @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this,(e,r)->{boolean full=dirty;dirty=false;return snapshot(full);});}
}
