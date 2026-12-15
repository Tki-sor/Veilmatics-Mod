package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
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
public final class RockCondenserBlock extends Block implements PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final int INTERVAL = 80;
    private static final int STONES = 4;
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
        if (level instanceof ServerLevel server && !old.is(this)) server.scheduleTick(pos, this, INTERVAL);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        Phase phase = cycle(level, pos, state, Intent.RUN);
        if (phase == Phase.WORLD) return;
        /// 取电失败才错开一刻，避免反复撞上同线 40 刻工位留下的电源冷却。
        level.scheduleTick(pos, this, phase == Phase.POWER ? INTERVAL + 1 : INTERVAL,
                phase == Phase.READY ? TickPriority.LOW : TickPriority.NORMAL);
    }

    private enum Intent { RUN, PREVIEW, LOCAL }
    private enum Phase { WORLD, UNLOADED, PAUSED, MEDIA, CABLE, BARREL, FULL, POWER, READY, PLANNED }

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
        Direction front = state.getValue(FACING);
        var left = pos.relative(front.getCounterClockWise());
        var right = pos.relative(front.getClockWise());
        var rear = pos.relative(front.getOpposite());
        if (!PowerCableBlock.activePosition(level, left) || !PowerCableBlock.activePosition(level, right)
                || !PowerCableBlock.activePosition(level, rear) || !PowerCableBlock.activePosition(level, pos.relative(front)))
            return Phase.UNLOADED;
        var a = level.getBlockState(left);
        var b = level.getBlockState(right);
        if (!(a.is(Blocks.LAVA_CAULDRON) && flowingWater(b) || b.is(Blocks.LAVA_CAULDRON) && flowingWater(a)))
            return Phase.MEDIA;
        return level.getBlockState(rear).is(ContentRegistry.POWER_CABLE.get()) ? null : Phase.CABLE;
    }

    private static @Nullable BarrelBlockEntity barrel(ServerLevel level, BlockPos outlet) {
        BlockState port = level.getBlockState(outlet);
        if (!port.is(Blocks.BARREL)) return null;
        var inventory = MechanicalPressBlock.inventoryAtActivePort(level, outlet, port);
        return inventory instanceof BarrelBlockEntity box && box.getClass() == BarrelBlockEntity.class
                && box.getLevel() == level && box.getBlockPos().equals(outlet) ? box : null;
    }

    private static Phase cycle(ServerLevel level, BlockPos pos, BlockState state, Intent intent) {
        Phase fault = obstruction(level, pos, state);
        if (fault != null) return fault;
        var outlet = pos.relative(state.getValue(FACING));
        var box = barrel(level, outlet);
        if (box == null) return Phase.BARREL;
        var batch = new Batch(level);
        if (!batch.reserve(box, Items.COBBLESTONE, STONES)) return Phase.FULL;
        if (!ComparatorOutput.canNotify(level, outlet)) return Phase.UNLOADED;
        if (intent == Intent.LOCAL) return Phase.PLANNED;
        if (intent == Intent.PREVIEW) return PowerCableBlock.canDraw(level, pos) ? Phase.READY : Phase.POWER;

        /// 取电可能同步触发相邻设备，只复核本批预留的至多四槽。
        var before = batch.snapshot();
        if (!PowerCableBlock.draw(level, pos)) return Phase.POWER;
        fault = obstruction(level, pos, state);
        if (fault != null) return fault;
        if (barrel(level, outlet) != box) return Phase.BARREL;
        if (!ComparatorOutput.canNotify(level, outlet)) return Phase.UNLOADED;
        if (!batch.matches(before)) return Phase.FULL;
        batch.deliverSingleOutput();
        return Phase.READY;
    }

    private static Component report(ServerLevel level, BlockPos pos, BlockState state, Intent intent) {
        Phase phase = cycle(level, pos, state, intent);
        var message = Component.translatable(STATUS + phase.name().toLowerCase(Locale.ROOT));
        if (phase == Phase.PAUSED) StockSensorBlock.appendDirectSignal(level, pos, state.getValue(FACING), message);
        return message;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                           Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server) player.sendOverlayMessage(report(server, pos, state, Intent.PREVIEW));
        return InteractionResult.SUCCESS;
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        return report(level, pos, state, Intent.LOCAL);
    }
}
