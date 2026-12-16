package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.MechanicalPressBlock.SlotChange;
import io.github.tki_sor.veilmatics.server.PowerCableBlock.Finding;
import io.github.tki_sor.veilmatics.server.PowerCableBlock.Link;
import io.github.tki_sor.veilmatics.server.PowerCableBlock.Reading;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.FlywheelRule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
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

/// A clutch, not a source on the wire graph. The motor asks for a start
/// only after its press or lift has reserved real work and a free destination.
public final class FlywheelStarterBlock extends Block
        implements PowerInlet, EnergyBuffer.Host, PowerProbeItem.LocalReadout {
    private static final String STATUS = "status.veilmatics.flywheel_starter.";
    private static final java.util.Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(Shapes.or(
            box(1, 0, 1, 15, 3, 15), box(2, 3, 2, 14, 9, 14),
            box(4, 4, 0, 12, 10, 2), box(5, 5, 14, 11, 10, 16),
            box(1, 9, 1, 15, 13, 15), box(6, 13, 6, 10, 14, 10)));
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty STAGE = IntegerProperty.create("stage", 0, FlywheelRule.READY);
    private static final Reading WINDING = new Reading(null, null, 0, Finding.WINDING);
    private static final Reading LOCKED = new Reading(null, null, 0, Finding.STARTER_LOCKED);
    private static final Reading WAIT = new Reading(null, null, 0, Finding.STARTER_WAIT);

    public FlywheelStarterBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(STAGE, 0));
    }

    public static final class Spindle extends EnergyBuffer {
        private FlywheelRule.@Nullable Spin animation;

        Spindle(BlockPos pos, BlockState state) {
            super(pos, state);
        }

        @Override public void setBlockState(BlockState state) {
            var before = getBlockState();
            super.setBlockState(state);
            if (level == null || !level.isClientSide() || before == state || before.getBlock() != state.getBlock()
                    || !(state.getBlock() instanceof FlywheelStarterBlock)) return;
            // Record the real transition even when the starter is off camera.
            // The first sight of a saved, charged wheel must not wind it up.
            long now = level.getGameTime();
            turns(now, 0, before.getValue(STAGE));
            turns(now, 0, state.getValue(STAGE));
        }

        public boolean winding(long now) {
            return animation != null && animation.winding(now);
        }

        public float turns(long now, float partial, int step) {
            if (animation == null) animation = new FlywheelRule.Spin();
            return animation.angle(now, partial, step);
        }
    }

    @Override
    public Spindle newBlockEntity(BlockPos pos, BlockState state) {
        return new Spindle(pos, state);
    }

    @Override
    public boolean acceptsPower(BlockState state, Direction face) {
        return face == state.getValue(FACING).getOpposite();
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, STAGE);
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
        return FlywheelRule.signal(state.getValue(STAGE));
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return signal(state);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (state.getValue(STAGE) > 0) ComparatorOutput.update(level, pos, this);
    }

    private static boolean setEnergy(ServerLevel level, BlockPos pos, BlockState state, int joules) {
        if (!EnergyBuffer.storeJ(level, pos, state, joules)) return false;
        int step = FlywheelRule.detent(joules);
        if (step != state.getValue(STAGE)) {
            level.setBlock(pos, state.setValue(STAGE, step), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
            ComparatorOutput.update(level, pos, state.getBlock());
        }
        return true;
    }

    /// The normal power dispatch owns the intake, including shared-cell
    /// inventory exclusions and the nearest governor's rolling current cap.
    /// The starter-to-motor edge is a separate one-shot 4 kJ delivery.
    static Reading engage(ServerLevel level, BlockPos pos, BlockState state, Link motor, boolean commit,
                          BlockPos inventoryOwner, @Nullable SlotChange plate) {
        if (!level.isAreaLoaded(pos, 2) || level.hasNeighborSignal(pos)) return LOCKED;
        int held = EnergyBuffer.storedJ(level, pos, state);
        if (!PowerCircuit.idle(level, pos)) return WINDING;
        if (held < FlywheelRule.CAPACITY_J) {
            if (!commit) return WAIT;
            int received = PowerCableBlock.windUp(level, pos, state, FlywheelRule.request(held),
                    FlywheelRule.INPUT_J, inventoryOwner, plate);
            return received > 0 && setEnergy(level, pos, state, held + received) ? WINDING : WAIT;
        }
        if (commit) {
            if (!setEnergy(level, pos, state, 0)) return WAIT;
            int start = FlywheelRule.START_J;
            PowerCircuit.of(level, true).record(motor.pos(), level.getGameTime(), motor.pos().asLong(),
                    start, start, start, 0);
            GridObservers.paid(level, pos, motor, start);
        }
        return new Reading(state, pos, 0, Finding.READY);
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        if (!level.isAreaLoaded(pos, 2)) return Component.translatable("status.veilmatics.power_probe.unloaded");
        int energy = EnergyBuffer.storedJ(level, pos, state);
        int watts = PowerCircuit.actualW(level, pos);
        var face = state.getValue(FACING);
        var front = level.getBlockState(pos.relative(face));
        String status;
        if (level.hasNeighborSignal(pos)) status = "paused";
        else if (!(front.getBlock() instanceof ElectricMotorBlock) || front.getValue(ElectricMotorBlock.FACING) != face)
            status = "align";
        else if (energy >= FlywheelRule.CAPACITY_J) status = "ready";
        else if (watts > 0) status = "winding";
        else if (PowerCircuit.requestedW(level, pos) > 0) status = "no_power";
        else status = "idle";
        return Component.translatable(STATUS + "summary", Component.translatable(STATUS + status),
                EngineeringUnits.energy(energy), EngineeringUnits.power(watts));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server && server.mayInteract(player, pos))
            player.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }
}
