package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.CrystalRetortBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;

/// The crown looks straight down the seed spindle. At a standstill the crystal
/// keeps its paid size, and the sight glass only shows water still in the vessel.
final class RetortWorks {
    private RetortWorks() {}

    static void submit(VesselRenderer.State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        double range = s.blockPos.distToCenterSqr(camera.pos);
        if (range > 56 * 56) return;
        boolean near = range <= 26 * 26;
        boolean motion = near && s.active && !WorkshopMotion.reduced();
        var eye = SolidView.facing(camera.pos.x - s.blockPos.getX() - .5,
                camera.pos.y - s.blockPos.getY() - .5, camera.pos.z - s.blockPos.getZ() - .5,
                s.facing.getStepX(), s.facing.getStepZ());
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, switch (s.facing) {
            case SOUTH -> 180f;
            case EAST -> -90f;
            case WEST -> 90f;
            default -> 0f;
        });
        poses.scale(.0625f, .0625f, .0625f);
        poses.translate(-8, 0, -8);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, sink) -> {
            int light = s.lightCoords;
            LiquidMesh.solid(eye, pose, sink, light, 1.93f, 6.06f, 3.12f, 3.54f, 6.68f, 4.27f, s.pilot);
            float top = 6.66f + s.level * 2.8f;
            if (s.level > 0) {
                bath(eye, pose, sink, light, 4.08f, 5.69f, 11.92f, 11.31f, top);
                if (near) {
                    bath(eye, pose, sink, light, 5.76f, 4.04f, 10.24f, 5.69f, top);
                    bath(eye, pose, sink, light, 5.76f, 11.31f, 10.24f, 12.96f, top);
                    if (motion) {
                        float d = (float) Math.sin(s.time * Math.PI * 2 / PowerWindow.TICKS) * .31f;
                        LiquidMesh.cap(pose, sink, light, 4.32f + d, top + .025f, 7.23f,
                                4.8f + d, 9.68f, 0xff83cde1);
                        LiquidMesh.cap(pose, sink, light, 10.9f, top + .025f, 8.76f + d,
                                11.48f, 10.54f + d, 0xff72b6c4);
                    }
                }
            }
            if (s.phase > 0 || s.ejecting) {
                float end = s.ejecting ? 1 : s.phase;
                float p = motion ? s.time / PowerWindow.TICKS : 0;
                float r = .77f + 2.13f * end;
                float open = s.ejecting ? 1 - p : Math.max(0, (end - .6f) / .4f);
                float h = 9.7f + 1.26f * end - (s.ejecting ? 1.05f * p : 0);
                if (near) {
                    LiquidMesh.solid(eye, pose, sink, light, 7.36f, top, 7.86f, 8.64f, h, 9.14f,
                            0xffdbb9eb, 0xff976eb9, 0xff5d4d86);
                    wafer(eye, pose, sink, light, h, r, open * .65f);
                }
                wafer(eye, pose, sink, light, h + .37f + open * .87f, r, -open * .65f);
            }
            if (near && (s.recipe & ~CrystalRetortBlock.CUT) == CrystalRetortBlock.REFLUX) {
                LiquidMesh.solid(eye, pose, sink, light, 12.84f, 6.58f, 3.53f, 13.93f, 6.76f, 4.43f,
                        0xff71c4db, 0xff428399, 0xff255269);
            }
            if (Port.product(s.outlets) == Port.FRONT) {
                if (s.mode == ProcessBuffer.JAMMED)
                    LiquidMesh.solid(eye, pose, sink, light, 5.24f, 3.66f, .58f, 10.76f, 4.53f, 1.43f, s.pilot);
                else if (s.ejecting && near) {
                    float z = motion ? 2.6f - 2.46f * s.time / PowerWindow.TICKS : 1.02f;
                    LiquidMesh.solid(eye, pose, sink, light, 5.86f, 3.74f, z, 10.14f, 4.32f, z + 1.56f,
                            0xffbcf6e7, 0xff56a8af, 0xff2c6170);
                }
            }
        });
        poses.popPose();
    }

    private static void bath(SolidView eye, PoseStack.Pose pose, VertexConsumer sink, int light,
                             float x, float z, float right, float back, float height) {
        LiquidMesh.solid(eye, pose, sink, light, x, 6.14f, z, right, height, back,
                0xff458ea5, 0xff316d86, 0xff1e4b61);
    }

    private static void wafer(SolidView eye, PoseStack.Pose pose, VertexConsumer sink, int light,
                              float y, float r, float offset) {
        float x = 8 + offset;
        float z = 8.5f - offset;
        LiquidMesh.solid(eye, pose, sink, light, x - r, y, z - r * .78f, x + r, y + .34f, z + r * .78f,
                0xff95deda, 0xff498e9f, 0xff31657f);
        LiquidMesh.cap(pose, sink, light, x - r * .77f, y + .35f, z - r * .71f,
                x - r * .55f, z + r * .65f, 0xffddf9e8);
    }
}
