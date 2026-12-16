package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.ticks.TickPriority;
import org.jspecify.annotations.Nullable;

/// 流水和熔岩锅隔机相对。每批耗电，不挖地形，也不置换两侧介质。
public final class RockCondenserBlock extends Block implements PowerProbeItem.LocalReadout, ProcessBuffer.Host {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final int INTERVAL = 80;
    public static final int STONES = 4;
    private static final String STATUS = "status.veilmatics.rock_condenser.";

    public RockCondenserBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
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
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) server.scheduleTick(pos, this, PowerWindow.TICKS);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        Phase phase = cycle(level, pos, state, Intent.RUN);
        if (phase == Phase.WORLD) return;
        indicate(level, pos, state, phase);
        int delay = switch (phase) {
            case PLANNED, READY, POWER -> PowerWindow.TICKS;
            default -> INTERVAL;
        };
        level.scheduleTick(pos, this, delay,
                phase == Phase.READY ? TickPriority.LOW : TickPriority.NORMAL);
    }

    /// Reuse the outcome already decided by the production tick. Probes and
    /// recipe previews never send a signal or ask for an extra inventory read.
    private static void indicate(ServerLevel level, BlockPos pos, BlockState state, Phase phase) {
        if (phase == Phase.READY || phase == Phase.UNLOADED) return;
        var unit = ProcessBuffer.get(level, pos, false);
        if (unit == null || unit.getBlockState() != state) return;
        switch (phase) {
            case MEDIA -> ProcessBuffer.signal(level, pos, ProcessBuffer.DRY, 0, false, Role.WATER);
            case HEAT -> ProcessBuffer.signal(level, pos, ProcessBuffer.NO_STOCK, 0, false, Role.MEDIUM);
            case CABLE, POWER -> ProcessBuffer.signal(level, pos, ProcessBuffer.UNPOWERED, 0, false, Role.POWER);
            case BARREL, FULL -> ProcessBuffer.signal(level, pos, ProcessBuffer.JAMMED, 0, false, Role.PRODUCT);
            case PAUSED -> ProcessBuffer.signal(level, pos, ProcessBuffer.PAUSED, 0, false);
            case PLANNED -> {
                // Clear a recovered fault, but never shorten a real output stroke
                // or imply a new delivery during the intermediate charging ticks.
                if (unit.mode() != ProcessBuffer.RUNNING && unit.mode() != ProcessBuffer.IDLE)
                    ProcessBuffer.signal(level, pos, ProcessBuffer.IDLE, 0, false);
            }
            default -> {}
        }
    }

    @Override public boolean hasCore() { return true; }

    public static final int WATER_INSIDE = 1, LAVA_INSIDE = 2, WATER_READY = 4, LAVA_READY = 8;
    public static int sources(ServerLevel level, BlockPos pos, BlockState state) {
        var ports = MachinePorts.resolve(level, pos, state);
        var wet = PowerCableBlock.loaded(level, pos.relative(ports.side(Role.WATER)));
        var hot = PowerCableBlock.loaded(level, pos.relative(ports.side(Role.MEDIUM)));
        // Legacy outdoor setups placed the pot and stream on either side.
        boolean invert = wet != null && wet.is(Blocks.LAVA_CAULDRON) && hot != null && flowingWater(hot);
        int mask = 0;
        if (invert || wet != null && flowingWater(wet)) mask |= WATER_READY;
        else {
            mask |= WATER_INSIDE;
            if (ProcessBuffer.water(level, pos) >= ProcessWater.QUENCH_MB) mask |= WATER_READY;
        }
        if (invert || hot != null && hot.is(Blocks.LAVA_CAULDRON)) mask |= LAVA_READY;
        else {
            mask |= LAVA_INSIDE;
            if (ProcessBuffer.lava(level, pos) >= ProcessWater.QUENCH_LAVA_MB) mask |= LAVA_READY;
        }
        return mask;
    }

    private enum Intent { RUN, PREVIEW, LOCAL }
    private enum Phase { WORLD, UNLOADED, PAUSED, MEDIA, HEAT, CABLE, BARREL, FULL, POWER, READY, PLANNED }

    private static boolean flowingWater(BlockState state) {
        if (!state.is(Blocks.WATER)) return false;
        var fluid = state.getFluidState();
        return fluid.getType() == Fluids.WATER && !fluid.isSource();
    }

    private static @Nullable Phase obstruction(ServerLevel level, BlockPos pos, BlockState state) {
        if (level.dimension() != Level.OVERWORLD) return Phase.WORLD;
        if (!PowerCableBlock.activePosition(level, pos) || PowerCableBlock.loaded(level, pos) != state
                || !level.isAreaLoaded(pos, 2)) return Phase.UNLOADED;
        if (level.hasNeighborSignal(pos)) return Phase.PAUSED;
        var ports = MachinePorts.resolve(level, pos, state);
        var rear = pos.relative(ports.side(Role.POWER));
        if (!PowerCableBlock.activePosition(level, rear)
                || !PowerCableBlock.activePosition(level, pos.relative(ports.side(Role.PRODUCT)))) return Phase.UNLOADED;
        int media = sources(level, pos, state);
        if ((media & WATER_READY) == 0) return Phase.MEDIA;
        if ((media & LAVA_READY) == 0) return Phase.HEAT;
        return level.getBlockState(rear).is(ContentRegistry.POWER_CABLE.get()) ? null : Phase.CABLE;
    }

    private static @Nullable BarrelBlockEntity barrel(ServerLevel level, BlockPos outlet) {
        BlockState port = level.getBlockState(outlet);
        if (!WorksCrateBlock.accepts(port)) return null;
        var inventory = MechanicalPressBlock.inventoryAtActivePort(level, outlet, port);
        return inventory instanceof BarrelBlockEntity box && box.getClass() == BarrelBlockEntity.class
                && box.getLevel() == level && box.getBlockPos().equals(outlet) ? box : null;
    }

    private static Phase cycle(ServerLevel level, BlockPos pos, BlockState state, Intent intent) {
        Phase fault = obstruction(level, pos, state);
        if (fault != null) return fault;
        var outlet = pos.relative(MachinePorts.resolve(level, pos, state).side(Role.PRODUCT));
        var box = barrel(level, outlet);
        if (box == null) return Phase.BARREL;
        var batch = new Batch(level);
        if (!batch.reserve(box, Items.COBBLESTONE, STONES)) return Phase.FULL;
        if (!ComparatorOutput.canNotify(level, outlet)) return Phase.UNLOADED;
        if (intent == Intent.LOCAL) return Phase.PLANNED;
        if (intent == Intent.PREVIEW) return GridWork.available(level, pos, state, Electrical.STORAGE_STEP_J, INTERVAL) ? Phase.READY : Phase.POWER;

        /// 取电可能同步触发相邻设备，只复核本批预留的至多四槽。
        var before = batch.snapshot();
        var work = GridWork.advance(level, pos, state, Electrical.STORAGE_STEP_J, INTERVAL);
        if (work != GridWork.READY) return work == GridWork.LIMITED ? Phase.POWER : Phase.PLANNED;
        fault = obstruction(level, pos, state);
        if (fault != null) return fault;
        if (barrel(level, outlet) != box) return Phase.BARREL;
        if (!ComparatorOutput.canNotify(level, outlet)) return Phase.UNLOADED;
        if (!batch.matches(before)) return Phase.FULL;
        boolean draw = (sources(level, pos, state) & WATER_INSIDE) != 0;
        try (var debit = draw ? ProcessBuffer.reserveWater(level, pos, ProcessWater.QUENCH_MB) : null) {
            if (draw && debit == null) return Phase.MEDIA;
            batch.deliverSingleOutput();
            if (debit != null) debit.commit();
            GridWork.spend(level, pos, state, Electrical.STORAGE_STEP_J);
        }
        // A single proof stroke, after the four stones actually cleared the die.
        ProcessBuffer.signal(level, pos, ProcessBuffer.RUNNING, STONES, false);
        return Phase.READY;
    }

    private static Component report(ServerLevel level, BlockPos pos, BlockState state, Intent intent) {
        Phase phase = cycle(level, pos, state, intent);
        // Preserve the combined water/lava instructions on the full probe.
        if (phase == Phase.HEAT) phase = Phase.MEDIA;
        var message = Component.translatable(STATUS + phase.name().toLowerCase(Locale.ROOT));
        if (phase == Phase.PAUSED) StockSensorBlock.appendDirectSignal(level, pos, state.getValue(FACING), message);
        return message;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                           Player player, InteractionHand hand, BlockHitResult hit) {
        if ((ProcessBuffer.bucket(stack) || stack.is(Items.LAVA_BUCKET)))
            return ProcessBuffer.interact(stack, state, level, pos, player, hand, hit.getDirection());
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.isSecondaryUseActive() && player instanceof net.minecraft.server.level.ServerPlayer actor &&
                MachinePortsMenu.open(actor, pos)) return InteractionResult.SUCCESS;
        if (level instanceof ServerLevel server) player.sendOverlayMessage(report(server, pos, state, Intent.PREVIEW));
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return report(level, pos, state, Intent.LOCAL);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
    }
}
