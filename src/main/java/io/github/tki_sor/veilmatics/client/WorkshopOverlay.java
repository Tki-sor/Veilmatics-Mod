package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlock.Slope;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gizmos.CircleGizmo;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class WorkshopOverlay {
    private static List<WorkshopPlan.Cell> submitted;

    private WorkshopOverlay() {}

    // 此时 pick 已结束，原版正在收集本帧 Gizmos。世界坐标由原版减去相机位置后再转 float。
    @SubscribeEvent
    public static void draw(RenderFrameEvent.Pre event) {
        submitted = null;
        var mc = Minecraft.getInstance();
        var frame = mc.gameRenderer.gameRenderState();
        if (!frame.shouldRenderLevel || mc.isPaused() || mc.gui.hud.isHidden()
                || !CameraController.controlsActive() || !CameraController.projectionReady()) return;
        var level = mc.level;
        var target = WorkshopPicking.target();
        if (target != null && level.isInWorldBounds(target) && level.getChunkSource().hasChunk(
                SectionPos.blockToSectionCoord(target.getX()), SectionPos.blockToSectionCoord(target.getZ()))) {
            var state = level.getBlockState(target);
            if (device(state)) highlight(target, state);
        }

        var path = WorkshopPlan.preview();
        var frustum = frame.levelRenderState.cameraRenderState.cullFrustum;
        boolean visible = false;
        Vec3 previous = null;
        int index = 0;
        for (var cell : path) {
            int rgb = switch (cell.status()) {
                case READY -> 0x31ffcd;
                case BLOCKED -> 0xff2751;
                case FAR -> 0xffe24a;
                case MISSING -> 0xff761b;
                case SUPPORT_NEEDED -> 0xd79aff;
                case PENDING -> 0x369fff;
                case BUILT -> 0xadc7dc;
            };
            boolean belt = cell.state().is(ContentRegistry.BELT.get());
            if (belt && cell.status() == WorkshopPlan.Status.READY) rgb = 0x68ffed;
            boolean endpoint = index == 0 || index == path.size() - 1;
            if (frustum.isVisible(new AABB(cell.pos()).expandTowards(0, 0.5, 0))) {
                ghost(cell.pos(), cell.state(), rgb, endpoint, cell.status() == WorkshopPlan.Status.SUPPORT_NEEDED);
                visible = true;
            }
            Vec3 node = Vec3.atCenterOf(cell.pos()).add(0, 0.78, 0);
            if (!belt && previous != null && !previous.equals(node) && !cell.state().is(ContentRegistry.CHUTE.get())
                    && !WorkshopPlan.invalidBelt()) {
                Gizmos.line(previous, node, 0xbb102432, 5).setAlwaysOnTop();
                Gizmos.arrow(previous, node, 0xff000000 | rgb, 2.5f).setAlwaysOnTop();
            }
            if (!belt && endpoint && path.size() > 1) {
                Gizmos.point(node, 0xffffffff, 10).setAlwaysOnTop();
                Gizmos.point(node, 0xff000000 | rgb, 7).setAlwaysOnTop();
            }
            previous = node;
            index++;
        }
        if (visible && CameraController.planning()) submitted = path;
    }

    // 在原版完成绘制后才允许确认，不能把排队中的图元或已被替换的快照当成已显示。
    @SubscribeEvent
    public static void afterFrame(RenderFrameEvent.Post event) {
        if (submitted != null && submitted == WorkshopPlan.preview()) WorkshopPlan.markShown();
        submitted = null;
    }

    private static boolean device(BlockState state) {
        return Veilmatics.MOD_ID.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace());
    }

    private static void highlight(BlockPos pos, BlockState state) {
        var shape = state.getShape(EmptyBlockGetter.INSTANCE, pos);
        var fill = GizmoStyle.fill(0x30ffbf33);
        shape.forAllBoxes((x, y, z, u, v, w) ->
                Gizmos.cuboid(new AABB(x, y, z, u, v, w).move(pos).inflate(0.003), fill).setAlwaysOnTop());
        Vec3 origin = Vec3.atLowerCornerOf(pos);
        shape.forAllEdges((x, y, z, u, v, w) -> {
            Vec3 from = origin.add(x, y, z);
            Vec3 to = origin.add(u, v, w);
            Gizmos.line(from, to, 0x65ff9200, 7).setAlwaysOnTop();
            Gizmos.line(from, to, 0xffffbf33, 3.2f).setAlwaysOnTop();
        });
        if (transport(state) || state.is(ContentRegistry.SLUICE.get())) {
            outputArrow(Vec3.atCenterOf(pos), state, 0xffffbf33);
        } else if (state.is(ContentRegistry.MECHANICAL_PRESS.get()) || state.is(ContentRegistry.MOON_INFUSER.get())) {
            facingArrow(Vec3.atCenterOf(pos), state.getValue(BlockStateProperties.HORIZONTAL_FACING), 0xffffbf33);
        }
    }

    private static boolean transport(BlockState state) {
        return state.is(ContentRegistry.SPLITTER.get()) || state.is(ContentRegistry.BELT.get()) || state.is(ContentRegistry.CHUTE.get());
    }

    private static void outputArrow(Vec3 center, BlockState state, int color) {
        var slope = state.getValueOrElse(TransportBlock.SLOPE, Slope.FLAT);
        if (slope != Slope.FLAT) {
            var facing = state.getValue(TransportBlock.FACING);
            double rise = slope == Slope.UP ? 0.4 : -0.4;
            var start = center.relative(facing, -0.4).add(0, 0.53 - rise, 0);
            var tip = center.relative(facing, 0.4).add(0, 0.53 + rise, 0);
            Gizmos.line(start, tip, 0xb0102432, 5).setAlwaysOnTop();
            Gizmos.arrow(start, tip, color, 3).setAlwaysOnTop();
        } else if (state.hasProperty(TransportBlock.FACING)) {
            facingArrow(center.add(0, -0.5, 0), state.getValue(TransportBlock.FACING), color);
        } else {
            var start = center.add(0, 0.41, 0);
            var tip = center.add(0, -0.41, 0);
            Gizmos.line(start, tip, 0xb0102432, 5).setAlwaysOnTop();
            Gizmos.arrow(start, tip, color, 3).setAlwaysOnTop();
        }
    }

    // 碰撞阶梯只用于拾取。以两端实际交接高度连接成一张连续带面。
    private static void beltSurface(Vec3 center, BlockState state, GizmoStyle style) {
        var facing = state.getValue(TransportBlock.FACING);
        var right = facing.getClockWise();
        var slope = state.getValue(TransportBlock.SLOPE);
        var entry = center.relative(facing, -0.5).add(0, slope == Slope.DOWN ? 1 : 0, 0);
        var exit = center.relative(facing, 0.5).add(0, slope == Slope.UP ? 1 : 0, 0);
        Gizmos.rect(entry.relative(right, -0.5), entry.relative(right, 0.5),
                exit.relative(right, 0.5), exit.relative(right, -0.5), style).setAlwaysOnTop();
    }

    // 只读预览状态。按模型的 1/16 格尺寸保留主要轮廓，避免每个虚影重建完整模型。
    private static void ghost(BlockPos pos, BlockState state, int rgb, boolean endpoint, boolean supportNeeded) {
        var style = GizmoStyle.strokeAndFill((endpoint || supportNeeded ? 0xff000000 : 0xd8000000) | rgb,
                (endpoint ? 2.7f : 1.45f) + (supportNeeded ? 0.7f : 0), (endpoint ? 0x4c000000 : 0x35000000) | rgb);
        Vec3 center = Vec3.atCenterOf(pos);
        if (state.is(ContentRegistry.BELT.get())) {
            beltSurface(center, state, GizmoStyle.strokeAndFill(style.stroke(),
                    endpoint || supportNeeded ? 2.7f : 1.9f, (endpoint ? 0x71000000 : 0x55000000) | rgb));
            if (!WorkshopPlan.invalidBelt()) outputArrow(center, state, 0xff000000 | rgb);
        } else if (transport(state)) {
            state.getShape(EmptyBlockGetter.INSTANCE, pos).forAllBoxes((x, y, z, u, v, w) ->
                    Gizmos.cuboid(new AABB(x, y, z, u, v, w).move(pos), style).setAlwaysOnTop());
            if (!WorkshopPlan.invalidBelt()) outputArrow(center, state, style.stroke());
        } else if (state.is(ContentRegistry.MECHANICAL_PRESS.get())) {
            press(center, state.getValue(BlockStateProperties.HORIZONTAL_FACING), style);
        } else if (state.is(ContentRegistry.MOON_INFUSER.get()) || state.is(ContentRegistry.SLUICE.get())) {
            boolean sluice = state.is(ContentRegistry.SLUICE.get());
            Gizmos.cuboid(new AABB(center.add(-0.43, -0.5, -0.43), center.add(0.43, 0.05, 0.43)), style)
                    .setAlwaysOnTop();
            Gizmos.cuboid(new AABB(center.add(-0.5, 0.05, -0.5), center.add(0.5, 0.19, 0.5)), style)
                    .setAlwaysOnTop();
            if (sluice) {
                outputArrow(center, state, style.stroke());
            } else {
                for (int x : new int[]{-1, 1}) {
                    for (int z : new int[]{-1, 1}) {
                        Vec3 corner = center.add(x * 0.405, 0.19, z * 0.405);
                        Gizmos.cuboid(new AABB(corner.add(-0.09, 0, -0.09), corner.add(0.09, 0.25, 0.09)), style)
                                .setAlwaysOnTop();
                    }
                }
                facingArrow(center, state.getValue(BlockStateProperties.HORIZONTAL_FACING), style.stroke());
            }
        } else if (state.is(ContentRegistry.SHAFT.get()) || state.is(ContentRegistry.WATER_WHEEL.get())) {
            var axis = state.getValue(BlockStateProperties.AXIS);
            var direction = axis.getPositive();
            Vec3 start = center.relative(direction, -0.5);
            Vec3 end = center.relative(direction, 0.5);
            var shaft = new AABB(start, end).inflate(2 / 16.0);
            Gizmos.cuboid(shaft.intersect(new AABB(pos)), style).setAlwaysOnTop();
            if (state.is(ContentRegistry.WATER_WHEEL.get())) {
                wheel(center, axis, style);
            } else {
                for (int sign = -1; sign <= 1; sign += 2) {
                    Vec3 collar = center.relative(direction, sign * 6.0 / 16);
                    Vec3 corner = collar.relative(direction, -0.1875);
                    Gizmos.rect(corner.add(-0.1875, -0.1875, -0.1875),
                            corner.add(0.1875, 0.1875, 0.1875), direction, style).setAlwaysOnTop();
                }
            }
        } else {
            Gizmos.cuboid(pos, style).setAlwaysOnTop();
            var facing = state.getValueOrElse(BlockStateProperties.HORIZONTAL_FACING, null);
            if (facing == null) facing = state.getValueOrElse(BlockStateProperties.FACING, null);
            if (facing != null) facingArrow(center, facing, style.stroke());
        }
    }

    private static void wheel(Vec3 center, Direction.Axis axis, GizmoStyle style) {
        var plane = switch (axis) {
            case X -> CircleGizmo.Plane.YZ;
            case Y -> CircleGizmo.Plane.XZ;
            case Z -> CircleGizmo.Plane.XY;
        };
        Gizmos.circle(center, 0.5f, plane, style).setAlwaysOnTop();
        // 交叉辐条和桨板宽度让侧视的轮缘仍可辨认。
        var axle = axis.getPositive();
        for (var spoke : Direction.Axis.values()) {
            if (spoke == axis) continue;
            var radial = spoke.getPositive();
            Vec3 a = center.relative(radial, -0.5);
            Vec3 b = center.relative(radial, 0.5);
            Gizmos.line(a, b, style.stroke(), style.strokeWidth()).setAlwaysOnTop();
            Gizmos.line(a.relative(axle, -0.1875), a.relative(axle, 0.1875), style.stroke(), 3).setAlwaysOnTop();
            Gizmos.line(b.relative(axle, -0.1875), b.relative(axle, 0.1875), style.stroke(), 3).setAlwaysOnTop();
        }
    }

    private static void press(Vec3 center, Direction facing, GizmoStyle style) {
        Gizmos.cuboid(new AABB(center.add(-0.5, -0.5, -0.5), center.add(0.5, -0.3125, 0.5)), style).setAlwaysOnTop();
        var side = facing.getClockWise();
        Vec3 a = center.relative(side, -0.5).relative(facing, -7.0 / 16).add(0, 0.25, 0);
        Vec3 b = center.relative(side, 0.5).relative(facing, 7.0 / 16).add(0, 0.48, 0);
        Gizmos.cuboid(new AABB(a, b), style).setAlwaysOnTop();
        for (int sign = -1; sign <= 1; sign += 2) {
            Vec3 mid = center.relative(side, sign * 6.0 / 16);
            Vec3 front = mid.relative(facing, 0.375);
            Vec3 back = mid.relative(facing, -0.375);
            Gizmos.rect(front.add(0, -0.3125, 0), front.add(0, 0.25, 0),
                    back.add(0, 0.25, 0), back.add(0, -0.3125, 0), style).setAlwaysOnTop();
        }
        facingArrow(center, facing, style.stroke());
    }

    private static void facingArrow(Vec3 center, Direction facing, int color) {
        Vec3 top = center.add(0, 0.52, 0);
        Vec3 start = top.relative(facing, -0.27);
        Vec3 tip = top.relative(facing, 0.39);
        Gizmos.line(start, tip, 0xb0102432, 5).setAlwaysOnTop();
        Gizmos.arrow(start, tip, color, 3).setAlwaysOnTop();
    }
}
