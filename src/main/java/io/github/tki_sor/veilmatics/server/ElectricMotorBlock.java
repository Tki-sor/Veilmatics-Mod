package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.Drive;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.DriveIntent;
import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.SlotChange;
import io.github.tki_sor.veilmatics.server.PowerCableBlock.Finding;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
import io.github.tki_sor.veilmatics.simulation.press.MotorTravel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// 背面进电，正面朝轴。按有效冲程或上升格数扣余力，停机期间不计时。
public final class ElectricMotorBlock extends Block implements PowerProbeItem.LocalReadout {
    private static final String STATUS = "status.veilmatics.electric_motor.";
    private static final int PER_PULSE = MotorTravel.STEPS;
    private static final java.util.Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(Shapes.or(
            box(0, 0, 2, 5, 3, 16), box(11, 0, 2, 16, 3, 16),
            box(1, 3, 4, 15, 11, 15), box(3, 11, 4, 13, 13, 15),
            box(5, 13, 4, 11, 14, 6), box(5, 13, 11, 11, 14, 15),
            box(12, 11, 4, 15.5, 13.5, 14.5), box(12, 13.5, 3.5, 15.5, 14.75, 5), box(3, 3, 2, 13, 13, 4),
            box(5, 5, 0, 11, 11, 2), box(4, 4, 15, 12, 12, 16)));
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty WORK = IntegerProperty.create("work", 0, PER_PULSE - 1);

    public ElectricMotorBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(WORK, 0));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, WORK);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) { return true; }

    private static int signal(BlockState state) {
        return Math.min(15, state.getValue(WORK));
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return signal(state);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (state.getValue(WORK) > 0) ComparatorOutput.update(level, pos, this);
    }

    static int strokeCost(boolean upgraded) {
        return upgraded ? 1 : 2;
    }

    static boolean preferStored(BlockState left, Direction leftFace, BlockState right, Direction rightFace,
                                boolean upgraded) {
        int cost = strokeCost(upgraded);
        return left.getValue(FACING) == leftFace && right.getValue(FACING) == rightFace
                && right.getValue(WORK) < cost && left.getValue(WORK) >= cost;
    }

    /// 一张铁板有九个有动力的行程，出料不扣。魔钢压机每步只用一份。
    static Drive step(ServerLevel level, BlockPos pos, Direction towardPress, boolean upgraded,
                      @Nullable BlockPos inventoryOwner, @Nullable SlotChange plate, DriveIntent intent) {
        return spend(level, pos, towardPress, strokeCost(upgraded), inventoryOwner, plate, intent);
    }

    static Drive lift(ServerLevel level, BlockPos pos, Direction towardBase, BlockPos source, DriveIntent intent) {
        return spend(level, pos, towardBase, 1, source, null, intent);
    }

    static Drive gearbox(ServerLevel level,BlockPos pos,Direction towardLoad,int teeth,DriveIntent intent){
        return spend(level,pos,towardLoad,teeth,null,null,intent);
    }

    private static Drive spend(ServerLevel level, BlockPos pos, Direction towardLoad, int cost,
                               @Nullable BlockPos inventoryOwner, @Nullable SlotChange plate, DriveIntent intent) {
        if (!PowerCableBlock.activePosition(level, pos) || !level.isAreaLoaded(pos, 2)) return Drive.MOTOR_PAUSED;
        BlockState state = level.getBlockState(pos);
        if (!state.is(ContentRegistry.ELECTRIC_MOTOR.get()) || state.getValue(FACING) != towardLoad)
            return Drive.MOTOR_AXIS;
        if (level.hasNeighborSignal(pos)) return Drive.MOTOR_PAUSED;
        int work = state.getValue(WORK);
        boolean run = intent == DriveIntent.RUN || intent == DriveIntent.RUN_STORED;
        if (work < cost) {
            if (intent == DriveIntent.LOCAL || intent == DriveIntent.RUN_STORED) return Drive.MOTOR_STANDBY;
            Finding outcome = pulse(level, pos, inventoryOwner, plate, run);
            /// An empty starter winds only when the first load reaches this motor.
            /// Let that load enter the upper cage, but never claim a free stroke.
            if (outcome == Finding.WINDING || intent == DriveIntent.RELAY && outcome == Finding.STARTER_WAIT)
                return Drive.MOTOR_WINDING;
            if (outcome == Finding.STARTER_LOCKED) return Drive.MOTOR_PAUSED;
            if (outcome == Finding.STARTER_WAIT) return Drive.MOTOR_POWER;
            if (outcome != Finding.READY) {
                // A dry run, a jam or an idle press must not light the feeder.
                // Only record the motor's own unmet stroke, not a phantom
                // reservation on any wire it considered during the search.
                if (run) {
                    PowerCircuit.of(level, true).record(pos, level.getGameTime(), pos.asLong(),
                            Electrical.MOTOR_J, Electrical.MOTOR_J, 0, 0);
                    GridObservers.shortfall(level, pos, Electrical.MOTOR_J);
                }
                return Drive.MOTOR_POWER;
            }
            work += PER_PULSE;
        }
        if (run) {
            var next = state.setValue(WORK, work - cost);
            if (!level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return Drive.MOTOR_PAUSED;
            if (signal(next) != signal(state)) ComparatorOutput.update(level, pos, state.getBlock());
        }
        return Drive.MOTOR_READY;
    }

    private static Finding pulse(ServerLevel level, BlockPos pos, @Nullable BlockPos inventoryOwner,
                                 @Nullable SlotChange plate, boolean run) {
        return PowerCableBlock.supplyForMotor(level, pos, inventoryOwner == null ? pos : inventoryOwner, plate, run);
    }

    private static String phase(ServerLevel level, BlockPos pos, BlockState state, boolean inspectPower) {
        if (!PowerCableBlock.activePosition(level, pos) || !level.isAreaLoaded(pos, 2)) return "unloaded";
        if (level.hasNeighborSignal(pos)) return "paused";
        return phase(level, pos, state, inspectPower, pos, state.getValue(FACING), 0);
    }

    private static boolean missingBranch(String issue) {
        return issue.equals("shaft") || issue.equals("press") || issue.equals("clutch")
                || issue.equals("paused") || issue.equals("unloaded");
    }

    private static String phase(ServerLevel level, BlockPos pos, BlockState state, boolean inspectPower,
                                BlockPos target, Direction front, int fork) {
        int turn = fork;
        for (int distance = 1 + fork; distance <= PressRule.MAX_SHAFTS + 1; distance++) {
            target = target.relative(front);
            if (!PowerCableBlock.activePosition(level, target)) return "unloaded";
            BlockState part = level.getBlockState(target);
            if (part.getBlock() instanceof ShaftForkBlock) {
                if (turn != 0 || distance > PressRule.MAX_SHAFTS
                        || part.getValue(ShaftForkBlock.FACING) != front) return "shaft";
                var live = ShaftForkBlock.live(level, target, part);
                if (live == null) return "unloaded";
                String blocked = "clutch";
                for (int i = 0; i < 2; ++i) {
                    Direction arm = i == 0 ? front.getCounterClockWise() : front.getClockWise();
                    if (!ShaftForkBlock.engaged(live, arm)) continue;
                    String output = phase(level, pos, state, inspectPower, target, arm, distance);
                    if (!missingBranch(output)) return output;
                    if (i == 0 || !output.equals("shaft")) blocked = output;
                }
                return blocked;
            }
            if (part.is(ContentRegistry.SHAFT_ELBOW.get())) {
                Direction exit = ShaftElbowBlock.turn(part, front, distance, turn);
                if (exit == null) return "shaft";
                turn = distance;
                front = exit;
                continue;
            }
            boolean press = part.is(ContentRegistry.MECHANICAL_PRESS.get())
                    && part.getValue(MechanicalPressBlock.FACING).getAxis() != front.getAxis();
            boolean lift = part.is(ContentRegistry.MECHANICAL_LIFT.get())
                    && (part.getValue(TransportBlock.Lift.GEARED) || !level.isInWorldBounds(target.below())
                    || !level.getBlockState(target.below()).is(ContentRegistry.MECHANICAL_LIFT.get()));
            // A formed hall puts the eccentric, not the die or controller, against this axle.
            boolean hall = part.getBlock() instanceof PressHallEccentricBlock
                    && part.getValue(PressHallEccentricBlock.FACING) == front.getOpposite()
                    && VoxelPlant.read(level, target).formed();
            if ((fork != 0 || distance > turn + 1) && (press || lift || hall)) {
                if (!level.isAreaLoaded(target, 2)) return "unloaded";
                if (level.hasNeighborSignal(target)) return "paused";
                int cost = lift || hall ? 1 : strokeCost(part.getValue(MechanicalPressBlock.UPGRADED));
                if (state.getValue(WORK) >= cost) return "stored";
                if (!inspectPower) return "standby";
                return switch (pulse(level, pos, lift ? target : null, null, false)) {
                    case WINDING -> "winding";
                    case STARTER_WAIT -> "starter";
                    case SPAN_LOSS -> "span_loss";
                    case STARTER_LOCKED -> "paused";
                    case READY -> "ready";
                    default -> "power";
                };
            }
            Drive stop = ShaftClutchBlock.obstruction(level, target, part, front.getAxis());
            if (stop == Drive.CLUTCH || stop == Drive.UNLOADED) return stop.message;
            if (stop == Drive.MISALIGNED) return "shaft";
            if (stop != null) return distance == turn + 1 ? "shaft" : "press";
        }
        return "press";
    }

    private static Component summary(ServerLevel level, BlockPos pos, BlockState state, boolean inspectPower) {
        return Component.translatable(STATUS + "summary",
                Component.translatable(STATUS + phase(level, pos, state, inspectPower)), state.getValue(WORK));
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return summary(level, pos, state, false);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.getItem() instanceof BlockItem ? InteractionResult.PASS : InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server) player.sendOverlayMessage(summary(server, pos, state, true));
        return InteractionResult.SUCCESS;
    }
}
