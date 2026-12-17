package io.github.tki_sor.veilmatics.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// A removable register on the outside of one tube. The tube still has no ticker,
/// entity or fluid inventory. The index contains only primitive positions; no level
/// or chunk is kept alive by a meter in an unloaded part of the factory.
abstract class PipePickup extends BlockEntity {
    private static final InstrumentMounts SITES = new InstrumentMounts();
    private final InstrumentMounts.Token clip = new InstrumentMounts.Token();
    @Nullable Direction mounted;
    private int sensed = -1;

    PipePickup(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }

    abstract void onMove();
    abstract void receive(ServerLevel server, Direction face, boolean outward, boolean hot, int mb);
    abstract void tick(ServerLevel server, BlockState state);

    private void watch(@Nullable Direction next) {
        if (!(level instanceof ServerLevel server) || mounted == next) return;
        SITES.remount(server, worldPosition, clip, mounted, next);
        mounted = next;
        sensed = -1;
        onMove();
    }

    /// A bucket can be poured immediately after installation, before onLoad.
    @Override public void clearRemoved() {
        super.clearRemoved();
        if (level instanceof ServerLevel server && server.getServer().isSameThread())
            watch(getBlockState().getValue(PipePickupBlock.FACING));
    }

    @Override public void onLoad() {
        super.onLoad();
        if (isRemoved()) return;
        var state = getBlockState();
        watch(state.getValue(PipePickupBlock.FACING));
        if (level instanceof ServerLevel server) server.scheduleTick(worldPosition, state.getBlock(), 1);
    }

    @Override public void setBlockState(BlockState state) {
        super.setBlockState(state);
        if (!isRemoved() && state.getBlock() instanceof PipePickupBlock) watch(state.getValue(PipePickupBlock.FACING));
    }

    @Override public void setRemoved() {
        watch(null);
        super.setRemoved();
    }

    @Override public void onChunkUnloaded() {
        watch(null);
        super.onChunkUnloaded();
    }

    static boolean fitted(ServerLevel level, BlockPos pipe) { return SITES.faces(level, pipe) != 0; }

    /// Both endpoints of each real edge are observed separately. The head
    /// decides whether to retain a single mouth or the entire junction.
    static void cross(ServerLevel level, BlockPos pipe, int lane, Direction face, boolean outward, boolean hot, int mb) {
        for (int mask = SITES.faces(level, pipe); mask != 0; mask &= mask - 1) {
            var side = FluidPipeBlock.SIDES[Integer.numberOfTrailingZeros(mask)];
            if (lane > 0 && LoomGauge.id(level, pipe, side) != lane) continue;
            var pos = pipe.relative(side);
            if (!(TransportBlockEntity.present(level, pos) instanceof PipePickup unit)
                    || unit.isRemoved() || unit.mounted != side.getOpposite()) continue;
            if (unit.sensed != lane) {
                if (unit.sensed >= 0) unit.onMove();
                unit.sensed = lane;
            }
            unit.receive(level, face, outward, hot, mb);
        }
    }

    final int options(ServerLevel server) {
        return mounted == null ? 0 : PipePickupBlock.mouths(server, worldPosition, mounted);
    }
}
