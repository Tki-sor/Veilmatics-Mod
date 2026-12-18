package io.github.tki_sor.veilmatics.server;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

public class PlateRollBlock extends VoxelPlantBlock {
    static final String FAMILY="plate_bending",KEY="status.veilmatics.plate_bending.";
    PlateRollBlock(Properties p,String role,boolean core){super(p,FAMILY,role,core);}
    @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){var snap=VoxelPlant.read(l,p);var g=PlateRollGeometry.read(snap);
        if(!snap.formed()||!g.ready())return Component.translatable(KEY+"form");
        var d=g.die();if(d.plain()!=d.width())return Component.translatable(KEY+"dies",d.channels(),d.plain(),d.width()-d.plain()-d.channels());
        return Component.translatable(KEY+"read",d.width(),d.span(),d.crown().bite(),Component.translatable(KEY+(d.sleeve()?"sleeve":"panel")),d.price());}
    public static class Roll extends PlateRollBlock{
        final int surface;
        public static final EnumProperty<Direction.Axis> AXIS=BlockStateProperties.HORIZONTAL_AXIS;
        public Roll(Properties p){this(p,0);}
        public Roll(Properties p,int surface){super(p,"roll",false);this.surface=surface;registerDefaultState(defaultBlockState().setValue(AXIS,Direction.Axis.Z));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(AXIS);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){Direction d=c.getClickedFace();return defaultBlockState().setValue(AXIS,(d.getAxis().isHorizontal()?d:c.getHorizontalDirection()).getAxis());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(AXIS,r.rotate(Direction.fromAxisAndDirection(s.getValue(AXIS),Direction.AxisDirection.POSITIVE)).getAxis());}
    }
    /// A formed die can be shimmed along its actual shaft without moving the
    /// parent casing. Shifts occupy real locations; copying or mirroring a bank
    /// preserves their physical side. A plain roller has no adjustable collar.
    public static final class Collar extends Roll{
        public static final IntegerProperty REGISTER=IntegerProperty.create("register",0,2);
        public Collar(Properties p,int surface){super(p,surface);registerDefaultState(defaultBlockState().setValue(REGISTER,1));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(REGISTER);}
        @Override protected BlockState rotate(BlockState s,Rotation rot){Direction pos=Direction.fromAxisAndDirection(s.getValue(AXIS),Direction.AxisDirection.POSITIVE);
            Direction aft=rot.rotate(pos);return super.rotate(s,rot).setValue(REGISTER,aft.getAxisDirection()==Direction.AxisDirection.POSITIVE?s.getValue(REGISTER):2-s.getValue(REGISTER));}
        @Override protected BlockState mirror(BlockState s,Mirror m){Direction pos=Direction.fromAxisAndDirection(s.getValue(AXIS),Direction.AxisDirection.POSITIVE);
            return super.mirror(s,m).setValue(REGISTER,m.mirror(pos)==pos?s.getValue(REGISTER):2-s.getValue(REGISTER));}
        static int click(double position){return position<1./3?0:position>2./3?2:1;}
        private static Component side(BlockState s){int v=s.getValue(REGISTER);return Component.translatable("status.veilmatics.roll_register."+(v==1?"center":Direction.fromAxisAndDirection(s.getValue(AXIS),v==0?Direction.AxisDirection.NEGATIVE:Direction.AxisDirection.POSITIVE).getName()));}
        @Override protected InteractionResult useWithoutItem(BlockState s,Level world,BlockPos p,Player who,BlockHitResult hit){
            if(!who.isShiftKeyDown()||!MachineHints.handsEmpty(who))return super.useWithoutItem(s,world,p,who,hit);
            if(world instanceof ServerLevel level && who instanceof ServerPlayer actor && MachinePorts.permitted(actor,level,p)){
                Direction.Axis axis=s.getValue(AXIS);var v=hit.getLocation();
                var target=s.setValue(REGISTER,click(axis==Direction.Axis.X?v.x-p.getX():v.z-p.getZ()));
                if(target!=s){level.setBlockAndUpdate(p,target);VoxelPlant.changed(level,p);}
                actor.sendOverlayMessage(readStatus(level,p,target));
            }return InteractionResult.SUCCESS;
        }
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
            var d=PlateRollGeometry.read(VoxelPlant.read(l,p)).die();if(d==null)return Component.translatable("status.veilmatics.roll_register.free",side(s));
            for(var row:java.util.List.of(d.entry(),d.crown(),d.exit())){
                int x=PlateRollGeometry.along(p,row.axis());if(x<row.first()||x>row.last()||!row.start().relative(row.axis(),x-row.first()).equals(p)||x<d.from()||x>=d.from()+d.width())continue;
                boolean matched=d.entry().profileAt(x)/3==d.crown().profileAt(x)/3&&d.exit().profileAt(x)/3==d.crown().profileAt(x)/3;
                return Component.translatable("status.veilmatics.roll_register."+(matched?"aligned":"off"),side(s));
            }return Component.translatable("status.veilmatics.roll_register.free",side(s));
        }
    }
    public static class End extends PlateRollBlock{
        public static final EnumProperty<Direction> FACE=BlockStateProperties.HORIZONTAL_FACING;
        public End(Properties p){this(p,"chock",false);}
        End(Properties p,String r,boolean c){super(p,r,c);registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACE);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){Direction d=c.getClickedFace();return defaultBlockState().setValue(FACE,d.getAxis().isHorizontal()?d.getOpposite():c.getHorizontalDirection());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
    }
    public static final class Screw extends End{
        public static final IntegerProperty BITE=IntegerProperty.create("bite",0,3);
        public Screw(Properties p){super(p,"screwdown",false);registerDefaultState(defaultBlockState().setValue(BITE,1));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(BITE);}
        @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player who,BlockHitResult hit){
            if(!who.isSecondaryUseActive()||!MachineHints.handsEmpty(who))return super.useWithoutItem(s,l,p,who,hit);
            if(l instanceof ServerLevel sl&&who instanceof ServerPlayer u&&MachinePorts.permitted(u,sl,p)){var a=s.cycle(BITE);l.setBlockAndUpdate(p,a);VoxelPlant.changed(sl,p);u.sendOverlayMessage(Component.translatable(KEY+"bite",a.getValue(BITE)));}return InteractionResult.SUCCESS;}
    }
    public static final class Drive extends End implements EnergyBuffer.Host,PowerInlet{
        public Drive(Properties p){super(p,"drive",true);}
        @Override public boolean acceptsPower(BlockState s,Direction d){return !joined(s,d)&&d!=s.getValue(FACE);}
        @Override public PlateBender newBlockEntity(BlockPos p,BlockState s){return new PlateBender(p,s);}
        @Override protected boolean accepts(VoxelPlant.Snapshot s){return PlateRollGeometry.read(s).ready();}
        @Override protected @Nullable Component layoutHint(VoxelPlant.Snapshot s){return s.formed()?null:Component.translatable(KEY+"form");}
        @Override protected void plantChanged(ServerLevel l,BlockPos p,VoxelPlant.Snapshot s){if(TransportBlockEntity.present(l,p) instanceof PlateBender b){b.bind(l,s);
            if(s.formed()&&!l.getBlockTicks().hasScheduledTick(p,this))l.scheduleTick(p,this,3);}}
        @Override protected void tick(BlockState s,ServerLevel l,BlockPos p,net.minecraft.util.RandomSource r){super.tick(s,l,p,r);if(TransportBlockEntity.present(l,p) instanceof PlateBender b&&s.getValue(FORMED)){b.cycle(l);l.scheduleTick(p,this,10);}}
    }
    public static class Table extends PlateRollBlock{
        public static final EnumProperty<Direction> FACE=BlockStateProperties.FACING;
        final boolean out;
        private Table(Properties p,boolean o){super(p,o?"takeoff":"feed",false);out=o;registerDefaultState(defaultBlockState().setValue(FACE,Direction.NORTH));}
        public static Table feed(Properties p){return new Table(p,false);}
        public static Table takeoff(Properties p){return new Table(p,true);}
        @Override protected boolean admitsJoint(BlockState s,Direction d){return s.getValue(FACE)!=d;}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState>b){super.createBlockStateDefinition(b);b.add(FACE);}
        @Override public BlockState getStateForPlacement(BlockPlaceContext c){return defaultBlockState().setValue(FACE,c.getClickedFace());}
        @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACE,r.rotate(s.getValue(FACE)));}
        @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACE,m.mirror(s.getValue(FACE)));}
        @Override protected LayoutPort layoutPort(BlockState s){return new LayoutPort(s.getValue(FACE),Component.translatable(KEY+(out?"out":"in")));}
    }
}
