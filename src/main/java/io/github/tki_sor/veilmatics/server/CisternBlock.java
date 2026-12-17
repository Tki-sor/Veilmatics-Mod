package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.simulation.CisternBalance.*;
import static io.github.tki_sor.veilmatics.simulation.EngineeringUnits.volume;

import io.github.tki_sor.veilmatics.simulation.TowerHead;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/// Sealed compartments share one service tank. The liquid belongs to the
/// compartment that holds it, never to the graph, controller or blueprint.
public final class CisternBlock extends Block implements ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    static final PlantShape BANK = new PlantShape(LIMIT, REACH,
            s -> s.getBlock() instanceof SurgeTankBlock,
            s -> s.getBlock() instanceof CisternBlock, (from, side, to) -> true);

    public CisternBlock(Properties properties) { super(properties); }
    @Override public int tankCapacity() { return CELL_MB; }

    private static void request(ServerLevel level, @Nullable BlockPos at, int delay) {
        if (at == null) return;
        var state = PowerCableBlock.loaded(level, at);
        if (state != null && state.getBlock() instanceof CisternBlock cell
                && !level.getBlockTicks().hasScheduledTick(at, cell))
            level.scheduleTick(at, cell, delay);
    }

    static void changed(ServerLevel level, BlockPos pos) {
        BANK.changed(level, pos);
        for (var side : FluidPipeBlock.SIDES) request(level, pos.relative(side), 1);
    }

    static void awake(ServerLevel level, @Nullable BlockPos at) {
        request(level, at, INTERVAL);
    }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) {
            BANK.changed(server, pos);
            request(server, pos, 1);
        }
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        changed(level, pos);
        if (ComparatorOutput.canNotify(level, pos)) ComparatorOutput.update(level, pos, this);
    }

    /// Only the lowest section drives the whole bank, and only after a change.
    /// The service tank remembers the bell to ring, never a stale fluid handler.
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var bank = BANK.read(level, pos);
        if (bank.status() == PlantShape.Status.UNLOADED) {
            request(level, pos, 80);
            return;
        }
        if (!bank.active() || bank.owner() == null) return;
        var first = bank.parts().getFirst();
        if (!first.equals(pos)) {
            request(level, first, 1);
            return;
        }
        var service = ProcessBuffer.get(level, bank.owner(), false);
        if (service == null) {
            request(level, pos, 40);
            return;
        }
        service.bankBell = first;
        if (SurgeTankBlock.paused(level, bank.owner())) return;
        var tower = service.column(level);
        int available = tower == null ? service.waterMb() : tower.volume();
        int capacity = tower == null ? TowerHead.BASE_MB : tower.capacity();
        int stroke = exchange(available, capacity, ProcessBuffer.valve(level, bank.owner()).floorMb());
        if (stroke == 0) return;
        var parts = bank.parts();
        for (var at : stroke > 0 ? parts : parts.reversed()) {
            var cell = ProcessBuffer.get(level, at, false);
            if (cell == null || !cell.getBlockState().is(this)) {
                request(level, pos, 40);
                return;
            }
            int dose = Math.clamp(stroke, -cell.waterMb(), CELL_MB - cell.waterMb());
            if (dose == 0) continue;
            service.exchange(cell, dose);
            awake(level, pos);
            return;
        }
    }

    /// The menu transmits a count and whole buckets, not a position list.
    static int reading(ServerLevel level, BlockPos pos) {
        var bank = BANK.read(level, pos);
        return bank.active() ? (bank.parts().size() << 9) | stored(level, bank) / 1_000 : 0;
    }

    static int stored(ServerLevel level, PlantShape.View bank) {
        int water = 0;
        for (var part : bank.parts()) water += ProcessBuffer.water(level, part);
        return water;
    }

    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level instanceof ServerLevel server ? SurgeTankBlock.comparator(ProcessBuffer.water(server, pos)) : 0;
    }
    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        if (!ProcessBuffer.bucket(stack)) return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        var view = BANK.read(server, pos);
        if (view.status() != PlantShape.Status.UNBOUND && (!view.active() || view.owner() == null
                || !(player instanceof ServerPlayer actor) || !MachinePorts.permitted(actor, server, view.owner()))) {
            if (player instanceof ServerPlayer operator) operator.sendOverlayMessage(readStatus(server, pos, state));
            return InteractionResult.FAIL;
        }
        return ProcessBuffer.interact(stack, state, level, pos, player, hand, hit.getDirection());
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server)
            actor.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }

    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        var view = BANK.read(level, pos);
        String held = volume(ProcessBuffer.water(level, pos));
        if (!view.active() || view.owner() == null) {
            String fault = switch (view.status()) {
                case CONFLICT -> "conflict";
                case UNLOADED -> "unloaded";
                case TOO_LARGE -> "size";
                default -> "alone";
            };
            return Component.translatable("status.veilmatics.cistern." + fault, held);
        }
        return Component.translatable("status.veilmatics.cistern.live", held,
                volume(stored(level, view)), volume(CELL_MB * view.parts().size()));
    }
}
