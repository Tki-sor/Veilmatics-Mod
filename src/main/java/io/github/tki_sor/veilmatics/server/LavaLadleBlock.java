package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/// A cam on the metered feeder trips one whole, naturally filled cauldron.
/// No partial pot, shadow tank, source-block harvest, pipe inventory or free lava.
public final class LavaLadleBlock extends Block implements PowerProbeItem.LocalReadout, ProcessBuffer.Host {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final int BUCKET = 1_000;
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final VoxelShape BODY = Shapes.or(Block.box(0,0,0,16,2,16),
            Block.box(1,2,1,15,10,15), Block.box(2,10,2,14,14.75,14));

    public LavaLadleBlock(Properties props) {
        super(props);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    // Like the moon infuser, only the process semaphore is used; no inlet for water.
    @Override public int tankCapacity() { return 0; }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return BODY;
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) wake(server, pos);
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
                                              @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server) wake(server, pos);
    }

    void wake(ServerLevel level, BlockPos pos) {
        if (!level.getBlockTicks().hasScheduledTick(pos, this)) level.scheduleTick(pos, this, 3);
    }

    public enum Phase {
        EMPTY(ProcessBuffer.NO_STOCK, Role.MEDIUM), NO_POT(ProcessBuffer.NO_STOCK, Role.MEDIUM),
        RESERVED(ProcessBuffer.NO_STOCK, Role.MEDIUM), OVERLAP(ProcessBuffer.JAMMED, Role.PRODUCT),
        NO_CORE(ProcessBuffer.JAMMED, Role.PRODUCT), WATER(ProcessBuffer.JAMMED, Role.PRODUCT),
        FULL(ProcessBuffer.JAMMED, Role.PRODUCT), RANGE(ProcessBuffer.JAMMED, Role.PRODUCT),
        HOLD(ProcessBuffer.PAUSED, null), WAIT(ProcessBuffer.IDLE, null),
        READY(ProcessBuffer.IDLE, null), POUR(ProcessBuffer.RUNNING, null);

        final int mode;
        final @Nullable Role fault;
        Phase(int mode, @Nullable Role fault) { this.mode = mode; this.fault = fault; }

        private static final Phase[] PHASES = values();
        public static Phase read(int word) {
            return word > 0 && word <= PHASES.length ? PHASES[word-1] : WAIT;
        }

        public Component message() {
            return Component.translatable("status.veilmatics.lava_ladle." + name().toLowerCase(Locale.ROOT));
        }
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var drive = ProcessBuffer.get(level, pos, false);
        if (drive != null && drive.mode() == ProcessBuffer.RUNNING) {
            level.scheduleTick(pos, this, 14);
            return;
        }
        Phase result = inspect(level, pos, state, true);
        if (PowerCableBlock.loaded(level, pos) != state) return;
        ProcessBuffer.signal(level, pos, result.mode, 1+result.ordinal(), false, result.fault);
        // Empty, rewired and held sets wake on a neighbour change. A filled
        // cauldron alone rechecks the remote receivers on a slow cadence.
        switch (result) {
            case WAIT, FULL, RESERVED, NO_CORE, WATER, RANGE -> level.scheduleTick(pos, this, 40);
            case POUR -> level.scheduleTick(pos, this, 14);
            default -> {}
        }
    }

    private static Phase inspect(ServerLevel level, BlockPos pos, BlockState state, boolean work) {
        if (level.captureBlockSnapshots || !PowerCableBlock.activePosition(level,pos)
                || !level.isAreaLoaded(pos, 2) || PowerCableBlock.loaded(level,pos) != state)
            return Phase.WAIT;
        if (level.hasNeighborSignal(pos)) return Phase.HOLD;
        var ports = MachinePorts.resolve(level, pos, state);
        var inlet = ports.side(Role.MEDIUM);
        var outlet = ports.side(Role.PRODUCT);
        if (inlet == outlet) return Phase.OVERLAP;
        var pot = pos.relative(inlet);
        if (!PowerCableBlock.activePosition(level, pot)) return Phase.WAIT;
        var source = level.getBlockState(pot);
        if (source.is(Blocks.CAULDRON)) return Phase.EMPTY;
        if (!source.is(Blocks.LAVA_CAULDRON)) return Phase.NO_POT;
        if (!ComparatorOutput.canNotify(level,pot)) return Phase.WAIT;
        // Respect a working outdoor condenser, even if its media were
        // reassigned vertically or the cauldron and stream were reversed.
        for (var side : FluidPipeBlock.SIDES) {
            var p = pot.relative(side);
            if (!level.isInWorldBounds(p)) continue;
            if (!PowerCableBlock.activePosition(level, p)) return Phase.WAIT;
            var neighbor = level.getBlockState(p);
            if (!(neighbor.getBlock() instanceof RockCondenserBlock)) continue;
            var faces = MachinePorts.resolve(level, p, neighbor);
            if (faces.side(Role.MEDIUM) == side.getOpposite()) return Phase.RESERVED;
            if (faces.side(Role.WATER) == side.getOpposite()
                    && (RockCondenserBlock.sources(level, p, neighbor) & RockCondenserBlock.WATER_INSIDE) == 0)
                return Phase.RESERVED;
        }
        var line = FluidLine.fromLadle(level, pos.relative(outlet), outlet.getOpposite());
        if (line.exhausted()) return Phase.RANGE;
        if (line.machines() == 0) return Phase.NO_CORE;
        if (!line.hot()) return Phase.WATER;
        if (line.room() < BUCKET) return Phase.FULL;
        if (!work) return Phase.READY;
        return pour(level, pos, state, ports, pot, source, line);
    }

    /// Hide the filled pot from nested requests before publishing any liquid.
    /// A partial insert is rolled back by its parent transaction; neighbour and
    /// comparator notifications are issued only after both sides are final.
    private static Phase pour(ServerLevel level, BlockPos pos, BlockState state, MachinePorts ports,
                              BlockPos pot, BlockState source, FluidLine line) {
        var empty = Blocks.CAULDRON.defaultBlockState();
        if (PowerCableBlock.loaded(level, pot) != source || !level.setBlock(pot, empty, QUIET)) return Phase.WAIT;
        boolean booked = false;
        try {
            if (PowerCableBlock.loaded(level, pot) != empty || PowerCableBlock.loaded(level, pos) != state
                    || !MachinePorts.resolve(level, pos, state).equals(ports) || level.hasNeighborSignal(pos))
                return Phase.WAIT;
            try (var tx = Transaction.openRoot()) {
                if (line.supply(BUCKET, tx) != BUCKET) return Phase.FULL;
                tx.commit();
                booked = true;
            }
        } finally {
            if (!booked && PowerCableBlock.loaded(level, pot) == empty)
                level.setBlock(pot, source, QUIET);
        }
        if (PowerCableBlock.loaded(level, pot) == empty) {
            level.updateNeighborsAt(pot, Blocks.LAVA_CAULDRON);
            level.updateNeighbourForOutputSignal(pot, Blocks.CAULDRON);
            empty.updateNeighbourShapes(level, pot, Block.UPDATE_CLIENTS);
            level.gameEvent(null, GameEvent.FLUID_PICKUP, pot);
        }
        return Phase.POUR;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer worker && (player.isSecondaryUseActive() || !MachinePortsMenu.open(worker, pos)))
            worker.sendOverlayMessage(readStatus(worker.level(), pos, state));
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var drive = ProcessBuffer.get(level, pos, false);
        if (drive != null && drive.mode() == ProcessBuffer.RUNNING) return Phase.POUR.message();
        return inspect(level, pos, state, false).message();
    }
}
