package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.HeliostatBlock;
import io.github.tki_sor.veilmatics.server.SolarField;
import io.github.tki_sor.veilmatics.server.SunRiserBlock;
import io.github.tki_sor.veilmatics.server.SunwellBlock;
import java.lang.ref.WeakReference;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.simulation.SolarArc.*;

/// The tower itself is the drawing compass. No pins, packets or reserved cells;
/// as the crown rises, another tier of seats appears on the ground.
final class SolarSetout {
    private static final int OPEN = 0xBE87DFCE, ALIGNED = 0xffface78, WRONG = 0xfffc6a58, WAIT = 0xffe6b26c;
    private static WeakReference<ClientLevel> world = new WeakReference<>(null);
    private static @Nullable BlockPos at;
    private static @Nullable BlockState part;
    private static long sampled;
    private static @Nullable Plate plate;

    private SolarSetout() {}

    static boolean part(BlockState state) {
        var block = state.getBlock();
        return block instanceof HeliostatBlock || block instanceof SunwellBlock || block instanceof SunRiserBlock;
    }

    static void draw(ClientLevel level, BlockPos pos, BlockState state) {
        long tick = level.getGameTime();
        if (!pos.equals(at) || part != state || world.get() != level || sampled > tick || tick - sampled >= 3) {
            world = new WeakReference<>(level);
            at = pos.immutable();
            part = state;
            sampled = tick;
            plate = survey(level, pos, state);
        }
        if (plate != null) plate.draw();
    }

    private static @Nullable Plate survey(ClientLevel level, BlockPos pos, BlockState state) {
        boolean mirror = state.getBlock() instanceof HeliostatBlock;
        BlockPos base = pos;
        int h = 1, chosen = -1;
        if (state.getBlock() instanceof SunRiserBlock) {
            while (h <= HEIGHT) {
                base = pos.below(h);
                if (!level.hasChunkAt(base)) return null;
                var below = level.getBlockState(base).getBlock();
                if (below instanceof SunwellBlock) break;
                if (!(below instanceof SunRiserBlock) || below instanceof SunRiserBlock.Crown) return null;
                ++h;
            }
            if (!(state.getBlock() instanceof SunRiserBlock.Crown)) ++h;
            if (h > HEIGHT) return null;
        } else if (mirror) {
            int aim = state.getValue(HeliostatBlock.AIM);
            int lock = SolarField.aim(level, pos, aim);
            if (lock != 0) {
                int step = lock & 15;
                base = pos.offset(step * east(aim), 0, step * south(aim));
                h = lock >>> 4;
                chosen = opposite(aim);
            } else {
                // No commitment yet: show the nearest complete field, not an
                // invented connection to whatever happens to lie behind it.
                var near = nearest(level, pos);
                if (near == null) return null;
                base = near;
                h = SolarField.roof(level, near);
            }
        }

        var top = Vec3.atLowerCornerOf(base.above(h)).add(.5, .625, .5);
        long empty = 0;
        for (int ray = 0; ray < RAYS; ++ray) {
            for (int d = 1; d <= reach(h, ray); ++d) {
                var p = base.offset(d * east(ray), 0, d * south(ray));
                if (!level.hasChunkAt(p)) break;
                var cell = level.getBlockState(p);
                if (cell.getBlock() instanceof SunwellBlock) break;
                if (d < start(ray) || p.equals(pos) || !cell.canBeReplaced()) continue;
                empty |= bit(ray, d);
            }
        }
        if (!mirror) return new Plate(base, h, empty, top, null, OPEN);
        var point = Vec3.atLowerCornerOf(pos).add(.5, .625, .5);
        if (chosen < 0) return new Plate(base, h, empty, null, point, WAIT);
        int distance = Math.max(Math.abs(pos.getX() - base.getX()), Math.abs(pos.getZ() - base.getZ()));
        boolean clear = SolarField.clear(level, base, h, chosen, distance);
        return new Plate(base, h, empty, top, point, clear ? ALIGNED : WRONG);
    }

    private static @Nullable BlockPos nearest(ClientLevel level, BlockPos pos) {
        int best = REACH * REACH + 1;
        BlockPos closest = null;
        var cursor = new BlockPos.MutableBlockPos();
        for (int dx = -REACH; dx <= REACH; ++dx) {
            for (int dz = -REACH; dz <= REACH; ++dz) {
                int span = dx * dx + dz * dz;
                if (span >= best) continue;
                cursor.setWithOffset(pos, dx, 0, dz);
                if (level.hasChunkAt(cursor) && level.getBlockState(cursor).getBlock() instanceof SunwellBlock
                        && SolarField.roof(level, cursor) > 0) {
                    best = span;
                    closest = cursor.immutable();
                }
            }
        }
        return closest;
    }

    private record Plate(BlockPos base, int height, long empty, @Nullable Vec3 top,
                         @Nullable Vec3 foot, int color) {
        void draw() {
            var hub = Vec3.atLowerCornerOf(base).add(.5, .067, .5);
            for (int r = 0; r < RAYS; ++r) {
                double dx = east(r), dz = south(r);
                double arm = (r & 1) != 0 ? .151 : .21;
                for (int d = start(r); d <= reach(height, r); ++d) {
                    if ((empty & bit(r,d)) == 0) continue;
                    var tip = hub.add(dx * (d - arm), 0, dz * (d - arm));
                    var rear = hub.add(dx * (d + arm * .45), 0, dz * (d + arm * .45));
                    Gizmos.line(rear.add(dz * arm, 0, -dx * arm), tip, OPEN, 1.8f);
                    Gizmos.line(rear.add(-dz * arm, 0, dx * arm), tip, OPEN, 1.8f);
                }
            }
            if (top != null) {
                Gizmos.point(top, color, 7).setAlwaysOnTop();
                if (foot == null) Gizmos.line(hub, top, color, 1.5f);
                else {
                    Gizmos.line(foot, top, 0xB8172A37, 4).setAlwaysOnTop();
                    Gizmos.arrow(foot, top, color, 2).setAlwaysOnTop();
                }
            }
            if (foot != null) Gizmos.point(foot, color, 5).setAlwaysOnTop();
        }
    }
}
