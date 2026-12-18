package io.github.tki_sor.veilmatics.server;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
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
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.capabilities.Capabilities;
import org.jspecify.annotations.Nullable;

/// A constituent of the horizontal press, not a machine with its own tick or
/// external inventory capability. The actual controller seats every move.
public class PressBedTransferBlock extends VoxelPlantBlock implements EntityBlock {
    public static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty FITTED=BooleanProperty.create("fitted");
    /// Fitted physical contacts relative to FACING: rear=1, left=2, right=4.
    public static final IntegerProperty ENTRY=IntegerProperty.create("entry",0,7);
    public static final BooleanProperty INBOUND=BooleanProperty.create("inbound");

    private static final VoxelShape LOW=Shapes.or(box(2,0,2,14,3.25,14),
            box(2.2,3.25,0,4.2,5.5,16),box(11.8,3.25,0,13.8,5.5,16),
            box(3.8,4.35,.45,12.2,7,15.55));
    // Side nests are lower than the actual workpiece sweep, not decorative stacks.
    private static final VoxelShape INTAKE=Shapes.or(LOW,box(.82,3.3,5.18,4.67,5.70,10.82),
            box(11.33,3.3,5.18,15.18,5.70,10.82));
    private static final VoxelShape PUSH=Shapes.or(box(1.5,0,1.5,14.5,2.8,14.5),
            box(2,2.8,1.5,5.2,6.65,14.5),box(11,2.8,1.5,14,5.7,14.5),
            box(4.1,3.78,.55,11.9,7,15.45));
    // Fitted contours follow the actual bed-transfer models in sixteenths.
    // Only the installed arms may continue a contact to the edge of the cell.
    private static final Map<Direction,VoxelShape> ARMS=Shapes.rotateHorizontal(Shapes.or(
            box(3.83,1.15,0,4.87,3.48,3.9),
            box(11.13,1.15,0,12.17,3.48,3.9),
            box(3.72,3.48,0,5,4.5,3.9),
            box(11,3.48,0,12.28,4.5,3.9),
            box(4.73,5.09,1.24,11.27,6.47,3.07),
            box(4.45,5.8,1.6,11.55,7,2.64),
            box(3.95,4.5,1.4,5.02,5.95,2.85),
            box(10.98,4.5,1.4,12.05,5.95,2.85)));
    private static final VoxelShape PEDESTAL=Shapes.or(
            box(3.91,0.75,3.91,12.09,2.3,12.09),
            box(4.08,2.3,4.08,11.92,4.53,11.92),
            box(4.58,4.53,4.58,11.42,5.97,11.42),
            box(3.94,0,3.94,6.18,1.51,6.2),
            box(9.82,0,9.8,12.06,1.51,12.06));
    private static final VoxelShape FITTED_INTAKE=Shapes.or(PEDESTAL,
            box(5.02,5.97,5.02,10.98,6.8,10.98),
            box(2.2,1.78,6.25,3.87,5.58,11.31),
            box(12.13,1.78,6.25,13.8,5.58,11.31),
            box(4.4,3.23,10.88,11.6,4.08,13.94),
            box(3.89,3.01,10.68,4.64,4.36,13.48),
            box(11.36,3.01,10.68,12.11,4.36,13.48),
            box(0.82,3.3,5.42,4.67,4.69,10.58),
            box(0.91,4.69,5.53,4.58,5.1,10.47),
            box(0.82,5.1,5.18,4.67,5.7,5.68),
            box(0.82,5.1,10.32,4.67,5.7,10.82),
            box(0.84,5.1,5.68,1.18,5.55,10.32),
            box(11.33,3.3,5.42,15.18,4.69,10.58),
            box(11.42,4.69,5.53,15.09,5.1,10.47),
            box(11.33,5.1,5.18,15.18,5.7,5.68),
            box(11.33,5.1,10.32,15.18,5.7,10.82),
            box(14.82,5.1,5.68,15.16,5.55,10.32));
    private static final VoxelShape FITTED_PUSHER=Shapes.or(PEDESTAL,
            box(5.02,5.97,5.02,10.98,6.8,10.98),
            box(2.17,2.97,5.03,3.83,5.98,11.6),
            box(12.17,2.97,5.03,13.83,5.98,11.6),
            box(2.1,4.1,6.43,4.17,5.84,9.07),
            box(11.83,4.1,6.43,13.9,5.84,9.07),
            box(3.82,3.27,11.39,12.18,4.88,13.82));
    private static final VoxelShape FITTED_ROLLER=Shapes.or(PEDESTAL,
            box(5.02,5.97,5.02,10.98,6.17,10.98),
            box(4.27,0,6.37,11.73,1.24,9.63),
            box(4.92,5.81,6.14,11.08,6.98,7.04),
            box(4.92,5.81,8.96,11.08,6.98,9.86));
    private final Map<Direction,VoxelShape> looseShapes;
    private final List<Map<Direction,VoxelShape>> fittedShapes;
    private PressBedTransferBlock(Properties props,String role,VoxelShape loose,VoxelShape body){
        super(props,PressHallPlan.FAMILY,role,false);
        looseShapes=Shapes.rotateHorizontal(loose);
        fittedShapes=profiles(body);
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(FITTED,false).setValue(ENTRY,0));
    }
    private static List<Map<Direction,VoxelShape>> profiles(VoxelShape body){
        var states=new ArrayList<Map<Direction,VoxelShape>>(8);
        for(int entries=0;entries<8;entries++){
            var north=Shapes.or(body,ARMS.get(Direction.NORTH));
            if((entries&1)!=0)north=Shapes.or(north,ARMS.get(Direction.SOUTH));
            if((entries&2)!=0)north=Shapes.or(north,ARMS.get(Direction.WEST));
            if((entries&4)!=0)north=Shapes.or(north,ARMS.get(Direction.EAST));
            states.add(Shapes.rotateHorizontal(north));
        }
        return List.copyOf(states);
    }

    public static PressBedTransferBlock intake(Properties props){return new PressBedTransferBlock(props,PressBedRoute.INTAKE,INTAKE,FITTED_INTAKE);}
    public static PressBedTransferBlock pusher(Properties props){return new PressBedTransferBlock(props,PressBedRoute.PUSHER,PUSH,FITTED_PUSHER);}
    public static PressBedTransferBlock roller(Properties props){return new Roller(props);}

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
        super.createBlockStateDefinition(b);b.add(FACING,FITTED,ENTRY);
    }
    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext c){
        var s=super.getStateForPlacement(c);return s==null?null:s.setValue(FACING,c.getHorizontalDirection().getOpposite());
    }
    @Override protected boolean shapeChanged(BlockState a,BlockState b){
        return super.shapeChanged(raw(a),raw(b));
    }
    @Override protected BlockState planState(BlockState live){
        return super.planState(raw(live));
    }
    @Override public BlockState formSurface(BlockState live,BlockPos at,Function<BlockPos,@Nullable BlockState> neighbors){
        return live.getValue(FORMED)?live:raw(live);
    }
    private static BlockState raw(BlockState state){return state.setValue(FITTED,false).setValue(ENTRY,0);}
    public static BlockState fitted(BlockState s,PressBedRoute.@Nullable Seat seat){
        if(seat==null||!s.getValue(FORMED))return raw(s);
        var out=seat.outward();var in=seat.joinedBack();
        int mask=(in.contains(out.getOpposite())?1:0)|(in.contains(out.getCounterClockWise())?2:0)|
                (in.contains(out.getClockWise())?4:0);
        return s.setValue(FITTED,true).setValue(ENTRY,mask);
    }
    @Override protected void shellChanged(ServerLevel world,BlockPos p,BlockState shell){
        if(!shell.getValue(FORMED)&&world.getBlockEntity(p) instanceof PressBedSeat rider)rider.advance(world,false);
    }
    @Override protected BlockState rotate(BlockState s,Rotation r){
        return super.rotate(s,r).setValue(FACING,r.rotate(s.getValue(FACING)));
    }
    @Override protected BlockState mirror(BlockState s,Mirror m){
        int entry=s.getValue(ENTRY);
        return super.mirror(s,m).setValue(FACING,m.mirror(s.getValue(FACING))).setValue(ENTRY,
                m==Mirror.NONE?entry:(entry&1)|((entry&2)<<1)|((entry&4)>>1));
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter world,BlockPos p,CollisionContext c){
        var face=s.getValue(FACING);
        return s.getValue(FORMED)&&s.getValue(FITTED)?
                fittedShapes.get(s.getValue(ENTRY)).get(face):looseShapes.get(face);
    }
    @Override public PressBedSeat newBlockEntity(BlockPos p,BlockState s){return new PressBedSeat(p,s);}
    @Override protected @Nullable LayoutPort layoutPort(BlockState s){
        return new LayoutPort(s.getValue(FACING),Component.translatable("status.veilmatics.press_bed.transfer."+role()));
    }
    boolean intake(){return PressBedRoute.INTAKE.equals(role());}

    /// An ordinary press still owns its fitted bed when the adjacent factory
    /// belt is removed. Probe the immediate contact and actual local parcel,
    /// never a guessed downstream capacity or a second production counter.
    @Override public Component readStatus(ServerLevel level,BlockPos at,BlockState s){
        var prefix="status.veilmatics.press_bed.probe.";
        var result=Component.translatable("status.veilmatics.press_bed.transfer."+role()).append(": ");
        var piece=TransportBlockEntity.present(level,at);
        var seat=piece instanceof PressBedSeat stock?stock:null;
        int count=0;
        if(seat!=null)for(int slot=0;slot<3;slot++)count+=seat.shown(slot).getCount();

        var facing=s.getValue(FACING);
        var direction=Component.translatable("hud.veilmatics."+facing.getSerializedName());
        if(!s.getValue(FITTED))result.append(Component.translatable(prefix+(s.getValue(FORMED)?"unseated":"loose")));
        else{
            var neighbor=at.relative(facing);
            var id=PowerCableBlock.loaded(level,neighbor);
            var inbound=intake()||s.getValueOrElse(INBOUND,false);
            if(id==null)result.append(Component.translatable(prefix+"offline",direction));
            else if(joined(s,facing))result.append(Component.translatable(prefix+
                    (id.getBlock() instanceof PressBedTransferBlock&&id.getValue(FITTED)?"linked":"broken"),direction));
            else if(level.getCapability(Capabilities.Item.BLOCK,neighbor,facing.getOpposite())!=null)
                result.append(Component.translatable(prefix+(inbound?"input":"output"),direction));
            else if(id.getBlock() instanceof TransportBlock.Belt){
                var outgoing=TransportBlock.output(id);
                if(id.getValue(TransportBlock.SLOPE)!=TransportBlock.Slope.FLAT)
                    result.append(Component.translatable(prefix+"flat",direction));
                else if(!(inbound?outgoing==facing.getOpposite():
                        ConveyorGeometry.takesFromMachine(id,neighbor,at,outgoing.getOpposite())))
                    result.append(Component.translatable(prefix+"reverse",direction));
                else if(BeltPortTransfer.at(level,neighbor,facing.getOpposite(),!inbound)==null)
                    result.append(Component.translatable(prefix+"offline",direction));
                else result.append(Component.translatable(prefix+(inbound?"input":"output"),direction));
            }else result.append(Component.translatable(prefix+"missing_external",direction));
            if(id!=null&&!inbound&&seat!=null&&count>0&&!seat.occupiedMoving()){
                var blocked=PressHallController.lastRejectedOutlet(level,at,facing);
                if(blocked!=null)result.append(" / ").append(Component.translatable(prefix+"output_rejected_at",
                        blocked.getX(),blocked.getY(),blocked.getZ()));
            }
        }
        if(seat!=null&&count>0){
            var cargo=seat.occupiedMoving()?(seat.pose().duration()>0?"moving":"paused"):
                    seat.stagedDie()!=null?"staged":"held";
            result.append(" / ").append(Component.translatable(prefix+cargo,count));
        }
        if(seat!=null){
            var lot=crownLot(level,at,s,seat);
            if(lot!=null)result.append(" / ").append(lot);
        }
        return result;
    }

    /// An actual fitted intake has exactly one real contact toward its die.
    /// Count only the slot owner, not a warehouse, belt, or partly paid die.
    private @Nullable Component crownLot(ServerLevel level,BlockPos at,BlockState s,PressBedSeat seat){
        if(!intake()||!s.getValue(FITTED)||seat.stagedDie()!=null||seat.occupiedMoving())return null;
        var out=s.getValue(FACING);
        var inward=switch(s.getValue(ENTRY)){
            case 1->out.getOpposite();
            case 2->out.getCounterClockWise();
            case 4->out.getClockWise();
            default->null;
        };
        if(inward==null||!joined(s,inward))return null;
        var dieAt=at.relative(inward);
        if(!TransportBlockEntity.available(level,dieAt)
                ||!(TransportBlockEntity.present(level,dieAt) instanceof PressBayEntity die)
                ||die.job()!=PressDieWork.CROWN
                ||!MachinePorts.resolve(level,dieAt,die.getBlockState()).side(MachinePorts.Role.FEED).equals(inward.getOpposite()))
            return null;

        var uncounted=new java.util.HashMap<net.minecraft.world.item.Item,Integer>();
        for(int slot=0;slot<3;slot++){
            var item=seat.shown(slot);
            if(!item.isEmpty())uncounted.merge(item.getItem(),item.getCount(),Integer::sum);
        }
        var held=new java.util.ArrayList<Component>();var missing=new java.util.ArrayList<Component>();
        for(var needed:die.job().lot()){
            if(uncounted.getOrDefault(needed,0)>0){
                held.add(needed.getDefaultInstance().getHoverName());
                uncounted.merge(needed,-1,Integer::sum);
            }else missing.add(needed.getDefaultInstance().getHoverName());
        }
        var prefix="status.veilmatics.press_bed.probe.";
        return missing.isEmpty()?Component.translatable(prefix+"lot_ready",cargoList(held))
                :Component.translatable(prefix+"lot_waiting",cargoList(held),cargoList(missing));
    }

    private static Component cargoList(java.util.List<Component> parts){
        var prefix="status.veilmatics.press_bed.probe.";
        if(parts.isEmpty())return Component.translatable(prefix+"lot_empty");
        var result=parts.getFirst();
        for(int index=1;index<parts.size();index++)result=Component.translatable(prefix+"lot_join",result,parts.get(index));
        return result;
    }

    @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos at,Player p,BlockHitResult hit){
        if(!p.isShiftKeyDown()||!MachineHints.handsEmpty(p)||!(l.getBlockEntity(at) instanceof PressBedSeat seat)||!seat.occupied())
            return super.useWithoutItem(s,l,at,p,hit);
        if(l instanceof ServerLevel world&&p instanceof ServerPlayer actor){
            if(!MachinePorts.permitted(actor,world,at))return InteractionResult.FAIL;
            var recovery=seat.recover(world,actor);
            if(recovery==PressBedSeat.Recovery.TAKEN)return InteractionResult.SUCCESS;
            var why=recovery==PressBedSeat.Recovery.IN_TRANSIT?"moving":recovery==PressBedSeat.Recovery.LIVE?"running":"empty";
            actor.sendOverlayMessage(Component.translatable("status.veilmatics.press_bed.recover."+why));
            return InteractionResult.FAIL;
        }
        return InteractionResult.SUCCESS;
    }

    public static final class Roller extends PressBedTransferBlock {
        Roller(Properties p){
            super(p,PressBedRoute.ROLLER,LOW,FITTED_ROLLER);registerDefaultState(defaultBlockState().setValue(INBOUND,false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
            super.createBlockStateDefinition(b);b.add(INBOUND);
        }
        @Override protected InteractionResult useWithoutItem(BlockState s,Level l,BlockPos at,Player p,BlockHitResult hit){
            if(!p.isShiftKeyDown()||!MachineHints.handsEmpty(p)
                    ||l.getBlockEntity(at) instanceof PressBedSeat seat&&seat.occupied())return super.useWithoutItem(s,l,at,p,hit);
            if(l instanceof ServerLevel world&&p instanceof ServerPlayer actor&&MachinePorts.permitted(actor,world,at)){
                var next=s.cycle(INBOUND);
                world.setBlockAndUpdate(at,next);
                actor.sendOverlayMessage(Component.translatable("status.veilmatics.press_bed.transfer."+(next.getValue(INBOUND)?"intake_mode":"delivery_mode")));
            }
            return InteractionResult.SUCCESS;
        }
    }
}
