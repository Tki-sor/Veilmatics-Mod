package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.simulation.TowerHead.*;

import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/// A physically distinct, closed course of a water tower. Removing a course
/// leaves the upper glass sealed; it does NOT award the remaining water twice.
/// Connections, redstone and hot coolant stay on the old service tank.
public final class RiserGlassBlock extends Block implements ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    private static final VoxelShape SHAPE = Shapes.or(
            box(1, 0, 1, 15, 2.2, 15), box(1.8, 2, 1.8, 14.2, 14, 14.2), box(1, 13.8, 1, 15, 16, 15));

    public RiserGlassBlock(Properties properties) { super(properties); }
    @Override public int tankCapacity() { return COURSE_MB; }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    private static boolean section(@Nullable BlockState state) {
        return state != null && state.getBlock() instanceof RiserGlassBlock;
    }
    /// All the positions have the same horizontal chunk coordinate as the start.
    private static @Nullable BlockPos footing(Level level, BlockPos at) {
        for (int row = 1; row <= COURSES; row++) {
            var next = at.below(row);
            if (level.isOutsideBuildHeight(next)) return null;
            var state = level.getBlockState(next);
            if (state.getBlock() instanceof SurgeTankBlock) return next;
            if (!section(state)) break;
        }
        return null;
    }
    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        var level = context.getLevel();
        var at = context.getClickedPos();
        return level.hasChunkAt(at) && footing(level, at) != null ? defaultBlockState() : null;
    }

    static @Nullable ProcessBuffer base(ServerLevel level, BlockPos at) {
        if (!PowerCableBlock.activePosition(level, at)) return null;
        var pos = footing(level, at);
        return pos == null ? null : ProcessBuffer.get(level, pos, false);
    }
    static boolean over(ServerLevel level, BlockPos base) {
        return section(PowerCableBlock.loaded(level, base.above()));
    }

    /// Bind and settle on a block event. A standing tower has no per-tick
    /// entity callbacks. A detached course can be drained manually.
    static void settleSoon(ServerLevel level, BlockPos at) {
        var state = PowerCableBlock.loaded(level, at);
        if (section(state) && !level.getBlockTicks().hasScheduledTick(at, state.getBlock()))
            level.scheduleTick(at, state.getBlock(), 1);
    }
    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !section(old)) settleSoon(server, pos);
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        var tank = base(level, pos);
        if (tank != null) tank.columnChanged(level);
        if (ComparatorOutput.canNotify(level, pos)) ComparatorOutput.update(level, pos, this);
    }
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var tank = base(level, pos);
        if (tank != null) tank.columnChanged(level);
    }
    static int analog(int volume) {
        return volume == 0 ? 0 : 1 + 14 * volume / COURSE_MB;
    }
    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level instanceof ServerLevel server ? analog(ProcessBuffer.water(server, pos)) : 0;
    }
    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        if (!ProcessBuffer.bucket(stack)) return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer actor) || !MachinePorts.permitted(actor, server, pos)) return InteractionResult.FAIL;
        var tank = base(server, pos);
        if (tank != null) {
            if (MachinePorts.permitted(actor, server, tank.getBlockPos()))
                return ProcessBuffer.interact(stack, tank.getBlockState(), level, tank.getBlockPos(), player, hand, hit.getDirection());
            actor.sendOverlayMessage(Component.translatable("status.veilmatics.riser.base"));
        } else if (stack.is(Items.BUCKET)) {
            return ProcessBuffer.interact(stack, state, level, pos, player, hand, hit.getDirection());
        } else actor.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server) {
            var tank = base(server, pos);
            if (actor.isSecondaryUseActive() || tank == null || !MachinePorts.permitted(actor, server, tank.getBlockPos())
                    || !MachinePortsMenu.open(actor, tank.getBlockPos()))
                actor.sendOverlayMessage(readStatus(server, pos, state));
        }
        return InteractionResult.SUCCESS;
    }
    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var tank = base(level, pos);
        String local = EngineeringUnits.volume(ProcessBuffer.water(level, pos));
        if (tank == null) return Component.translatable("status.veilmatics.riser.off", local);
        var stack = tank.column(level);
        int total = tank.waterMb() + (stack == null ? 0 : stack.overhead());
        return Component.translatable("status.veilmatics.riser.live", pos.getY() - tank.getBlockPos().getY(),
                local, EngineeringUnits.volume(total), EngineeringUnits.volume(capacity(stack == null ? 0 : stack.rows())),
                SurgeTankBlock.paused(level, tank.getBlockPos()) ? Component.translatable("status.veilmatics.surge.held")
                        : EngineeringUnits.flow(rate(total)));
    }
}
