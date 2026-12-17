package io.github.tki_sor.veilmatics.server;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.FirstOut;
import io.github.tki_sor.veilmatics.simulation.press.PressRule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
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
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.ExperimentalRedstoneUtils;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A side-reading mechanical semaphore. It can sit directly against the machine or at
/// the far end of a straight standoff. No block entity, per-frame query or inventory scan.
public final class LineSemaphoreBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final EnumProperty<Flag> FLAG = EnumProperty.create("flag", Flag.class);
    public static final EnumProperty<Watch> WATCH = EnumProperty.create("watch", Watch.class);
    private static final String STATUS = "status.veilmatics.line_semaphore.";
    private static final int STANDS = 4;
    private static final VoxelShape FRAME = Shapes.or(box(3, 0, 3, 13, 5, 13),
            box(5, 5, 5, 11, 11, 11), box(2, 11, 2, 14, 15.5, 14));
    private static final Map<Direction, VoxelShape> OUTLINES = new EnumMap<>(Direction.class);
    static {
        Shapes.rotateAll(box(6, 6, 0, 10, 10, 5)).forEach(
                (side, socket) -> OUTLINES.put(side, Shapes.or(FRAME, socket)));
    }

    public enum Flag implements StringRepresentable {
        DARK(0), IDLE(1), RUN(2), BILLET(3), PLATE(4), STOP(5),
        SHORT(7), DRY(FirstOut.DRY), HOT_CORE(9), RESERVE(10), DRIVE(FirstOut.DRIVE),
        QUEUE(12), JAM(FirstOut.JAM), TAIL(15);

        private final int signal;
        Flag(int signal) { this.signal = signal; }

        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
        public Component label() { return Component.translatable(STATUS + getSerializedName()); }
        public int signal() { return signal; }
        public boolean alarm() { return signal >= 7; }
    }

    public enum Watch implements StringRepresentable {
        QUIET, FAULT, STOCK, FLUID, POWER, OUTPUT, WORK, PICKUP;
        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }

        public boolean accepts(Flag flag) {
            return switch (this) {
                case QUIET -> false;
                case FAULT -> flag.alarm();
                case STOCK -> flag == Flag.SHORT;
                case FLUID -> flag == Flag.DRY || flag == Flag.HOT_CORE || flag == Flag.RESERVE;
                case POWER -> flag == Flag.DRIVE;
                case OUTPUT -> flag == Flag.JAM || flag == Flag.TAIL || flag == Flag.QUEUE;
                case WORK -> flag == Flag.RUN;
                case PICKUP -> flag == Flag.PLATE;
            };
        }
    }

    public LineSemaphoreBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.DOWN)
                .setValue(FLAG, Flag.DARK).setValue(WATCH, Watch.QUIET));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, FLAG, WATCH);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return OUTLINES.get(state.getValue(FACING));
    }

    public static int light(BlockState state) {
        var flag = state.getValue(FLAG);
        return flag.alarm() ? 7 : flag == Flag.DARK ? 0 : 3;
    }

    public static boolean accepts(BlockState state) {
        var block = state.getBlock();
        return block instanceof PipeStandBlock || block instanceof ProcessBuffer.Host
                || block instanceof HydraulicDrive.Host || block instanceof MechanicalPressBlock
                || block instanceof TransportBlock;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moved) {
        if (level instanceof ServerLevel server && (!previous.is(this)
                || previous.getValue(FACING) != state.getValue(FACING))) {
            server.scheduleTick(pos, this, 1);
            if (previous.is(this) && lit(previous)) ring(server, pos, previous.getValue(FACING));
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var current = read(level, pos, state.getValue(FACING));
        level.scheduleTick(pos, this, current == Flag.DARK ? 20 : 4);
        if (current != state.getValue(FLAG)) set(level, pos, state, state.setValue(FLAG, current));
    }

    private void set(ServerLevel level, BlockPos pos, BlockState previous, BlockState next) {
        if (previous == next || !level.setBlock(pos, next, UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE)) return;
        if (lit(previous) != lit(next)) ring(level, pos, next.getValue(FACING));
        if (previous.getValue(FLAG) != next.getValue(FLAG)) ComparatorOutput.updateTransport(level, pos, this);
    }

    /// Stop at a bend, an unloaded chunk, a pipe saddle or the first piece of equipment.
    /// A second signal is not a valid source, so two adjacent posts cannot hold one another open.
    private static Flag read(ServerLevel level, BlockPos pos, Direction contact) {
        for (int run = 0; run <= STANDS; run++) {
            pos = pos.relative(contact);
            var device = PowerCableBlock.loaded(level, pos);
            if (device == null || !PowerCableBlock.activePosition(level, pos)) return Flag.DARK;
            if (device.getBlock() instanceof PipeStandBlock) {
                var facing = device.getValue(PipeStandBlock.FACING);
                if (facing.getAxis() != contact.getAxis()
                        || device.getValue(PipeStandBlock.SEAT) != PipeStandBlock.Seat.NONE) return Flag.DARK;
                var mount = pos.relative(facing);
                var rack = PowerCableBlock.loaded(level,mount);
                if (rack != null && Conduits.is(rack) && LoomBrace.grips(level,mount,rack,facing.getOpposite()))
                    return Flag.DARK;
                continue;
            }
            if (device.getBlock() instanceof MechanicalPressBlock) {
                // A parked billet says nothing about drive availability; don't fabricate a jam.
                return switch (device.getValue(MechanicalPressBlock.PROGRESS)) {
                    case PressRule.EMPTY -> Flag.IDLE;
                    case PressRule.READY -> Flag.PLATE;
                    default -> Flag.BILLET;
                };
            }
            var unit = TransportBlockEntity.present(level, pos);
            if (unit == null || unit.getBlockState() != device) return Flag.DARK;
            if (unit instanceof HydraulicDrive pump && device.getBlock() instanceof HydraulicDrive.Host)
                return report(pump.mode(), null);
            if (unit instanceof TransportBlockEntity belt) {
                long now = level.getGameTime();
                if (belt.waitingForOutput(now) && now - belt.receivedAt() >= 20L + belt.travelTicks()) {
                    if (device.is(ContentRegistry.CHUTE.get())) {
                        if (!level.isAreaLoaded(pos, 1)) return Flag.DARK;
                        if (level.hasNeighborSignal(pos)) return Flag.STOP;
                    }
                    return Flag.QUEUE;
                }
                // Fast belts alternate between occupied and vacant. Don't flicker for each parcel.
                return Flag.IDLE;
            }
            if (!(unit instanceof ProcessBuffer buffer)) return Flag.DARK;
            if (device.getBlock() instanceof SurgeTankBlock) {
                if (!level.isAreaLoaded(pos, 1)) return Flag.DARK;
                if (SurgeTankBlock.paused(level, pos)) return Flag.STOP;
                if (buffer.waterMb() == 0) return Flag.DRY;
                if (buffer.waterMb() <= 1000 * buffer.floorBuckets()) return Flag.RESERVE;
                return Flag.IDLE;
            }
            if (device.getBlock() instanceof RockCondenserBlock) {
                if (!level.isAreaLoaded(pos, 2)) return Flag.DARK;
                if (level.hasNeighborSignal(pos)) return Flag.STOP;
                int feed = RockCondenserBlock.sources(level, pos, device);
                if ((feed & RockCondenserBlock.WATER_READY) == 0) return Flag.DRY;
                if ((feed & RockCondenserBlock.LAVA_READY) == 0) return Flag.HOT_CORE;
                return Flag.IDLE;
            }
            return report(buffer.mode(), buffer.faultPort());
        }
        return Flag.DARK;
    }

    public static Flag report(int mode, MachinePorts.@Nullable Role fault) {
        return switch (mode) {
            case ProcessBuffer.RUNNING -> Flag.RUN;
            case ProcessBuffer.NO_STOCK -> Flag.SHORT;
            case ProcessBuffer.DRY -> Flag.DRY;
            case ProcessBuffer.UNPOWERED -> Flag.DRIVE;
            case ProcessBuffer.JAMMED -> fault == MachinePorts.Role.BYPRODUCT ? Flag.TAIL : Flag.JAM;
            case ProcessBuffer.PAUSED -> Flag.STOP;
            default -> Flag.IDLE;
        };
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer actor) {
            if (!MachinePorts.permitted(actor, server, pos) || !PowerCableBlock.activePosition(server, pos)
                    || PowerCableBlock.loaded(server, pos) != state) return InteractionResult.FAIL;
            var next = actor.isSecondaryUseActive() ? state.setValue(WATCH, Watch.QUIET) : state.cycle(WATCH);
            set(server, pos, state, next);
            actor.sendOverlayMessage(readStatus(server, pos, next));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var gate = state.getValue(WATCH);
        return Component.translatable(STATUS + (lit(state) ? "powered" : "read"), state.getValue(FLAG).label(),
                Component.translatable(STATUS + "watch." + gate.getSerializedName()));
    }

    private static boolean lit(BlockState state) { return state.getValue(WATCH).accepts(state.getValue(FLAG)); }
    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
        return state.getValue(FLAG).signal;
    }

    @Override protected boolean isSignalSource(BlockState state) { return true; }
    @Override protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos pos,
                                                            @Nullable Direction direction) {
        return direction == state.getValue(FACING);
    }
    @Override protected int ownSignal(BlockState state, BlockGetter level, BlockPos pos) {
        return lit(state) ? 15 : 0;
    }
    @Override protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return direction == state.getValue(FACING) ? ownSignal(state, level, pos) : 0;
    }
    @Override protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return getSignal(state, level, pos, direction);
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        if (lit(state)) ring(level, pos, state.getValue(FACING));
        ComparatorOutput.updateTransport(level, pos, this);
    }

    private void ring(ServerLevel level, BlockPos pos, Direction contact) {
        var toward = contact.getOpposite();
        var rear = pos.relative(toward);
        if (!level.isLoaded(rear)) return;
        var orientation = ExperimentalRedstoneUtils.initialOrientation(level, toward, null);
        level.neighborChanged(rear, this, orientation);
        if (level.isAreaLoaded(rear, 1)) level.updateNeighborsAtExceptFromFacing(rear, this, contact, orientation);
    }
}
