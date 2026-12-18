package io.github.tki_sor.veilmatics.server;
import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static net.minecraft.core.Direction.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/// Shared real-world construction scene for the game client and the native GameTest.
/// P is the first real die. WEST stays the one input crank. All additions run EAST.
public final class FlywheelPressLineFixture {
 private static void deposit(Container box,ItemStack stack){
    for(int i=0;i<box.getContainerSize();i++)if(box.getItem(i).isEmpty()){box.setItem(i,stack);box.setChanged();return;}
    throw new IllegalStateException("The physical storage box has no free slot");
 }
 private FlywheelPressLineFixture(){}
 public static final class Rig {
   public final ServerLevel l; public final BlockPos p,crown,cabinet,drive;
   public final PortalGroundSupply.Site source;
   public final Set<Integer> active=new TreeSet<>();
   public final Map<Integer,Integer> bank=new TreeMap<>();
   private final Set<BlockPos> pads=new HashSet<>();
   public int reach=0;
   Rig(ServerLevel world,BlockPos root,boolean supply){l=world;p=root.immutable();crown=p.above(3);cabinet=p.west().south();drive=crown.west();
      for(int x=-9;x<=12;x++)for(int z=-7;z<=5;z++)pad(p.offset(x,-2,z));
      if(supply)for(int i=3;i<=5;i++){var base=drive.west(i).below(5);if(l.getBlockState(base).is(MILL_FLOOR.get()))air(base);
         var under=base.below();if(l.getBlockState(under).is(Blocks.BARRIER))l.setBlockAndUpdate(under,MILL_FLOOR.get().defaultBlockState());else pad(under);}
      put(crown,PORTAL_PRESS_LINK.get().defaultBlockState().setValue(PortalPressLink.FACING,NORTH));
      put(p.below(),HALL_PRESS_BEAM.get());put(crown.south(),HALL_PRESS_BEAM.get());rear(0);
      put(drive,HALL_PRESS_ECCENTRIC.get().defaultBlockState().setValue(PressHallEccentricBlock.FACING,WEST));
      put(cabinet,HALL_PRESS_CONTROL.get().defaultBlockState().setValue(PressHallController.SOCKET,SOUTH));
      var cs=l.getBlockState(cabinet);MachinePorts.resolve(l,cabinet,cs).with(MachinePorts.Role.POWER,SOUTH).write(l,cabinet,cs);
      add(0); source=supply?PortalGroundSupply.install(l,drive,WEST,5,12):null;refresh();
   }
   void rear(int x){var q=die(x).south();put(q.below(),HALL_PRESS_BEAM.get());for(int y=0;y<3;y++)put(q.above(y),HALL_PRESS_COLUMN.get());}
   void put(BlockPos q,Block b){put(q,b.defaultBlockState());}
   void put(BlockPos q,BlockState b){if(!l.getBlockState(q).is(b.getBlock())&&!l.isEmptyBlock(q))throw new IllegalStateException("occupied edit "+q+" "+l.getBlockState(q)+" -> "+b);l.setBlockAndUpdate(q,b);}
   void pad(BlockPos q){if(l.isEmptyBlock(q))put(q,MILL_FLOOR.get());}
   void air(BlockPos q){l.setBlockAndUpdate(q,Blocks.AIR.defaultBlockState());}
   void refresh(){VoxelPlant.refresh(l,cabinet);}
   public PressHallCabinet controller(){return (PressHallCabinet)l.getBlockEntity(cabinet);}
   public PortalPressPlan.Bridge shape(){return PortalPressPlan.read(VoxelPlant.read(l,cabinet)).bridges().stream().filter(b->b.link().equals(crown)).findFirst().orElse(null);}
   public PortalPressRun run(){return controller().portal(crown);}
   public BlockPos die(int x){return p.east(x);} public BlockPos ram(int x){return die(x).above(2);}
   public BlockPos in(int x){return die(x).north(4);} public BlockPos out(int x){return die(x).east().north(3);}
   public Container box(BlockPos q){return (Container)l.getBlockEntity(q);}
   public int count(int x){var b=box(out(x));return b==null?bank.getOrDefault(x,0):b.countItem(IRON_PLATE.get())+bank.getOrDefault(x,0);}
   public int total(){int n=0;for(var x:active)n+=count(x);for(var e:bank.entrySet())if(!active.contains(e.getKey()))n+=e.getValue();return n;}
   public void feed(int x,int n){if(!active.contains(x))throw new IllegalArgumentException();deposit(box(in(x)),new ItemStack(Items.IRON_INGOT,n));}
   public void extend(int end){if(end<reach)throw new IllegalArgumentException();
     for(int x=reach+1;x<=end;x++){put(crown.east(x),HALL_PRESS_BEAM.get());put(crown.east(x).south(),HALL_PRESS_BEAM.get());var rail=die(x).below();if(pads.remove(rail)&&l.getBlockState(rail).is(MILL_FLOOR.get()))air(rail);put(rail,HALL_PRESS_BEAM.get());}
     if(end>=3&&reach<3)rear(3);if(end>=7&&reach<7)rear(7);
     reach=end;refresh();
   }
   public void add(int x){if(x>reach||!active.add(x))throw new IllegalArgumentException();
      var q=die(x);rear(x);put(q,HALL_PRESS_BED.get().defaultBlockState().setValue(PressHallBed.FACING,NORTH));put(ram(x),HALL_PRESS_RAM.get());
      put(q.north(),HALL_PRESS_INTAKE.get().defaultBlockState().setValue(PressBedTransferBlock.FACING,NORTH));
      put(q.north(2),HALL_PRESS_ROLLOUT.get().defaultBlockState().setValue(PressBedTransferBlock.FACING,NORTH).setValue(PressBedTransferBlock.INBOUND,true));
      put(q.north(3),BELT.get().defaultBlockState().setValue(TransportBlock.FACING,SOUTH));put(in(x),WORKS_CRATE.get());
      put(q.east(),HALL_PRESS_PUSHER.get().defaultBlockState().setValue(PressBedTransferBlock.FACING,NORTH));
      put(q.east().north(),HALL_PRESS_ROLLOUT.get().defaultBlockState().setValue(PressBedTransferBlock.FACING,NORTH).setValue(PressBedTransferBlock.INBOUND,false));
      put(q.east().north(2),BELT.get().defaultBlockState().setValue(TransportBlock.FACING,NORTH));put(out(x),WORKS_CRATE.get());
      for(var port:List.of(q.north(),q.north(2),q.north(3),in(x),q.east(),q.east().north(),q.east().north(2),out(x))){
         var floor=port.below();if(l.isEmptyBlock(floor)){pad(floor);pads.add(floor.immutable());}
      }
      var ds=l.getBlockState(q);MachinePorts.resolve(l,q,ds).with(MachinePorts.Role.FEED,NORTH).with(MachinePorts.Role.PRODUCT,EAST).write(l,q,ds);
      refresh();
   }
   public void remove(int x){if(x==0||!active.contains(x)||run().working()||laneWip(x)!=0||box(in(x)).countItem(Items.IRON_INGOT)!=0)throw new IllegalStateException("station not parked "+x);
      // Keep the real warehouse inventory. Transfer its plates into a named reserve crate before moving the old lane.
      var reserve=p.offset(-1,0,4);if(l.isEmptyBlock(reserve)){pad(reserve.below());put(reserve,WORKS_CRATE.get());}
      var old=box(out(x));int n=old.countItem(IRON_PLATE.get());for(int i=0;i<old.getContainerSize();i++)if(!old.getItem(i).isEmpty())deposit(box(reserve),old.removeItem(i,64));
      bank.merge(x,n,Integer::sum);
      var q=die(x);for(var v:List.of(ram(x),q,q.north(),q.north(2),q.north(3),in(x),q.east(),q.east().north(),q.east().north(2),out(x))){air(v);var floor=v.below();if(pads.remove(floor)&&l.getBlockState(floor).is(MILL_FLOOR.get()))air(floor);}
      active.remove(x);refresh();
   }
   public int laneWip(int x){var q=die(x);int n=0;if(l.getBlockEntity(q) instanceof PressBayEntity bay)n+=bay.visibleCount();
     for(var a:List.of(q.north(),q.north(2),q.east(),q.east().north()))if(l.getBlockEntity(a) instanceof PressBedSeat s)for(int i=0;i<3;i++)n+=s.shown(i).getCount();
     for(var a:List.of(q.north(3),q.east().north(2)))if(l.getBlockEntity(a) instanceof TransportBlockEntity b)n+=b.cargo().getCount();return n;}
 }
 /// No private furnace, accumulator or preloaded motor; the campus builder supplies the actual shaft.
 public static Rig prepareExternalDrive(ServerLevel world,BlockPos p){return new Rig(world,p,false);}
 public static Rig prepare(ServerLevel world,BlockPos p){return new Rig(world,p,true);}
}
