package io.github.tki_sor.veilmatics.server;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.simulation.SolarArc;
import io.github.tki_sor.veilmatics.simulation.ThermalSand;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/// Only the adjacent solar receiver schedules work. No autonomous sampling,
/// no generated electrical charge in an hourglass, no offline time catch-up.
public final class SandReservoir extends BlockEntity {
    private int grains;
    private boolean follow;
    private long movedAt = -1;
    private int moving;

    public SandReservoir(BlockPos pos, BlockState state) {
        super(ContentRegistry.SAND_RESERVOIR.get(), pos, state);
    }

    public int usableJ() { return ThermalSand.energyJ(grains); }
    public float fraction() { return grains / (float) ThermalSand.CAPACITY; }
    public boolean follow() { return follow; }
    public int stroke(long now) {
        return movedAt < 0 || now < movedAt || now - movedAt >= SolarArc.STEP ? 0 : moving;
    }

    int signal() { return ThermalSand.analog(grains); }

    /// During a paid-shell transaction no client should see a half-built
    /// array. The installer sends one normal update after the full commit.
    void configure(boolean dayAssist) {
        follow = dayAssist;
        setChanged();
    }

    void toggle(ServerLevel level) {
        follow = !follow;
        publish(level, signal());
    }

    private void publish(ServerLevel level, int previous) {
        if (isRemoved()) return;
        setChanged();
        var state = getBlockState();
        level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        if (previous != signal()) ComparatorOutput.update(level, worldPosition, state.getBlock());
    }

    /// The optical budget is shared between all four sockets. A redstone
    /// reserve still accepts overflow but cannot discharge. The first socket
    /// advances every second so paired vessels settle at similar levels.
    static @Nullable Batch plan(ServerLevel level, BlockPos base, int spare, int need, boolean dark) {
        Batch batch = null;
        Direction side = Direction.NORTH;
        for (int turns = (int) (level.getGameTime() / SolarArc.STEP & 3); turns > 0; --turns) side = side.getClockWise();
        for (int i = 0; i < 4 && (need > 0 || spare > 0); ++i, side = side.getClockWise()) {
            var sand = DuskGlassBlock.at(level, base, side);
            if (sand == null) continue;
            int change = ThermalSand.exchange(sand.grains, spare, need,
                    need > 0 && (dark || sand.follow) && !level.hasNeighborSignal(sand.worldPosition));
            if (change == 0) continue;
            if (batch == null) batch = new Batch();
            batch.tanks[batch.size] = sand;
            batch.moves[batch.size++] = change;
            if (change > 0) {
                spare -= change;
                batch.captured += change;
            } else {
                need += change;
                batch.delivered -= change;
            }
        }
        return batch;
    }

    /// All linked cells change before water notifications or comparators
    /// run. A rejected water reservation discards the entire quote for free.
    static final class Batch {
        private final SandReservoir[] tanks = new SandReservoir[4];
        private final int[] moves = new int[4];
        private int size;
        int captured, delivered;

        void commit(ServerLevel level) {
            for (int i = 0; i < size; ++i) {
                var tank = tanks[i];
                int move = moves[i];
                moves[i] = tank.signal();
                tank.grains = ThermalSand.after(tank.grains, move);
                tank.moving = Integer.signum(move);
                tank.movedAt = level.getGameTime();
            }
        }

        void publish(ServerLevel level) {
            for (int i = 0; i < size; ++i) tanks[i].publish(level, moves[i]);
        }
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("grains", grains);
        output.putBoolean("day_assist", follow);
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        int dial = input.getIntOr("dial", -1);
        if (dial >= 0) {
            grains = ((dial & 255) * ThermalSand.CAPACITY + 127) / 255;
            follow = (dial & 256) != 0;
            moving = (dial & 512) == 0 ? 0 : (dial & 1024) == 0 ? 1 : -1;
            movedAt = moving == 0 || level == null ? -1 : level.getGameTime();
            return;
        }
        grains = Math.clamp(input.getIntOr("grains", 0), 0, ThermalSand.CAPACITY);
        follow = input.getBooleanOr("day_assist", false);
        movedAt = -1;
        moving = 0;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        var tag = new CompoundTag();
        int stroke = level == null ? 0 : stroke(level.getGameTime());
        int dial = grains == 0 ? 0 : grains == ThermalSand.CAPACITY ? 255
                : 1 + 254 * grains / ThermalSand.CAPACITY;
        tag.putInt("dial", dial | (follow ? 256 : 0) | (stroke == 0 ? 0 : stroke > 0 ? 512 : 1536));
        return tag;
    }
}
