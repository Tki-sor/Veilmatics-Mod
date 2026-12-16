package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.MoonInfuserBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.MoonCycle;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;

/// The armillary, workpiece and eight storage windows are baked. Two short
/// slides enter the focal plane from the trunnions, never through the lens.
final class InfusionWorks {
    private InfusionWorks() {}

    /// Both paths leave the same clearance for the finished plate: the
    /// upgraded drive can go directly from the first stroke to the fourth.
    static float reach(int stage, boolean exchange, float t) {
        float u = CellMotion.eased(t, 0, 1);
        return switch (stage) {
            case 1 -> .78f * u;
            case 2 -> .78f + .22f * u;
            case 3 -> 1 - .22f * u;
            case 4 -> .78f * (1 - u);
            default -> exchange ? CellMotion.eased(1 - Math.abs(2 * t - 1), 0, 1) : 0;
        };
    }

    /// Waiting for moonlight can report FILL_CELL, but never leaves the
    /// collector empty on a productive tick. A real discharge fills it in one step.
    static boolean exchanged(int recipe, int charge) {
        return recipe == MoonInfuserBlock.FILL_CELL && charge == 0
                || recipe == MoonInfuserBlock.DRAW_CELL && charge == MoonCycle.CAPACITY;
    }

    static void submit(VesselRenderer.State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        double distance = s.blockPos.distToCenterSqr(camera.pos);
        if (distance > 56 * 56) return;
        boolean jam = s.mode == ProcessBuffer.JAMMED;
        boolean idle = !s.active && !jam && s.mark > 0 && s.mode != ProcessBuffer.PAUSED;
        boolean close = distance < 28 * 28;
        if (!close && !s.active && !jam) return;
        var eye = SolidView.facing(camera.pos.x - s.blockPos.getX() - .5, camera.pos.y - s.blockPos.getY() - .5,
                camera.pos.z - s.blockPos.getZ() - .5, s.facing.getStepX(), s.facing.getStepZ());
        boolean exchange = s.active && exchanged(s.recipe, (int) s.mark);
        float t = s.active && !WorkshopMotion.reduced() ? s.time / MoonCycle.STEP : 1;
        float travel = close ? reach((int) s.phase, exchange, t) : 0;
        if (!s.active && !jam && !idle && travel == 0) return;
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, switch (s.facing) {
            case EAST -> -90f;
            case WEST -> 90f;
            case SOUTH -> 180f;
            default -> 0f;
        });
        poses.scale(.0625f, .0625f, .0625f);
        poses.translate(-8, 0, -8);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, sink) -> {
            if (jam) stop(eye, pose, sink, s.lightCoords, Port.blocked(s.outlets), s.pilot);
            if (s.active || idle) {
                var lamp = (s.active ? RunLight.WORK : RunLight.IDLE).still();
                for (int i = 0; i < 2; i++) {
                    float x = i == 0 ? .77f : 13.55f;
                    LiquidMesh.solid(eye, pose, sink, s.lightCoords, x, 11.32f, 9.01f,
                            x + 1.68f, 11.6f, 10.52f, lamp);
                }
            }
            if (travel > .01f) {
                slide(eye, pose, sink, s.lightCoords, travel, false);
                slide(eye, pose, sink, s.lightCoords, travel, true);
            }
        });
        poses.popPose();
    }

    private static void slide(SolidView eye, PoseStack.Pose pose, VertexConsumer out, int light, float travel, boolean right) {
        float tip = 2.65f + 2.68f * travel;
        float shoulder = Math.max(2.65f, tip - .92f);
        if (shoulder > 2.65f) {
            LiquidMesh.solid(eye, pose, out, light, right ? 16 - shoulder : 2.65f, 9.91f, 7.31f,
                    right ? 13.35f : shoulder, 10.69f, 8.07f, 0xff92abb2, 0xff4a6671, 0xff213742);
        }
        LiquidMesh.solid(eye, pose, out, light, right ? 16 - tip : shoulder, 9.51f, 7.01f,
                right ? 16 - shoulder : tip, 11.09f, 8.23f, 0xffedba72, 0xffbc7245, 0xff683a2b);
    }

    /// A shared tray can refuse the returned cell on what is normally the
    /// input side. Use the server's chosen face, not a fixed front lamp.
    private static void stop(SolidView eye, PoseStack.Pose pose, VertexConsumer out, int light,
                             Port side, RunLight.Lens lens) {
        switch (side) {
            case FRONT -> {
                for (int i = 0; i < 2; i++) {
                    float x = i == 0 ? 4.19f : 11.1f;
                    LiquidMesh.solid(eye, pose, out, light, x, 4.93f, .54f, x + .71f, 5.45f, 2.42f, lens);
                }
            }
            case REAR -> LiquidMesh.solid(eye, pose, out, light, 6.16f, 4.93f, 14.62f, 9.84f, 5.33f, 15.46f, lens);
            case LEFT, RIGHT -> {
                float x = side == Port.LEFT ? .43f : 14.56f;
                LiquidMesh.solid(eye, pose, out, light, x, 5.25f, 5.15f, x + 1.01f, 5.69f, 7.69f, lens);
            }
            case UP -> LiquidMesh.solid(eye, pose, out, light, 6.45f, 15.94f, 8.99f, 9.55f, 16, 10.47f, lens);
            case DOWN -> {
                for (int i = 0; i < 2; i++) {
                    float x = i == 0 ? .76f : 13.17f;
                    LiquidMesh.solid(eye, pose, out, light, x, 2.4f, .07f, x + 2.07f, 2.87f, .61f, lens);
                }
            }
        }
    }
}
