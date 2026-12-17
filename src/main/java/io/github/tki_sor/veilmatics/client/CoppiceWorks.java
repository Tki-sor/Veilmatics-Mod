package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.simulation.CellMotion.eased;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.simulation.Coppice;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;

/// The root trays have no renderers. Only the mill slides one paid length of
/// timber under the knife, with a short cutting and discharge stroke.
final class CoppiceWorks {
    private CoppiceWorks() {}

    static float phase(ProcessBuffer tank, VesselRenderer.State s) {
        float end = s.ejecting ? 1 : Math.clamp((float) tank.joules() / Coppice.JOULES, 0f, 1f);
        if (!s.active || WorkshopMotion.reduced()) return end;
        float slice = (float) Coppice.recentJ(s.recipe) / Coppice.JOULES;
        return Math.max(0, end - slice * (1 - s.time / PowerWindow.TICKS));
    }

    static void submit(VesselRenderer.State s, PoseStack p, SubmitNodeCollector out, CameraRenderState camera) {
        double range = s.blockPos.distToCenterSqr(camera.pos);
        boolean near = range <= 23 * 23;
        boolean moving = s.active && !WorkshopMotion.reduced();
        var eye = SolidView.facing(camera.pos.x - s.blockPos.getX() - .5,
                camera.pos.y - s.blockPos.getY() - .5, camera.pos.z - s.blockPos.getZ() - .5,
                s.facing.getStepX(), s.facing.getStepZ());
        float stroke = s.ejecting && moving ? s.time / PowerWindow.TICKS : 0;
        boolean held = s.mode == ProcessBuffer.JAMMED;
        float piston = 4.8f * (eased(stroke, .02f, .29f) - eased(stroke, .32f, .54f));
        float approach = 4.9f * eased(s.phase, 0, .78f);
        float shift = 4.6f * eased(stroke, .49f, .97f);
        float tail = 11.04f - shift;
        float nose = tail - .42f - approach;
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
            LiquidMesh.solid(eye, pose, sink, light, 1.07f, 8.61f, 1.31f, 2.93f, 9.08f, 2.69f, s.pilot);
            if (s.active && (s.recipe & Coppice.LENS_ACTIVE) != 0) {
                // One paid glow on the common glass, not a renderer per bed.
                float span = moving ? 1.2f + 1.9f * eased(s.time / PowerWindow.TICKS, 0f, 1f) : 2.75f;
                LiquidMesh.solid(eye, pose, sink, 0x00f000f0, 8 - span, 21.35f, 8 - span,
                        8 + span, 23.62f, 8 + span, 0xffe2e6ff, 0xffbba0ff, 0xff7669b4);
            }
            // Sled width follows the paid stroke, not time since the model became visible.
            if (s.phase > 0 && (!s.ejecting || moving)) {
                LiquidMesh.solid(eye, pose, sink, light, 5.33f, 4.26f, nose, 10.67f, 8.47f, tail,
                        0xffa8774c, 0xff795238, 0xff483328);
                LiquidMesh.solid(eye, pose, sink, light, 5.79f, 4.72f, nose - .05f, 10.21f, 8.08f, nose,
                        0xffe1ba7b, 0xffd8a568, 0xffb78755);
                if (near) {
                    LiquidMesh.solid(eye, pose, sink, light, 6.82f, 5.65f, nose - .09f, 9.18f, 7.22f, nose - .05f,
                            0xffc49050, 0xffad7144, 0xff98633f);
                    LiquidMesh.cap(pose, sink, light, 6.04f, 8.50f, nose + .19f, 6.73f, tail - .08f, 0xffc19056);
                    LiquidMesh.cap(pose, sink, light, 8.31f, 8.50f, nose + .27f, 9.21f, tail - .09f, 0xff77472b);
                }
            }
            // The blade travels behind the log, then retracts before the rollers index.
            float y = 9.22f - piston;
            LiquidMesh.solid(eye, pose, sink, light, 4.31f, y, 11.18f, 11.69f, 10.98f, 11.93f,
                    0xffc6d2c7, 0xff839895, 0xff4a6163);
            LiquidMesh.solid(eye, pose, sink, light, 4.2f, y + .68f, 11.075f, 11.8f, y + 1.72f, 12.23f,
                    0xfff0cb8f, 0xffc48750, 0xff83512d);
            if (near) {
                float x = 4.1f + 7.8f * s.phase;
                LiquidMesh.solid(eye, pose, sink, light, x - .62f, 12.12f, 5.36f, x + .62f, 12.72f, 7.09f,
                        0xff9fc695, 0xff568676, 0xff355562);
                float end = 5.07f + 5.55f * s.level;
                if (s.level > 0) LiquidMesh.solid(eye, pose, sink, light, 15.88f, end - .45f, 7.03f, 16.01f, end, 9.18f,
                        0xffa5e4dd, 0xff518aa0, 0xff2c6073);
            }
            if (held) {
                var port = Port.product(s.outlets);
                float x = 8 + 7.45f * port.x, z = 8 + 7.45f * port.z;
                float h = port == Port.UP ? 14 : port == Port.DOWN ? 0 : port == Port.FRONT ? 5.75f : 9.8f;
                LiquidMesh.solid(eye, pose, sink, light, x-.52f, h, z-.52f, x+.52f, h+1.02f, z+.52f, s.pilot);
            }
        });
        p.popPose();
    }
}
