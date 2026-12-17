package io.github.tki_sor.veilmatics.server;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/// A module may be set out along a connected workshop floor. This is not an
/// interaction-range bonus: the worker cannot reach inventories, rewire,
/// mine or place individual blocks through this class. No chunks are acquired.
/// Every placement creates a fresh survey, then repeats it after protection hooks.
final class ModuleDatum {
    static final int STEPS = 24, HEIGHT = 6;
    private static final int WIDTH = STEPS * 2 + 1, CENTER = STEPS * WIDTH + STEPS;
    private static final int[] EDGES = {-1, 1, -WIDTH, WIDTH};
    private final Player worker;
    private final BlockPos base;
    private boolean tried;
    private @Nullable Walk walk;

    ModuleDatum(ServerPlayer worker) { this((Player) worker); }

    ModuleDatum(Player worker) {
        this.worker = worker;
        base = worker.blockPosition().below();
    }

    private boolean accessible(BlockPos p) {
        if (worker instanceof ServerPlayer server) return ModuleDrawing.accessible(server, p);
        // A client survey is visual only. Never fetch a missing chunk to
        // complete the preview, or treat that survey as placement permission.
        var level = worker.level();
        return level.isClientSide() && level.isInWorldBounds(p) && level.getWorldBorder().isWithinBounds(p)
                && PowerCableBlock.loaded(level, p) != null;
    }

    boolean reaches(BlockPos pos) {
        if (worker.isWithinBlockInteractionRange(pos, 0)) return true;
        if (!tried) {
            tried = true;
            if (WorkshopReach.active(worker) && !worker.isPassenger() && !worker.getAbilities().flying
                    && Math.abs(worker.getY() - (base.getY() + 1d)) < .02
                    && accessible(base) && deck(worker.level().getBlockState(base))) walk = new Walk();
        }
        int height = pos.getY() - base.getY();
        if (walk == null || height < 1 || height > HEIGHT) return false;
        int dx = pos.getX() - base.getX(), dz = pos.getZ() - base.getZ();
        if (Math.abs(dx) + Math.abs(dz) > STEPS) return false;
        int key = CENTER + dz * WIDTH + dx;
        if (walk.has(key, STEPS)) return true;
        // A machine may straddle an exposed cable well next to a real tile.
        // Neither a trench nor a line of cables can bridge two disconnected floors.
        var foot = new BlockPos(pos.getX(), base.getY(), pos.getZ());
        if (!accessible(foot) || !worker.level().getBlockState(foot).is(POWER_CABLE.get())) return false;
        for (var side : Direction.Plane.HORIZONTAL) {
            int x = dx + side.getStepX(), z = dz + side.getStepZ();
            if (Math.abs(x) + Math.abs(z) < STEPS && walk.has(CENTER + z * WIDTH + x, STEPS - 1)) return true;
        }
        return false;
    }

    boolean permitted(BlockPos pos) {
        return accessible(pos) && reaches(pos);
    }

    private static boolean deck(BlockState tile) {
        return Conduits.deck(tile) || tile.is(BAY_PANEL.get()) || tile.is(AZIMUTH_TILE.get())
                || tile.is(INSET_LAMP.get());
    }

    /// Lazy breadth-first wave shared by all cells in one check. The 24-step
    /// diamond contains at most 1,201 tiles; the last ring is never expanded.
    private final class Walk {
        private final byte[] steps = new byte[WIDTH * WIDTH]; // 0 unseen, -1 closed, else distance + 1
        private final short[] queue = new short[1 + 2 * STEPS * (STEPS + 1)];
        private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        private int read, write;

        Walk() {
            steps[CENTER] = 1;
            queue[write++] = CENTER;
        }

        boolean has(int key, int limit) {
            while (steps[key] == 0 && read < write) {
                int current = queue[read++];
                int distance = steps[current];
                if (distance > STEPS) break;
                for (int edge : EDGES) {
                    int next = current + edge;
                    if (steps[next] != 0) continue;
                    cursor.set(base.getX() + next % WIDTH - STEPS, base.getY(), base.getZ() + next / WIDTH - STEPS);
                    if (accessible(cursor) && deck(worker.level().getBlockState(cursor))) {
                        steps[next] = (byte)(distance + 1);
                        if (distance < STEPS) queue[write++] = (short)next;
                    } else steps[next] = -1;
                }
            }
            return steps[key] > 0 && steps[key] <= limit + 1;
        }
    }
}
