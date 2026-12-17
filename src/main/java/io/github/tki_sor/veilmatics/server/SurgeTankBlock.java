package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.simulation.TowerHead;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.redstone.Orientation;
import org.jspecify.annotations.Nullable;

/// A live surge vessel. It fills last, bridges a falling line, and doubles as a vented condenser jacket.
public final class SurgeTankBlock extends Block implements ProcessBuffer.Host, PowerProbeItem.LocalReadout {
    public SurgeTankBlock(Properties properties) { super(properties); }
    @Override public int tankCapacity() { return ProcessWater.RESERVE_MB; }

    static boolean paused(ServerLevel level, BlockPos pos) {
        return !level.isAreaLoaded(pos, 1) || level.hasNeighborSignal(pos);
    }
    void wake(ServerLevel level, BlockPos pos) {
        if (level.getBlockTicks().hasScheduledTick(pos, this)) return;
        var buffer = ProcessBuffer.get(level, pos, false);
        // Empty placement, port reassignment and reserve edits must not pre-arm
        // a 20-tick deadline before a newly filled tower can choose its first stroke.
        if (buffer == null || buffer.waterMb() == 0 && !buffer.thermal()) return;
        int period = RiserGlassBlock.over(level, pos)
                ? TowerHead.period(buffer.stock(level)) : ProcessWater.EMERGENCY_TICKS;
        level.scheduleTick(pos, this, period);
    }
    static int comparator(int amount) {
        return amount == 0 ? 0 : 1 + 14 * amount / ProcessWater.RESERVE_MB;
    }
    void changed(ServerLevel level, BlockPos pos, int before, int after) {
        if (comparator(before) != comparator(after) && ComparatorOutput.canNotify(level, pos))
            ComparatorOutput.update(level, pos, this);
    }
    @Override protected boolean hasAnalogOutputSignal(BlockState state) { return true; }
    @Override protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction side) {
        return level instanceof ServerLevel server ? comparator(ProcessBuffer.water(server, pos)) : 0;
    }
    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && !old.is(this)) CisternBlock.changed(server, pos);
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean moved) {
        MachinePorts.removed(level, pos);
        CisternBlock.changed(level, pos);
        if (ComparatorOutput.canNotify(level, pos)) ComparatorOutput.update(level, pos, this);
    }
    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
                                              @Nullable Orientation orientation, boolean moved) {
        if (!(level instanceof ServerLevel server)) return;
        var buffer = ProcessBuffer.get(server, pos, false);
        if (buffer == null) return;
        CisternBlock.awake(server, buffer.bankBell);
        buffer.updateDischarge(server, true);
        if (buffer.thermal()) buffer.jacket(server);
        if (buffer.waterMb() > 0) wake(server, pos);
    }
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var buffer = ProcessBuffer.get(level, pos, false);
        if (buffer == null) return;
        buffer.settleGlass(level);
        if (buffer.waterMb() > 0) buffer.updateDischarge(level, true);
        if (buffer.thermal() && buffer.jacket(level).heatJ() > 0) {
            buffer.armCurtains(level);
            wake(level, pos);
        }
        int budget = ProcessBuffer.valve(level, pos).available(buffer.stock(level));
        if (budget <= 0 || paused(level, pos)) return;
        var outlet = MachinePorts.resolve(level, pos, state).side(Role.WATER);
        var next = pos.relative(outlet);
        var neighbor = PowerCableBlock.loaded(level, next);
        if (neighbor == null) {
            wake(level, pos);
            return;
        }
        if (!FluidPipeBlock.inlet(level, next, neighbor, outlet.getOpposite())) return;
        FluidLine.fromPump(level, next, outlet.getOpposite()).relieve(buffer, outlet, budget);
        if (ProcessBuffer.valve(level, pos).available(buffer.stock(level)) > 0) wake(level, pos);
    }
    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                    Player player, InteractionHand hand, BlockHitResult hit) {
        if (ProcessBuffer.bucket(stack))
            return ProcessBuffer.interact(stack, state, level, pos, player, hand, hit.getDirection());
        return stack.isEmpty() ? InteractionResult.TRY_WITH_EMPTY_HAND : InteractionResult.PASS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (!MachineHints.handsEmpty(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer actor && level instanceof ServerLevel server &&
                (actor.isSecondaryUseActive() || !MachinePortsMenu.open(actor, pos)))
            actor.sendOverlayMessage(readStatus(server, pos, state));
        return InteractionResult.SUCCESS;
    }
    @Override public Component readStatus(ServerLevel level, BlockPos pos, BlockState state) {
        int amount = ProcessBuffer.water(level, pos);
        int floor = ProcessBuffer.valve(level, pos).floorMb();
        var buffer = ProcessBuffer.get(level, pos, false);
        var stack = buffer == null ? null : buffer.column(level);
        if (stack != null) return Component.translatable("status.veilmatics.riser.summary",
                EngineeringUnits.volume(stack.volume()), EngineeringUnits.volume(stack.capacity()),
                EngineeringUnits.volume(floor), paused(level, pos) ? Component.translatable("status.veilmatics.surge.held")
                        : EngineeringUnits.flow(TowerHead.rate(stack.volume())));
        var jacket = ProcessBuffer.cooling(level, pos);
        if (jacket != null && jacket.ducts() > 0)
            return Component.translatable("status.veilmatics.surge.fins", EngineeringUnits.volume(amount),
                    EngineeringUnits.volume(floor), jacket.ducts(), EngineeringUnits.power(jacket.rejectionW()),
                    Component.translatable("status.veilmatics.surge." + (paused(level, pos) ? "held" : "feed")));
        return Component.translatable("status.veilmatics.surge." + (paused(level, pos) ? "closed" : "open"),
                EngineeringUnits.volume(amount), EngineeringUnits.volume(floor),
                jacket == null ? 0 : jacket.openFaces());
    }
}
