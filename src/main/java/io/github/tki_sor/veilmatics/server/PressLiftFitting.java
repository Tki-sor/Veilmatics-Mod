package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.capabilities.Capabilities;
import org.jspecify.annotations.Nullable;

/// Optional transport fittings for the existing press, not a second
/// controller. The block direction marks the exposed rail or conveyor side.
public class PressLiftFitting extends VoxelPlantBlock {
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty INBOUND=BooleanProperty.create("inbound"), FITTED=BooleanProperty.create("fitted");
    public enum Bend implements net.minecraft.util.StringRepresentable{
        STRAIGHT, LEFT, RIGHT;
        @Override public String getSerializedName(){return name().toLowerCase(java.util.Locale.ROOT);}
    }
    public static final EnumProperty<Bend> BEND=EnumProperty.create("bend",Bend.class);
    static final String RAIL="press_lift_rail", HEAD="press_lift_head", DOCK="press_lift_dock";
    private static final VoxelShape RAIL_SHAPE=Shapes.or(box(1.8,0,11.6,3.2,16,15.15),
            box(12.8,0,11.6,14.2,16,15.15),box(1.8,2.7,14.7,14.2,4.75,15.95));
    private static final VoxelShape DOCK_SHAPE=Shapes.or(box(1,0,1,15,3.25,15),box(1.3,3.25,0,3.2,7,16),
            box(12.8,3.25,0,14.7,7,16),box(3.2,4.4,1,12.8,6.75,15));
    private static final VoxelShape HEAD_SHAPE=Shapes.or(box(1,11.2,1,15,16,15),
            box(1.7,3.1,3.85,4.6,11.2,13.2),box(11.4,3.1,3.85,14.3,11.2,13.2));
    private final java.util.Map<Direction,VoxelShape> collision;
    protected PressLiftFitting(Properties props,String role,VoxelShape shape){
        super(props,PressHallPlan.FAMILY,role,false);collision=Shapes.rotateHorizontal(shape);
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(FITTED,false));
    }
    public static PressLiftFitting rail(Properties props){return new PressLiftFitting(props,RAIL,RAIL_SHAPE);}
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
        super.createBlockStateDefinition(b);b.add(FACING,FITTED);
    }
    @Override protected boolean shapeChanged(BlockState a,BlockState b){
        return super.shapeChanged(clean(a),clean(b));
    }
    private static BlockState clean(BlockState a){
        a=a.setValue(FITTED,false);return a.hasProperty(BEND)?a.setValue(BEND,Bend.STRAIGHT):a;
    }
    @Override protected BlockState planState(BlockState live){return super.planState(clean(live));}
    @Override public BlockState formSurface(BlockState state,BlockPos pos,java.util.function.Function<BlockPos,@Nullable BlockState> neighbors){
        return state.getValue(FORMED)?state:clean(state);
    }
    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext c){
        var s=super.getStateForPlacement(c);return s==null?null:s.setValue(FACING,c.getHorizontalDirection().getOpposite());
    }
    @Override protected BlockState rotate(BlockState s,Rotation r){return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));}
    @Override protected BlockState mirror(BlockState s,Mirror m){return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING)));}
    @Override protected VoxelShape getShape(BlockState s,BlockGetter world,BlockPos p,CollisionContext c){
        return collision.get(s.getValue(FACING));
    }
    @Override public Component readStatus(ServerLevel level,BlockPos p,BlockState state) {
        return PressTowerStatus.fitting(level,p);
    }
    public static final class Head extends PressLiftFitting implements PowerInlet{
        public Head(Properties props){super(props,HEAD,HEAD_SHAPE);}
        @Override public boolean acceptsPower(BlockState s,Direction from){
            return !VoxelPlantBlock.joined(s,from);
        }
        @Override protected @Nullable LayoutPort layoutPort(ServerLevel l,BlockPos p,BlockState s){
            return new LayoutPort(s.getValue(FACING).getClockWise(),Component.translatable("status.veilmatics.press_lift.drive"));
        }
    }
    public static final class Dock extends PressLiftFitting{
        public Dock(Properties props){super(props,DOCK,DOCK_SHAPE);registerDefaultState(defaultBlockState().setValue(INBOUND,false).setValue(BEND,Bend.STRAIGHT));}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
            super.createBlockStateDefinition(b);b.add(INBOUND,BEND);
        }
        @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos p,Player player,BlockHitResult hit) {
            if(!player.isShiftKeyDown()||!MachineHints.handsEmpty(player))return super.useWithoutItem(s,l,p,player,hit);
            if(l instanceof ServerLevel world&&player instanceof ServerPlayer actor&&MachinePorts.permitted(actor,world,p)){
                var next=s.cycle(INBOUND);l.setBlockAndUpdate(p,next);VoxelPlant.changed(world,p);
                actor.sendOverlayMessage(Component.translatable("status.veilmatics.press_lift."+(next.getValue(INBOUND)?"feed":"exit")));
            }
            return InteractionResult.SUCCESS;
        }
        @Override protected VoxelShape getShape(BlockState s,BlockGetter world,BlockPos p,CollisionContext c){
            var out=s.getValue(FACING);
            if(!s.getValue(FITTED)||!s.getValue(FORMED))return PressDockFootprint.loose(out);
            var in=switch(s.getValue(BEND)){
                case STRAIGHT -> out.getOpposite();
                case LEFT -> out.getCounterClockWise();
                case RIGHT -> out.getClockWise();
            };
            return PressDockFootprint.working(in,out,joined(s,out));
        }
        /// The installed route and the adjoining transport are separate.
        /// Report only a real immediate contact, and never speculate on
        /// available storage, the next belt, or a later cargo receipt.
        @Override public Component readStatus(ServerLevel l,BlockPos p,BlockState s){
            var prefix="status.veilmatics.press_lift.probe.";
            if(!s.getValue(FORMED)||!s.getValue(FITTED))return Component.translatable(prefix+"unfitted");
            var face=s.getValue(FACING);
            var side=Component.translatable("hud.veilmatics."+face.getSerializedName());
            if(joined(s,face))return super.readStatus(l,p,s);
            var next=p.relative(face);
            var neighbor=PowerCableBlock.loaded(l,next);
            if(neighbor==null)return Component.translatable(prefix+"unloaded",side);
            var incoming=s.getValue(INBOUND);
            if(neighbor.getBlock() instanceof TransportBlock.Belt){
                if(neighbor.getValue(TransportBlock.SLOPE)!=TransportBlock.Slope.FLAT)
                    return Component.translatable(prefix+"flat",side);
                var beltTravel=TransportBlock.output(neighbor);
                boolean aligned=incoming?beltTravel==face.getOpposite():
                        ConveyorGeometry.takesFromMachine(neighbor,next,p,beltTravel.getOpposite());
                if(!aligned)return Component.translatable(prefix+"reverse",side);
                if(BeltPortTransfer.at(l,next,face.getOpposite(),!incoming)==null)
                    return Component.translatable(prefix+"unavailable",side);
            }else if(l.getCapability(Capabilities.Item.BLOCK,next,face.getOpposite())==null)
                return Component.translatable(prefix+"gap",side);
            return Component.translatable(prefix+(incoming?"incoming":"outgoing"),side);
        }

        @Override protected @Nullable LayoutPort layoutPort(ServerLevel l,BlockPos p,BlockState s){
            return new LayoutPort(s.getValue(FACING),Component.translatable("status.veilmatics.press_lift."+(s.getValue(INBOUND)?"feed":"exit")));
        }
    }
}
