package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import org.jspecify.annotations.Nullable;

/// Each shelf, valve and guide belongs to the structure the player actually builds.
public class CanalLift extends VoxelPlantBlock {
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty BERTH=IntegerProperty.create("berth",0,2);
    /// Same running water account and size limit used by the server for a real deck.
    public static int displacementMb(int area, int rise) { return area * rise * LockCourses.MB; }
    public static int cargoLimit(int area) { return area * LockCourses.PARCELS; }
    public CanalLift(Properties p,String role,boolean core){super(p,"canal_lift",role,core);}
    private static VoxelShape shape(Direction dir,double[]... cuboids){
        VoxelShape r=Shapes.empty();for(var b:cuboids){double a=b[0],c=b[2],x=b[3],z=b[5];
            r=Shapes.or(r,switch(dir){
                case EAST->Block.box(16-z,b[1],a,16-c,b[4],x);case SOUTH->Block.box(16-x,b[1],16-z,16-a,b[4],16-c);
                case WEST->Block.box(c,b[1],16-x,z,b[4],16-a);default->Block.box(a,b[1],c,x,b[4],z);});}return r;
    }
    private static java.util.Map<Direction,VoxelShape> rotated(double[]... boxes){
        var shapes=new java.util.EnumMap<Direction,VoxelShape>(Direction.class);for(var d:Direction.Plane.HORIZONTAL)shapes.put(d,shape(d,boxes));return shapes;
    }
    private static final VoxelShape MACHINE=shape(Direction.NORTH,new double[]{.2,0,.2,15.8,6.1,15.8},new double[]{1.45,6.1,3.7,14.55,12.55,12.4},new double[]{1.5,6.1,.5,8.8,13.8,3.2});
    private static final java.util.Map<Direction,VoxelShape> LANDING=rotated(new double[]{1,0,.55,15,4.7,15.6},new double[]{1.2,4.7,11.9,3.1,8,14.95},new double[]{12.8,4.7,11.9,14.2,8,14.95});
    private static final java.util.Map<Direction,VoxelShape> TRACK=rotated(new double[]{1.5,0,5.9,14.5,16,9.5},new double[]{3.23,0,.2,5.58,16,6.1},new double[]{10.42,0,.2,12.77,16,6.1});
    private static final java.util.Map<Direction,VoxelShape> VALVE=rotated(new double[]{1,0,.4,15,3.7,15.5},new double[]{1.8,3.7,.4,4.55,12.5,15.3},new double[]{11.45,3.7,.4,14.2,12.5,15.3},new double[]{4.55,9.55,3.9,11.45,12.5,15.2},new double[]{4.75,12.5,5.8,11.2,15,11.15});
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c){
        if(this instanceof Core)return MACHINE;
        if(this instanceof Scale)return Block.box(1,0,1,15,16,15);
        return (this instanceof Guide?TRACK:this instanceof Landing?LANDING:VALVE).get(s.getValue(FACING));
    }
    public static final class Core extends CanalLift implements EntityBlock {
        public Core(Properties p){super(p,"core",true);}
        @Override protected net.minecraft.world.InteractionResult useWithoutItem(BlockState s,Level w,BlockPos p,net.minecraft.world.entity.player.Player player,net.minecraft.world.phys.BlockHitResult hit){
            if(player.isShiftKeyDown()&&MachineHints.handsEmpty(player)&&player instanceof net.minecraft.server.level.ServerPlayer actor&&w instanceof ServerLevel l
                    &&MachinePorts.permitted(actor,l,p)&&l.getBlockEntity(p) instanceof CanalLockEntity lock&&lock.requestService(l)){
                actor.sendOverlayMessage(lock.status());return net.minecraft.world.InteractionResult.SUCCESS;
            }return super.useWithoutItem(s,w,p,player,hit);
        }
        @Override protected boolean accepts(VoxelPlant.Snapshot s){return LockCourses.find(s)!=null;}
        @Override public BlockEntity newBlockEntity(BlockPos p,BlockState s){return new CanalLockEntity(p,s);}
        @Override public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level world,BlockState s,BlockEntityType<T> t){
            return world instanceof ServerLevel l && t==ContentRegistry.CANAL_LIFT_BODY.get()?(w,p,b,e)->((CanalLockEntity)e).step(l):null;
        }
    }
    public static class Oriented extends CanalLift {
        public Oriented(Properties p,String role){super(p,role,false);registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACING);}
        @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext c){var s=super.getStateForPlacement(c);return s==null?null:s.setValue(FACING,c.getHorizontalDirection().getOpposite());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
        @Override protected boolean admitsJoint(BlockState s,Direction d){return d!=s.getValue(FACING);}
        @Override protected @Nullable LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACING),getName());}
    }
    public static final class Guide extends Oriented {public Guide(Properties p){super(p,"guide");}}
    public static final class Sluice extends Oriented {
        public static final IntegerProperty BALANCE=IntegerProperty.create("balance",0,3);
        public Sluice(Properties p){super(p,"sluice");registerDefaultState(defaultBlockState().setValue(BALANCE,0));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(BALANCE);}
        @Override protected boolean shapeChanged(BlockState a,BlockState b){return super.shapeChanged(a.setValue(BALANCE,0),b.setValue(BALANCE,0));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(BALANCE,0);}
    }
    public static final class Scale extends CanalLift {
        public static final IntegerProperty LOAD=IntegerProperty.create("load",0,4);
        public Scale(Properties p){super(p,"scale",false);registerDefaultState(defaultBlockState().setValue(LOAD,0));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(LOAD);}
        @Override protected boolean shapeChanged(BlockState old,BlockState next){return super.shapeChanged(old.setValue(LOAD,0),next.setValue(LOAD,0));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(LOAD,0);}
        @Override protected boolean hasAnalogOutputSignal(BlockState s){return true;}
        @Override protected int getAnalogOutputSignal(BlockState s,Level world,BlockPos p,Direction face){return Math.min(15,s.getValue(LOAD)*4);}
    }
    public static class Landing extends Oriented {
        public Landing(Properties p){this(p,"landing");}
        protected Landing(Properties p,String role){super(p,role);registerDefaultState(defaultBlockState().setValue(BERTH,0));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(BERTH);}
        @Override protected boolean shapeChanged(BlockState old,BlockState next){return super.shapeChanged(old.setValue(BERTH,0),next.setValue(BERTH,0));}
        @Override protected BlockState planState(BlockState s){return super.planState(s).setValue(BERTH,0);}
    }
    public static final class Backhaul extends Landing {
        public Backhaul(Properties p){super(p,"backhaul");}
    }
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState b){
        var s=VoxelPlant.read(l,p);if(s.core()!=null&&TransportBlockEntity.present(l,s.core()) instanceof CanalLockEntity e)return e.status();
        return super.readStatus(l,p,b);
    }
}
