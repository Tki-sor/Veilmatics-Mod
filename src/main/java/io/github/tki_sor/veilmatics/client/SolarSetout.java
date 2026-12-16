package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.AzimuthTileBlock;
import io.github.tki_sor.veilmatics.server.HeliostatBlock;
import io.github.tki_sor.veilmatics.server.SolarField;
import io.github.tki_sor.veilmatics.server.SunRiserBlock;
import io.github.tki_sor.veilmatics.server.SunwellBlock;
import java.lang.ref.WeakReference;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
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
        return block instanceof HeliostatBlock || block instanceof SunwellBlock || block instanceof SunRiserBlock
                || block instanceof AzimuthTileBlock;
    }

    static void draw(ClientLevel level, BlockPos pos, BlockState state) {
        plate(level, pos, state).draw();
    }

    private static boolean probe() {
        var mc = Minecraft.getInstance();
        return mc.player != null && mc.player.isHolding(ContentRegistry.POWER_PROBE.get())
                && WorkshopPlan.preview().isEmpty() && CameraController.worldPointer();
    }

    static void inspect(ClientLevel level, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof AzimuthTileBlock && probe()) plate(level, pos, state).draw();
    }

    static boolean readingOtherTile(BlockPos reported) {
        if (!CameraController.planning() || ModulePlanner.active() || !probe()) return false;
        var tile = WorkshopPicking.target();
        var level = Minecraft.getInstance().level;
        return tile != null && !tile.equals(reported) && level != null && level.hasChunkAt(tile)
                && level.getBlockState(tile).getBlock() instanceof AzimuthTileBlock;
    }

    static void caption(GuiGraphicsExtractor g) {
        if (probe()) {
            var tile = WorkshopPicking.target();
            var level = Minecraft.getInstance().level;
            if (tile != null && level != null && level.hasChunkAt(tile)) {
                var state = level.getBlockState(tile);
                if (state.getBlock() instanceof AzimuthTileBlock) caption(g, level, tile, state);
            }
            return;
        }
        if (!CameraController.planning()) return;
        var path = WorkshopPlan.preview();
        if (path.size() != 1 || WorkshopPlan.confirmed()) return;
        var cell = path.getFirst();
        if (cell.status() != WorkshopPlan.Status.READY || !part(cell.state())) return;
        caption(g, Minecraft.getInstance().level, cell.pos(), cell.state());
    }

    private static void caption(GuiGraphicsExtractor g, ClientLevel level, BlockPos pos, BlockState state) {
        var view = PlantProjection.current(g);
        if (view == null) return;
        var pick = plate(level, pos, state);
        var anchor = view.project(Vec3.atCenterOf(pos).add(0, .14, 0));
        if (anchor != null) FactoryLabels.submit(g, anchor.x(), anchor.y(), pick.color, pick.hint, 25);
    }

    private static Plate plate(ClientLevel level, BlockPos pos, BlockState state) {
        long tick = level.getGameTime();
        if (plate == null || !pos.equals(at) || part != state || world.get() != level
                || sampled > tick || tick - sampled >= 4) {
            world = new WeakReference<>(level);
            at = pos.immutable();
            part = state;
            sampled = tick;
            plate = survey(level, pos, state);
        }
        return plate;
    }

    private static Component tip(String key, Object... args) {
        return Component.translatable("plan.veilmatics.solar." + key, args);
    }

    private static Component condition(int problem) {
        return Component.translatable("status.veilmatics.sunwell." + switch (problem) {
            case OFFLINE -> "offline";
            case SHADED -> "shaded";
            case PARKED -> "parked";
            default -> "blocked";
        });
    }

    private static Vec3 pivot(BlockPos pos) {
        return Vec3.atLowerCornerOf(pos).add(.5, .625, .5);
    }

    private static Plate hint(BlockPos pos, String key) {
        return new Plate(pos, 0, 0, 0, null, pivot(pos), null, WAIT, tip(key));
    }

    private static Plate survey(ClientLevel level, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof AzimuthTileBlock) {
            var test = AzimuthTileBlock.survey(level, pos, state);
            int color = switch (test.finding()) {
                case READY -> ALIGNED;
                case EMPTY -> 0xFF87DFCE;
                case WAIT, OFF -> WAIT;
                case FAULT -> WRONG;
            };
            var foot = test.seat();
            var stop = test.stop();
            boolean broken = test.finding() == AzimuthTileBlock.Finding.FAULT;
            // A parked or reversed mirror cannot draw a path to the crown.
            // For a real obstruction terminate the red arrow at that block.
            var top = foot == null || broken && (stop == null || stop.equals(foot))
                    ? null : pivot(test.base().above(test.height()));
            return new Plate(test.base(), test.height(),
                    test.finding() == AzimuthTileBlock.Finding.EMPTY ? AzimuthTileBlock.mark(state).socket() : 0,
                    broken ? AzimuthTileBlock.mark(state).socket() : 0,
                    top, foot == null ? null : pivot(foot), stop == null ? null : Vec3.atCenterOf(stop), color, test.hint());
        }
        boolean mirror = state.getBlock() instanceof HeliostatBlock;
        BlockPos base = pos;
        int h = 1;
        if (state.getBlock() instanceof SunRiserBlock) {
            for (; h <= HEIGHT; ++h) {
                base = pos.below(h);
                if (!level.hasChunkAt(base)) return hint(pos, "column");
                var below = level.getBlockState(base).getBlock();
                if (below instanceof SunwellBlock) break;
                if (!(below instanceof SunRiserBlock) || below instanceof SunRiserBlock.Crown)
                    return hint(pos, "column");
            }
            if (!(state.getBlock() instanceof SunRiserBlock.Crown)) ++h;
            if (h > HEIGHT) return hint(pos, "cap");
        } else if (mirror) {
            int aim = state.getValue(HeliostatBlock.AIM);
            int lock = SolarField.aim(level, pos, aim);
            if (lock != 0) {
                int step = lock & 15;
                base = pos.offset(step * east(aim), 0, step * south(aim));
                h = lock >>> 4;
            } else {
                // A proposed seat out of reach must still say which height
                // would work. Do not silently bind to an unrelated base.
                var near = nearest(level, pos, aim);
                if (near == null) return hint(pos, "seek");
                base = near;
                h = SolarField.roof(level, near);
                if (h == 0) return hint(pos, "column");
            }
        }

        var top = pivot(base.above(h));
        long open = 0, closed = 0;
        for (int ray = 0; ray < RAYS; ++ray) {
            for (int step = 1; step <= reach(h, ray); ++step) {
                var p = base.offset(step * east(ray), 0, step * south(ray));
                if (!level.hasChunkAt(p)) break;
                var cell = level.getBlockState(p);
                if (cell.getBlock() instanceof SunwellBlock) break;
                if (step < start(ray) || p.equals(pos) || !cell.canBeReplaced()) continue;
                if (SolarField.condition(level, p) == 0 && SolarField.clear(level, base, h, ray, step))
                    open |= bit(ray, step);
                else closed |= bit(ray, step);
            }
        }
        if (!mirror) return new Plate(base, h, open, closed, top, null, null, ALIGNED,
                tip("range", reach(h, 0), reach(h, 1), Long.bitCount(open)));

        int dx = pos.getX() - base.getX(), dz = pos.getZ() - base.getZ();
        int step = Math.max(Math.abs(dx), Math.abs(dz)), ray = -1;
        for (int i = 0; i < RAYS; ++i) {
            if (step * east(i) == dx && step * south(i) == dz) { ray = i; break; }
        }
        var point = pivot(pos);
        if (ray < 0) return new Plate(base, h, open, closed, null, point, null, WAIT, tip("radial"));
        if (step < start(ray)) return new Plate(base, h, open, closed, null, point, null, WAIT, tip("service"));
        if (step > reach(HEIGHT, ray)) return new Plate(base, h, open, closed, null, point, null, WAIT,
                tip("far", reach(HEIGHT, ray)));
        int failure = SolarField.condition(level, pos);
        if (failure != 0) return new Plate(base, h, open, closed, null, point, null, WRONG, condition(failure));
        if (!inFocus(h, ray, step)) {
            int need = h + 1;
            while (need < HEIGHT && !inFocus(need, ray, step)) ++need;
            return new Plate(base, h, open, closed, pivot(base.above(need)), point, null, WAIT, tip("height", need));
        }
        if (state.getValue(HeliostatBlock.AIM) != opposite(ray))
            return new Plate(base, h, open, closed, null, point, null, WRONG, tip("turn",
                    Component.translatable("status.veilmatics.sunwell.ray." + opposite(ray))));
        var stop = SolarField.obstruction(level, base, h, ray, step);
        if (stop != null) {
            if (!level.hasChunkAt(stop))
                return new Plate(base, h, open, closed, null, point, null, WAIT, condition(OFFLINE));
            int higher = h + 1;
            while (higher <= HEIGHT && !SolarField.clear(level, base, higher, ray, step)) ++higher;
            Component why = higher > HEIGHT ? condition(BLOCKED) : tip("clear", higher);
            return new Plate(base, h, open, closed, top, point, Vec3.atCenterOf(stop), WRONG, why);
        }
        int light = SolarField.irradiance(level, base);
        return new Plate(base, h, open, closed, top, point, null, light > 0 ? ALIGNED : WAIT,
                light > 0 ? tip("aim", EngineeringUnits.power(light * J_PER_MB), Long.bitCount(open)) : tip("night"));
    }

    /// Prefer the first foundation on the current radial, even if incomplete.
    /// Otherwise offer a nearby landmark, never a claim of an actual link.
    private static @Nullable BlockPos nearest(ClientLevel level, BlockPos pos, int aim) {
        int radius = REACH + 2;
        var cursor = new BlockPos.MutableBlockPos();
        for (int d = 1; d <= radius; ++d) {
            cursor.setWithOffset(pos, d * east(aim), 0, d * south(aim));
            if (!level.hasChunkAt(cursor)) break;
            if (level.getBlockState(cursor).getBlock() instanceof SunwellBlock) return cursor.immutable();
        }
        int best = radius * radius + 1;
        BlockPos closest = null;
        for (int dx = -radius; dx <= radius; ++dx) {
            for (int dz = -radius; dz <= radius; ++dz) {
                int span = dx * dx + dz * dz;
                if (span >= best || span == 0) continue;
                cursor.setWithOffset(pos, dx, 0, dz);
                if (level.hasChunkAt(cursor) && level.getBlockState(cursor).getBlock() instanceof SunwellBlock) {
                    best = span;
                    closest = cursor.immutable();
                }
            }
        }
        return closest;
    }

    private record Plate(BlockPos base, int height, long empty, long closed, @Nullable Vec3 top,
                         @Nullable Vec3 foot, @Nullable Vec3 stop, int color, Component hint) {
        void draw() {
            var hub = Vec3.atLowerCornerOf(base).add(.5, .067, .5);
            for (int r = 0; r < RAYS; ++r) {
                double dx = east(r), dz = south(r);
                double arm = (r & 1) != 0 ? .151 : .21;
                for (int d = start(r); d <= reach(height, r); ++d) {
                    if ((closed & bit(r,d)) != 0) {
                        // Obstructed seats do not advertise an open connection.
                        var p = hub.add(dx * d, 0, dz * d);
                        Gizmos.line(p.add(-.13, 0, -.13), p.add(.13, 0, .13), 0xCBE2785D, 1.5f);
                        Gizmos.line(p.add(.13, 0, -.13), p.add(-.13, 0, .13), 0xCBE2785D, 1.5f);
                    }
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
                else if (stop != null) {
                    Gizmos.line(top, stop, 0x8FCB8852, 1.5f).setAlwaysOnTop();
                    Gizmos.arrow(foot, stop, color, 2).setAlwaysOnTop();
                    Gizmos.point(stop, 0xff251916, 11).setAlwaysOnTop();
                    Gizmos.point(stop, color, 7).setAlwaysOnTop();
                } else {
                    Gizmos.line(foot, top, 0xB8172A37, 4).setAlwaysOnTop();
                    Gizmos.arrow(foot, top, color, 2).setAlwaysOnTop();
                }
            }
            if (foot != null) Gizmos.point(foot, color, 5).setAlwaysOnTop();
        }
    }
}
