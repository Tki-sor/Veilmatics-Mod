package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import org.jspecify.annotations.Nullable;

/// Seven actual pieces rather than a rotor selected from a size menu.
public class MillwheelBlock extends VoxelPlantBlock{
 static final String FAMILY="waterwheel_house",KEY="status.veilmatics.wheel_hall.";
 MillwheelBlock(Properties p,String role,boolean core){super(p,FAMILY,role,core);}
 @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
  var g=VoxelPlant.read(l,p);var e=MillwheelDrive.core(l,g);
  if(e==null)return Component.translatable(KEY+"form");
  return Component.translatable(KEY+"read",e.form.rows().size(),e.form.diameter(),e.form.spoons(),e.flux,e.stored(),Component.translatable(KEY+e.condition));
 }
 public static class Bearing extends MillwheelBlock{
  public static final EnumProperty<Direction.Axis> AXIS=BlockStateProperties.HORIZONTAL_AXIS;
  public Bearing(Properties p,boolean master){super(p,master?"mill_bearing":"mill_axle",master);registerDefaultState(defaultBlockState().setValue(AXIS,Direction.Axis.X));}
  public static Bearing axle(Properties p){return new Bearing(p,false);}
  @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(AXIS);}
  @Override public BlockState getStateForPlacement(BlockPlaceContext c){var a=c.getClickedFace().getAxis();return defaultBlockState().setValue(AXIS,a.isHorizontal()?a:c.getHorizontalDirection().getAxis());}
  @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(AXIS,r.rotate(Direction.fromAxisAndDirection(s.getValue(AXIS),Direction.AxisDirection.POSITIVE)).getAxis());}
 }
 public static final class Main extends Bearing implements EnergyBuffer.Host{
  public Main(Properties p){super(p,true);}
  @Override public MillwheelDrive newBlockEntity(BlockPos p,BlockState s){return new MillwheelDrive(p,s);}
  @Override protected boolean accepts(VoxelPlant.Snapshot g){return MillwheelForm.read(g).ready();}
  @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot g){return g.formed()?null:Component.translatable(KEY+"form");}
  @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot g){if(TransportBlockEntity.present(l,p) instanceof MillwheelDrive e){e.bind(l,g);if(e.form.ready()&&!l.getBlockTicks().hasScheduledTick(p,this))l.scheduleTick(p,this,3);}}
  @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,RandomSource r){var g=VoxelPlant.read(l,p);var e=MillwheelDrive.core(l,g);if(e==null)return;e.bind(l,g);if(e.form.ready())l.scheduleTick(p,this,e.pass(l)?10:30);}
 }
 public static final class Spoke extends MillwheelBlock{
  public static final EnumProperty<Direction.Axis> AXIS=BlockStateProperties.AXIS;
  public Spoke(Properties p){super(p,"wheel_spoke",false);registerDefaultState(defaultBlockState().setValue(AXIS,Direction.Axis.Y));}
  @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(AXIS);}
  @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(AXIS,c.getClickedFace().getAxis());}
  @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(AXIS,r.rotate(Direction.fromAxisAndDirection(s.getValue(AXIS),Direction.AxisDirection.POSITIVE)).getAxis());}
 }
 public enum Job{BUCKET,NOZZLE,TAIL,OUTPUT}
 public static final class Face extends MillwheelBlock{
  public static final EnumProperty<Direction> FACING=BlockStateProperties.FACING;final Job job;
  private Face(Properties p,Job j){super(p,j.name().toLowerCase(java.util.Locale.ROOT),false);job=j;registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));}
  public static Face bucket(Properties p){return new Face(p,Job.BUCKET);} public static Face nozzle(Properties p){return new Face(p,Job.NOZZLE);}
  public static Face tail(Properties p){return new Face(p,Job.TAIL);} public static Face shaft(Properties p){return new Face(p,Job.OUTPUT);}
  @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACING);}
  @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getClickedFace());}
  @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
  @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
  @Override protected boolean admitsJoint(BlockState s,Direction d){return job==Job.BUCKET||s.getValue(FACING)!=d;}
  @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),Component.translatable(KEY+job.name().toLowerCase(java.util.Locale.ROOT)));}
  static boolean outlet(BlockState s){return s.getBlock() instanceof Face f&&f.job==Job.OUTPUT;}
  static boolean wet(BlockState s){return s.getBlock() instanceof Face f&&(f.job==Job.NOZZLE||f.job==Job.TAIL);}
 }
}
