package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.simulation.CellMotion.eased;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.PlatingBathBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;

/// The yoke carries one blank down between fixed anodes. The meniscus travels
/// over the face as the coated circuit comes back out, leaving the drive clear.
final class PlatingWorks {
    private PlatingWorks() {}

    static float phase(ProcessBuffer tank, VesselRenderer.State s) {
        float end = s.ejecting ? 1 : Math.min(1, (float) tank.joules() / PlatingBathBlock.WORK_J);
        if (!s.active || WorkshopMotion.reduced()) return end;
        float start = Math.clamp(tank.assemblyTicks() * .01f, 0, end);
        return start + (end - start) * s.time / PowerWindow.TICKS;
    }

    static void submit(VesselRenderer.State s, PoseStack p, SubmitNodeCollector out, CameraRenderState camera) {
        double range = s.blockPos.distToCenterSqr(camera.pos);
        boolean near = range <= 26 * 26;
        boolean moving = s.active && !WorkshopMotion.reduced();
        var eye = SolidView.facing(camera.pos.x - s.blockPos.getX() - .5,
                camera.pos.y - s.blockPos.getY() - .5, camera.pos.z - s.blockPos.getZ() - .5,
                s.facing.getStepX(), s.facing.getStepZ());
        boolean loaded = (s.recipe & PlatingBathBlock.FILM) != 0;
        float dip = loaded ? eased(s.phase, .04f, .34f) - eased(s.phase, .59f, .875f) : 0;
        float head = 12.50f - 4.93f * dip;
        int light = s.lightCoords;
        var layer = RenderTypes.entitySolid(LiquidMesh.SPRITE);
        p.pushPose();
        p.translate(.5f, 0, .5f);
        p.rotateDegrees(Axis.YP, switch (s.facing) {
            case SOUTH -> 180f;
            case EAST -> -90f;
            case WEST -> 90f;
            default -> 0f;
        });
        p.scale(.0625f, .0625f, .0625f);
        p.translate(-8, 0, -8);
        out.submitCustomGeometry(p, layer, (pose, sink) -> {
            LiquidMesh.solid(eye, pose, sink, light, 1.55f, 7.90f, 3.72f, 3.09f, 8.12f, 5.84f, s.pilot);
            if (s.level > 0) {
                /// The shallow working basin fills first. The front sight glass
                /// includes the reserve below the casting and never invents water.
                float fill = Math.min(1, s.level * ProcessWater.CAPACITY_MB / PlatingBathBlock.WATER_MB);
                float top = 3.31f + 3.12f * fill;
                LiquidMesh.solid(eye, pose, sink, light, 3.78f, 3.30f, 3.17f, 12.22f, top, 12.83f,
                        0xff447f93, 0xff2c6379, 0xff204b59);
                if (near) {
                    LiquidMesh.solid(eye, pose, sink, light, 12.18f, 4.03f, 1.08f, 13.35f, 4.03f + s.level*2.21f, 1.16f,
                            0xffb7e5ec, 0xff609dbb, 0xff438099);
                    if (moving && dip > 0) {
                        float wave = (float) Math.sin(s.phase * 10 * Math.PI) * .46f * dip;
                        LiquidMesh.cap(pose, sink, light, 4.31f, top+.016f, 4.9f+wave, 6.94f, 5.24f+wave, 0xff89c3ce);
                        LiquidMesh.cap(pose, sink, light, 9.83f, top+.016f, 10.91f-wave, 11.49f, 11.12f-wave, 0xff74b0bd);
                    }
                }
            }
            LiquidMesh.solid(eye, pose, sink, light, 2.59f,head,7.91f,13.41f,head+1.05f,9.77f,
                    0xff93b8be,0xff527480,0xff2a4452);
            if (near) {
                for (int sign = -1; sign <= 1; sign += 2) {
                    float x = 8 + sign * 2.52f;
                    LiquidMesh.solid(eye, pose, sink, light, x-.58f,head-.45f,7.47f,x+.58f,head+1.22f,9.26f,
                            0xffeebc76,0xffa5603b,0xff653b2b);
                }
            }
            if (s.mode == ProcessBuffer.JAMMED || s.ejecting) outlet(s, eye, pose, sink);
        });
        if (loaded && (!s.ejecting || s.phase < .93f)) {
            p.translate(8, head, 8.39f);
            p.rotateDegrees(Axis.XP, 48);
            var local = eye.relativeTo(8, head, 8.39f).pitched(48);
            out.submitCustomGeometry(p, layer, (pose, sink) -> {
                LiquidMesh.solid(local, pose, sink, light, -3.09f,-4.77f,-.21f,3.09f,.12f,.21f,
                        0xffd9eee3,0xff80c6c8,0xff466378);
                if (!near) return;
                float film = eased(s.phase, .36f, .73f);
                if (film <= 0) return;
                for (int sign = -1; sign <= 1; sign += 2) {
                    float x = sign * 1.51f;
                    LiquidMesh.solid(local, pose, sink, light, x-.28f,-4.48f,-.30f,x+.28f,-4.48f+3.88f*film,-.21f,
                            0xfff2c17e,0xffae673e,0xff573c2b);
                }
                if (film > .59f) {
                    LiquidMesh.solid(local, pose, sink, light, -1.23f,-2.6f,-.30f,1.23f,-2.1f,-.21f,
                            0xfff2c17e,0xffae673e,0xff573c2b);
                    LiquidMesh.solid(local, pose, sink, light, -.86f,-3.19f,-.44f,.86f,-1.5f,-.30f,
                            0xff365460,0xff263648,0xff141f2c);
                }
            });
        }
        p.popPose();
    }

    /// A remapped outlet never reports a jam on the default chute.
    private static void outlet(VesselRenderer.State s, SolidView eye, PoseStack.Pose pose, VertexConsumer sink) {
        var side = Port.product(s.outlets);
        if (side != Port.FRONT) {
            if (s.mode == ProcessBuffer.JAMMED) {
                float x = 8 + 7.45f * side.x, z = side == Port.UP ? 11.62f : 8 + 7.45f * side.z;
                float y = side == Port.UP ? 15.04f : side == Port.DOWN ? -.06f : 2.88f;
                LiquidMesh.solid(eye, pose, sink, s.lightCoords, x-.48f, y, z-.48f, x+.48f, y+.34f, z+.48f, s.pilot);
            }
            return;
        }
        if (s.mode == ProcessBuffer.JAMMED) {
            LiquidMesh.solid(eye, pose, sink, s.lightCoords, 5.52f,4.56f,.44f,10.48f,4.99f,1.17f,s.pilot);
        } else if (s.phase >= .93f) {
            float z = .94f - .92f * eased(s.phase, .93f, 1);
            LiquidMesh.solid(eye, pose, sink, s.lightCoords, 5.81f,4.56f,z,10.19f,4.94f,1.2f,
                    0xffa7e8cf,0xff539d9a,0xff315862);
        }
    }
}
