package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.*;
import static io.github.tki_sor.veilmatics.simulation.GlassRun.*;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.AnnealingRollBlock;
import io.github.tki_sor.veilmatics.server.GlassKilnBlock;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.WindingHeadBlock;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/// The kiln owns the whole pour. A roller never ticks or sends its own
/// animation, and only a paid run can leave a sheet across the worktops.
final class GlassWorks {
    private GlassWorks() {}

    private static Direction leg(int shape, int i) {
        return Direction.from2DDataValue(heading(shape, i));
    }

    private static @Nullable BlockPos intact(Level level, BlockPos home, int shape) {
        int n = rollers(shape);
        if (n == 0) return home;
        var p = home.mutable();
        for (int i = 0; i < n; i++) {
            var state = PowerCableBlock.loaded(level, p.move(leg(shape, i)));
            if (state == null || !(state.getBlock() instanceof AnnealingRollBlock)
                    || state.getValue(AnnealingRollBlock.FACING) != leg(shape, i + 1)) return null;
        }
        return p.immutable();
    }

    static void extract(ProcessBuffer tank, VesselRenderer.State s, Level level) {
        s.formingHead = null;
        s.formingEnd = null;
        s.recipe = tank.recipe();
        s.outlets = tank.getBlockState().getValue(GlassKilnBlock.THROAT);
        boolean done = (s.recipe & GlassKilnBlock.PAID) != 0;
        s.ejecting = done && s.active;
        if (done && !s.active) s.recipe = 0;
        float end = s.ejecting ? 1 : Math.clamp((float) tank.joules() / WORK_J, 0, 1);
        float start = Math.clamp(tank.assemblyTicks() * .01f, 0, end);
        s.phase = s.active && !WorkshopMotion.reduced()
                ? start + (end - start) * s.time / PowerWindow.TICKS : end;
        if (s.phase < .24f) return;
        var endRoll = intact(level, s.blockPos, s.recipe);
        if (endRoll == null) {
            // A dismantled corner must not draw into bare air or a missing chunk.
            s.phase = 0;
            s.active = s.ejecting = false;
            s.pilot = RunLight.OFF.still();
            return;
        }
        if (!s.active || !tubes(s.recipe) || s.phase < GlassWinderWorks.starts(rollers(s.recipe))) return;
        var outlet = leg(s.recipe, rollers(s.recipe));
        for (var side : Direction.values()) {
            if (side == outlet) continue;
            var head = PowerCableBlock.loaded(level, endRoll.relative(side));
            if (head == null || !(head.getBlock() instanceof WindingHeadBlock)
                    || head.getValue(WindingHeadBlock.FACING) != side.getOpposite()) continue;
            if (s.formingHead != null) {
                s.formingHead = null; // duplicate winding heads cannot produce a glass pipe
                return;
            }
            s.formingEnd = endRoll;
            s.formingHead = side;
        }
    }

    static void submit(VesselRenderer.State s, PoseStack matrices, SubmitNodeCollector out, CameraRenderState camera) {
        boolean near = s.blockPos.distToCenterSqr(camera.pos) <= 30 * 30;
        double dx = camera.pos.x - s.blockPos.getX() - .5;
        double dy = camera.pos.y - s.blockPos.getY() - .5;
        double dz = camera.pos.z - s.blockPos.getZ() - .5;
        var eye = SolidView.facing(dx, dy, dz, s.facing.getStepX(), s.facing.getStepZ());
        int light = s.lightCoords;
        int hot = LightCoordsUtil.lightCoordsWithEmission(light, s.active ? 10 : 0);
        int count = rollers(s.recipe);
        var layer = RenderTypes.entitySolid(SPRITE);
        matrices.pushPose();
        matrices.scale(.0625f, .0625f, .0625f);
        boolean winding = s.formingHead != null && s.formingEnd != null;
        if (count > 0 && s.phase > .24f && s.phase < 1)
            out.submitCustomGeometry(matrices, layer,
                    (pose, sink) -> run(pose, sink, s.recipe, count, s.phase, light, hot, near, winding));
        if (winding) GlassWinderWorks.submit(s, matrices, out, leg(s.recipe, count), light);
        if (s.phase >= .24f && ((s.recipe & MOLD) != 0 || count > 0 && s.phase < .56f)) {
            // The throat and its moving glass follow the *product* face, independently
            // of the fixed operator side. A vertical mold casts through a punch or chute.
            int throat = s.outlets & 7;
            Direction face = switch(throat) {
                case 1 -> s.facing.getClockWise(); case 2 -> s.facing.getOpposite();
                case 3 -> s.facing.getCounterClockWise(); default -> s.facing;
            };
            matrices.pushPose();
            matrices.translate(8,0,8);
            matrices.rotateDegrees(Axis.YP,switch(face) {
                case SOUTH -> 180f; case EAST -> -90f; case WEST -> 90f; default -> 0f;
            });
            matrices.translate(-8,0,-8);
            var outletEye = SolidView.facing(dx,dy,dz,face.getStepX(),face.getStepZ());
            out.submitCustomGeometry(matrices, layer, (pose,sink)->{
                int molten = s.active ? 0xffffb660 : 0xff9a5634;
                if (count > 0) {
                    solid(outletEye,pose,sink,hot,5.25f,7.06f,0,10.75f,7.78f,2.03f,
                            molten,0xffc76637,0xff783729);
                } else for (int i=0;i<BLOCKS;i++) {
                    float cooled = Math.clamp((s.phase-.25f-i*.16f)*8,0,1);
                    if (cooled<=0) continue;
                    float x=5.18f+i*1.44f;
                    float y0=throat==4?15.0f : throat==5?-.05f-.54f*cooled : 5.77f;
                    float z0=throat>=4?6.84f : 1.87f-1.75f*cooled;
                    solid(outletEye,pose,sink,light,x,y0,z0,x+1.22f,
                            throat==4?15.15f+.82f*cooled:throat==5?.15f:y0+1.21f,
                            throat>=4?9.12f:1.95f,cooled<1?molten:0xffbeede3,0xff6199a2,0xff315862);
                }
            });
            matrices.popPose();
        }
        matrices.translate(8, 0, 8);
        matrices.rotateDegrees(Axis.YP, switch (s.facing) {
            case SOUTH -> 180f;
            case EAST -> -90f;
            case WEST -> 90f;
            default -> 0f;
        });
        matrices.translate(-8, 0, -8);
        out.submitCustomGeometry(matrices, layer, (pose, sink) -> {
            solid(eye, pose, sink, light, 5.6f, 12.05f, 3.64f, 10.4f, 12.62f, 4.05f, s.pilot);
            if (s.phase <= 0 || (s.recipe & (SHEET | MOLD)) == 0) return;
            float amount = Math.min(1, s.phase * 4) * Math.min(1, 4 * (1 - s.phase));
            if (amount <= 0) return;
            float depth = 15.05f + .31f * amount;
            int top = s.active ? 0xffffb660 : 0xff9a5634;
            solid(eye, pose, sink, hot, 5.20f, 14.99f, 6.26f, 10.80f, depth, 11.72f,
                    top, 0xffbd6137, 0xff663227);
            if (near && eye.y() > depth) {
                float glint = 6.65f + 3.96f * amount;
                cap(pose, sink, hot, 5.96f, depth + .03f, glint, 9.16f, glint + .38f,
                        s.active ? 0xffffe2a0 : 0xffbf8352);
            }
        });
        matrices.popPose();
    }

    /// One continuous strip. Entry and exit tangents are exactly parallel
    /// to the neighboring legs, even around two successive 90-degree bends.
    private static void run(PoseStack.Pose pose, VertexConsumer sink, int shape, int count, float phase,
                            int light, int hot, boolean near, boolean winding) {
        float head = count * (phase - .24f) / .44f;
        float tail = count * (phase - .56f) / .44f;
        float x = 8, z = 8;
        for (int i = 0; i < count && i < head; i++) {
            var in = leg(shape, i);
            var out = leg(shape, i + 1);
            x += 16 * in.getStepX();
            z += 16 * in.getStepZ();
            if (tail >= i + 1) continue;
            int steps = in == out ? 1 : near ? 5 : 2;
            float start = Math.max(0, tail - i);
            float stop = Math.min(winding && i == count-1 ? GlassWinderWorks.SHOULDER : 1, head - i);
            if (stop <= start) continue;
            float from = i + start;
            float heat = (phase - .56f) * .45f;
            int previous = color(from / count + heat);
            int illumination = from / count < .46f ? hot : light;
            float lx = 0, lz = 0, rx = 0, rz = 0;
            for (int j = 0; j <= steps; j++) {
                float t = start + (stop - start) * j / steps, t0 = 1 - t;
                float cx = x + 8 * (out.getStepX() * t * t - in.getStepX() * t0 * t0);
                float cz = z + 8 * (out.getStepZ() * t * t - in.getStepZ() * t0 * t0);
                float fx = in.getStepX() * t0 + out.getStepX() * t;
                float fz = in.getStepZ() * t0 + out.getStepZ() * t;
                float width = tubes(shape) && i == count - 1 ? 1.45f : 2.75f;
                float factor = steps == 1 ? width : width / (float) Math.sqrt(fx * fx + fz * fz);
                float dx = factor * fz, dz = -factor * fx;
                if (j > 0) {
                    float u = (i + t) / count;
                    int c = color(u + (phase - .56f) * .45f);
                    int glow = u < .46f ? hot : light;
                    point(pose, sink, illumination, lx, lz, previous);
                    point(pose, sink, illumination, rx, rz, previous);
                    point(pose, sink, glow, cx - dx, cz - dz, c);
                    point(pose, sink, glow, cx + dx, cz + dz, c);
                    if (near) {
                        scores(pose, sink, glow, tubes(shape) && i == count - 1, from, i + t, head, tail, lx, lz, rx, rz,
                                cx + dx, cz + dz, cx - dx, cz - dz);
                        wall(pose, sink, glow, lx, lz, cx + dx, cz + dz, c);
                        wall(pose, sink, glow, cx - dx, cz - dz, rx, rz, c);
                    }
                    from = i + t;
                    previous = c;
                    illumination = glow;
                }
                lx = cx + dx; lz = cz + dz;
                rx = cx - dx; rz = cz - dz;
            }
        }
    }

    /// A continuous ribbon carries seven travelling score marks. Clip each
    /// mark to a single facet, so it cannot jump a bend or overlap the
    /// preceding mark on short, single-roller runs.
    private static void scores(PoseStack.Pose pose, VertexConsumer sink, int light, boolean banded,
                               float lo, float hi, float head, float tail,
                               float ax, float az, float bx, float bz,
                               float cx, float cz, float dx, float dz) {
        if (hi <= lo) return;
        float step = (head - tail) / PLATES;
        int k = Math.max(1, (int) ((lo - tail) / step) + 1);
        for (; k < PLATES; k++) {
            float mark = tail + step * k;
            if (mark > hi) break;
            float t = Math.clamp((mark - lo) / (hi - lo), 0, 1);
            float width = (banded ? .06f : .018f) / (hi - lo);
            float a = Math.max(0, t - width);
            float b = Math.min(1, t + width);
            score(pose, sink, light, banded ? 0xffbd885b : 0xfffff3ca, ax, az, cx, cz, a);
            score(pose, sink, light, banded ? 0xffbd885b : 0xfffff3ca, bx, bz, dx, dz, a);
            score(pose, sink, light, banded ? 0xffbd885b : 0xfffff3ca, bx, bz, dx, dz, b);
            score(pose, sink, light, banded ? 0xffbd885b : 0xfffff3ca, ax, az, cx, cz, b);
        }
    }

    private static void score(PoseStack.Pose pose, VertexConsumer out, int light, int color,
                              float x, float z, float endX, float endZ, float t) {
        out.addVertex(pose,x + (endX - x) * t,7.82f,z + (endZ - z) * t)
                .setColor(color).setUv(WHITE,WHITE).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose,0,1,0);
    }

    private static int color(float fraction) {
        if (fraction < .22f) return 0xffffb660;
        if (fraction < .40f) return 0xffd9915a;
        if (fraction < .56f) return 0xffc9ac81;
        if (fraction < .74f) return 0xff93bcb7;
        return 0xff9bded8;
    }

    private static void point(PoseStack.Pose pose, VertexConsumer out, int light, float x, float z, int c) {
        out.addVertex(pose,x,7.78f,z).setColor(c).setUv(WHITE,WHITE).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose,0,1,0);
    }

    private static void wall(PoseStack.Pose pose, VertexConsumer out, int light,
                             float x0, float z0, float x1, float z1, int c) {
        int tone = 0xff000000 | (c & 0x00fefefe) >>> 1;
        for (int i = 0; i < 4; i++)
            out.addVertex(pose,i == 0 || i == 3 ? x0 : x1,i < 2 ? 7.78f : 7.06f,i == 0 || i == 3 ? z0 : z1)
                    .setColor(tone).setUv(WHITE,WHITE).setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(light).setNormal(pose,0,1,0);
    }
}
