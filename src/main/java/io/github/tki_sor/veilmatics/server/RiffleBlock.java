package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.ElectricWorkshopBlock.Batch;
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
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;

import static io.github.tki_sor.veilmatics.server.PoweredMineBlock.SORTING_ROUTE;
import static io.github.tki_sor.veilmatics.server.MachinePorts.Role.*;
import static io.github.tki_sor.veilmatics.server.ProcessBuffer.*;

/// A surface riffle accepts actual raw material. No lode is indexed or depleted
/// here. The deep mine and this table share the same split and routing rule.
public final class RiffleBlock extends Block implements PowerInlet, ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final int WORK_J = 2000, WASH_MB = 250, CYCLE = 40;
    public static final int IRON = 1, COPPER = 2, PAID = 4, WHITE = 8;
    private static final String KEY = "status.veilmatics.riffle_table.";
    private static final VoxelShape BED = Block.box(0, 0, 0, 16, 13, 16);

    public RiffleBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH)
                .setValue(SORTING_ROUTE, PoweredMineBlock.SortingRoute.DEFAULT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SORTING_ROUTE);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return BED;
    }

    @Override
    public boolean acceptsPower(BlockState state, Direction face) {
        return face == Direction.DOWN;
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
        var tank = ProcessBuffer.get(level, pos, true);
        if (tank != null && tank.getBlockState() == state && level.isAreaLoaded(pos, 1)) {
            var ports = MachinePorts.resolve(level, pos, state);
            if (tank.hatch != null) tank.hatch.flush(level);
            if (ports.holds(level, pos, state)) {
                tank.checkingOutputs = true;
                tank.refused = null;
                try {
                    stroke(level, pos, state, tank, ports);
                } finally {
                    tank.checkingOutputs = false;
                }
            }
        }
        if (PowerCableBlock.loaded(level, pos) != null && level.getBlockState(pos).is(this))
            level.scheduleTick(pos, this, PowerWindow.TICKS);
    }

    private static void stroke(ServerLevel level, BlockPos pos, BlockState state, ProcessBuffer tank, MachinePorts ports) {
        if (level.hasNeighborSignal(pos)) {
            report(level, pos, ports, PAUSED, 0, 0, null);
            return;
        }
        var input = pos.relative(ports.side(FEED));
        var source = WorkshopHatch.input(level, pos, FEED, input);
        Item material = raw(source);
        if (material == null || source == null) {
            report(level, pos, ports, NO_STOCK, 0, 0, FEED);
            return;
        }
        boolean iron = material == Items.RAW_IRON;
        var split = PoweredMineBlock.SortedOutput.of(state.getValue(SORTING_ROUTE),
                iron ? DeepLodes.Material.IRON : DeepLodes.Material.COPPER, 1);
        int recipe = (iron ? IRON : COPPER) | (split.frontItem() == Items.IRON_NUGGET ? WHITE : 0);
        if (tank.waterMb() < WASH_MB) {
            report(level, pos, ports, DRY, recipe, 0, WATER);
            return;
        }

        // Do not start a paid stroke against a full outlet. Both products may
        // share a double chest: reserve them together, never as separate writes.
        var main = pos.relative(ports.side(PRODUCT));
        var tail = pos.relative(ports.side(BYPRODUCT));
        if (!ComparatorOutput.canNotify(level, main) || !ComparatorOutput.canNotify(level, tail)
                || !ComparatorOutput.canNotify(level, input)) return;
        var plan = new Batch(level);
        if (!plan.reserve(source, material, -1)) return;
        if (!plan.publish(pos, PRODUCT, main, split.frontItem(), split.frontCount())) {
            report(level, pos, ports, JAMMED, recipe, 0, PRODUCT);
            return;
        }
        if (!plan.publish(pos, BYPRODUCT, tail, split.topItem(), split.topCount())) {
            report(level, pos, ports, JAMMED, recipe, 0, BYPRODUCT);
            return;
        }

        int before = tank.joules();
        var stage = GridWork.advance(level, pos, state, WORK_J, CYCLE);
        if (!ports.holds(level, pos, state) || tank.isRemoved()) return;
        if (stage != GridWork.READY) {
            boolean working = tank.joules() > before;
            if (working) WorkshopMeter.observe(tank, level.getGameTime(), split.frontItem(), 0, true);
            report(level, pos, ports, working ? RUNNING : UNPOWERED, recipe, progress(tank), working ? null : POWER);
            return;
        }

        // The draw can synchronously update a redstone neighbour. Reacquire
        // every participant before releasing ore, water and both sets of fines.
        if (level.hasNeighborSignal(pos)) return;
        try (var water = ProcessBuffer.reserveWater(level, pos, WASH_MB)) {
            if (water == null) return;
            var current = WorkshopHatch.input(level, pos, FEED, input);
            var live = new Batch(level);
            if (current == null || !live.reserve(current, material, -1)
                    || !live.publish(pos, PRODUCT, main, split.frontItem(), split.frontCount())
                    || !live.publish(pos, BYPRODUCT, tail, split.topItem(), split.topCount())
                    || !ports.holds(level, pos, state) || tank.isRemoved() || tank.joules() < WORK_J) return;
            GridWork.spend(level, pos, state, WORK_J);
            live.release();
            water.commit();
        }
        if (tank.isRemoved() || !ports.holds(level, pos, state)) return;
        WorkshopMeter.observe(tank, level.getGameTime(), split.frontItem(), split.frontCount(), true);
        report(level, pos, ports, RUNNING, recipe | PAID, 100, null);
    }

    private static int progress(ProcessBuffer tank) {
        return Math.min(WORK_J, tank.joules()) * 100 / WORK_J;
    }

    private static @Nullable Item raw(@Nullable Container source) {
        if (source != null) for (int slot = 0; slot < source.getContainerSize(); ++slot) {
            var stack = source.getItem(slot);
            if ((stack.is(Items.RAW_IRON) || stack.is(Items.RAW_COPPER))
                    && ItemStack.isSameItemSameComponents(stack, stack.getItem().getDefaultInstance()))
                return stack.getItem();
        }
        return null;
    }

    private static void report(ServerLevel level, BlockPos pos, MachinePorts ports, int mode,
                               int recipe, int progress, @Nullable Role fault) {
        ProcessBuffer.signal(level, pos, mode, recipe, false, CellEnvelope.outlets(ports, fault == BYPRODUCT), progress, fault);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                           Player player, InteractionHand hand, BlockHitResult hit) {
        if (ProcessBuffer.bucket(stack))
            return ProcessBuffer.interact(stack, state, level, pos, player, hand, hit.getDirection());
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(player instanceof ServerPlayer actor) || !(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!player.isSecondaryUseActive()) {
            MachinePortsMenu.open(actor, pos);
            return InteractionResult.SUCCESS;
        }
        if (!MachinePorts.permitted(actor, server, pos) || level.getBlockState(pos) != state) return InteractionResult.FAIL;
        var next = state.cycle(SORTING_ROUTE);
        if (!level.setBlock(pos, next, UPDATE_ALL)) return InteractionResult.FAIL;
        player.sendOverlayMessage(route(next));
        return InteractionResult.SUCCESS;
    }

    private static Component route(BlockState state) {
        return Component.translatable(KEY + state.getValue(SORTING_ROUTE).getSerializedName());
    }

    @Override
    public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var tank = ProcessBuffer.get(level, pos, false);
        return Component.translatable(KEY + "read", route(state), tank == null ? 0 : tank.waterMb(),
                tank == null ? 0 : progress(tank));
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
    }
}
