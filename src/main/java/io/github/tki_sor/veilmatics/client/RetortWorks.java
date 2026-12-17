package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.CrystalBedBlock;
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
        boolean growing = CrystalBedBlock.count(s.recipe) > 0;
        if (growing) garden(s, poses, out, camera, near, motion);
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
            if (growing && (s.phase > 0 || s.ejecting)) {
                float tip = 9.61f + (s.ejecting ? 1 : s.phase) * 2.9f;
                LiquidMesh.solid(eye, pose, sink, light, 6.32f, top, 6.82f, 9.68f, tip, 10.18f,
                        0xffc191dc, 0xff9164b9, 0xff564170);
                if (near) LiquidMesh.solid(eye, pose, sink, light, 7.12f, tip, 7.62f, 8.88f, tip + .73f, 9.38f,
                        0xffefcef6, 0xffb38fda, 0xff725282);
            } else if (s.phase > 0 || s.ejecting) {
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
            if (near && (s.recipe & 3) == CrystalRetortBlock.REFLUX) {
                LiquidMesh.solid(eye, pose, sink, light, 12.84f, 6.58f, 3.53f, 13.93f, 6.76f, 4.43f,
                        0xff71c4db, 0xff428399, 0xff255269);
            }
            if (Port.product(s.outlets) == Port.FRONT) {
                if (s.mode == ProcessBuffer.JAMMED)
                    LiquidMesh.solid(eye, pose, sink, light, 5.24f, 3.66f, .58f, 10.76f, 4.53f, 1.43f, s.pilot);
                else if (s.ejecting && near) {
                    float z = motion ? 2.6f - 2.46f * s.time / PowerWindow.TICKS : 1.02f;
                    LiquidMesh.solid(eye, pose, sink, light, 5.86f, 3.74f, z, 10.14f, 4.32f, z + 1.56f,
                            growing ? 0xffe1b2f4 : 0xffbcf6e7, growing ? 0xff9e65be : 0xff56a8af, 0xff2c6170);
                }
            }
        });
        poses.popPose();
    }

    /// The rack meshes and seed cores belong to the chunk. Submit all new
    /// growth for a plant together, only while there is paid work to show.
    private static void garden(VesselRenderer.State s, PoseStack poses, SubmitNodeCollector out,
                               CameraRenderState camera, boolean near, boolean motion) {
        if (s.beds.isEmpty()) return;
        var eye = new SolidView(16 * (camera.pos.x - s.blockPos.getX()),
                16 * (camera.pos.y - s.blockPos.getY()), 16 * (camera.pos.z - s.blockPos.getZ()));
        int ceiling = WorkshopCutaway.ceiling();
        float paid = s.ejecting ? (motion ? 1 - s.time / PowerWindow.TICKS : 1) : s.phase;
        poses.pushPose();
        poses.scale(.0625f, .0625f, .0625f);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, sink) -> {
            int light = s.lightCoords;
            for (var bed : s.beds) {
                if (bed.getY() > ceiling) continue;
                float x = (bed.getX() - s.blockPos.getX()) * 16 + 8;
                float y = (bed.getY() - s.blockPos.getY()) * 16;
                float z = (bed.getZ() - s.blockPos.getZ()) * 16 + 8;
                float tip = y + 7.8f + paid * 3.4f;
                float width = 1.02f + paid * .99f;
                if (near && s.level > 0) {
                    float level = 4.51f + Math.min(1, s.level * 4) * 1.34f;
                    LiquidMesh.solid(eye, pose, sink, light, x - 4.4f, y + 4.51f, z - 5.1f,
                            x + 4.4f, y + level, z + 5.1f, 0xff3e8496, 0xff306073, 0xff234855);
                }
                LiquidMesh.solid(eye, pose, sink, light, x - width, y + 6.42f, z - width,
                        x + width, tip - .67f, z + width, 0xffce95e9, 0xff9357b9, 0xff564170);
                if (!near) continue;
                LiquidMesh.solid(eye, pose, sink, light, x - .78f, tip - .67f, z - .78f,
                        x + .78f, tip, z + .78f, 0xfff2d1fb, 0xffbc8ddd, 0xff61417c);
                for (int sign = -1; sign <= 1; sign += 2)
                    LiquidMesh.solid(eye, pose, sink, light, x + sign * 2.3f - .82f, y + 5.56f, z + sign * 1.28f - .87f,
                            x + sign * 2.3f + .82f, tip - 1.18f, z + sign * 1.28f + .87f,
                            0xffdab8e9, 0xff946bb4, 0xff4d4174);
                float gap = motion && s.ejecting ? (float) Math.sin(s.time * Math.PI / PowerWindow.TICKS) : 0;
                for (int sign = -1; sign <= 1; sign += 2) {
                    float jaw = x + sign * (4.22f + gap * .84f);
                    LiquidMesh.solid(eye, pose, sink, light, jaw - .83f, y + 12.45f, z - 1.3f,
                            jaw + .83f, y + 12.88f, z + 1.3f, 0xffdb9d63, 0xff944b2a, 0xff542c22);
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
