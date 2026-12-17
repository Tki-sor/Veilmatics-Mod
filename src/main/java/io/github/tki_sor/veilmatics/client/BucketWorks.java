package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.*;
import static io.github.tki_sor.veilmatics.server.BucketDockBlock.*;
import static io.github.tki_sor.veilmatics.simulation.CellMotion.eased;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;

/// The approach and departure rails are baked. The cradle tips into the
/// forward drain; the fill head stays above the centre of the track.
final class BucketWorks {
    private BucketWorks() {}

    static void read(ProcessBuffer tank, VesselRenderer.State s) {
        s.recipe = tank.recipe();
        s.ejecting = (s.recipe & PAID) != 0;
        if (!s.active && (s.ejecting || (s.recipe & ON_RAIL) != 0)) s.recipe &= ON_RAIL;
        float end = s.ejecting ? 1 : Math.min(1, (float)tank.joules() / workJ(s.recipe));
        float start = Math.clamp(tank.assemblyTicks() * .01f, 0, end);
        s.phase = s.active && !WorkshopMotion.reduced() ? start + (end - start) * s.time / PowerWindow.TICKS : end;
    }

    static void submit(VesselRenderer.State s, PoseStack p, SubmitNodeCollector out, CameraRenderState camera) {
        boolean near = s.blockPos.distToCenterSqr(camera.pos) <= 25 * 25;
        var eye = SolidView.facing(camera.pos.x - s.blockPos.getX() - .5,
                camera.pos.y - s.blockPos.getY() - .5, camera.pos.z - s.blockPos.getZ() - .5,
                s.facing.getStepX(), s.facing.getStepZ());
        int light = s.lightCoords;
        boolean fill = (s.recipe & FILL) != 0;
        boolean bulk = large(s.recipe);
        boolean loaded = (s.recipe & (FILL | POUR)) != 0;
        float t = s.phase;
        float seat = fill ? 8 : 5.6f;
        // A rail head both takes and returns its vessel through the stop it
        // faces. A side-mounted head crosses the low lip, not the filling mast.
        var exit = Port.product(s.outlets);
        boolean rail = (s.recipe & ON_RAIL) != 0;
        boolean lateral = rail && exit.x != 0;
        float throat = rail && exit == Port.REAR ? 13.8f : 2.2f;
        float in = rail ? throat : 13.8f;
        float slide = lateral ? 1 - eased(t, 0, .11f) + eased(t, .89f, 1) : 0;
        float z = in + (seat - in) * eased(t, lateral ? .09f : 0, .25f)
                + (throat - seat) * eased(t, .78f, lateral ? .91f : 1);
        float x = 8.5f + (exit.x < 0 ? -6.13f : 5.13f) * slide;
        float y = 10.55f + (lateral ? .85f * (1 - eased(z, 4.65f, 5.55f)) : 0);
        float tilt = fill ? 0 : -90 * (eased(t, .26f, .59f) - eased(t, .61f, .77f));
        float level = fill ? eased(t, .31f, .71f) : 1 - eased(t, .3f, .59f);
        // No water suspended midair after a power cut or a failed reservation.
        boolean stream = loaded && s.active && level > .005f && level < .995f;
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
        out.submitCustomGeometry(p, RenderTypes.entitySolid(SPRITE), (pose, sink) -> {
            solid(eye, pose, sink, light, 12.45f,11.78f,7.24f,14.55f,12.4f,8.76f, s.pilot);
            if (lateral && near) {
                float start = exit.x < 0 ? .22f : 6, stop = exit.x < 0 ? 10.7f : 15.78f;
                solid(eye,pose,sink,light,start,7.22f,.74f,stop,7.69f,1.42f,0xffb98757,0xff845634,0xff563826);
                solid(eye,pose,sink,light,start,7.22f,2.68f,stop,7.69f,3.31f,0xffb98757,0xff845634,0xff563826);
            }
            if (!loaded) return;
            if (near) {
                // Twin bronze journals follow the sliding axle.
                solid(eye, pose, sink, light, 4.68f,7.14f,z-1.75f,5.84f,9.1f,z+.49f,0xffdfaa72,0xffa36744,0xff693f2c);
                solid(eye, pose, sink, light, 11.09f,7.14f,z-1.75f,11.87f,9.1f,z+.49f,0xffdfaa72,0xffa36744,0xff693f2c);
            }
            if (stream) {
                if (fill) solid(eye, pose, sink, light, 8.14f,7.64f,7.65f,8.86f,12.56f,8.35f,
                        0xff9fdfea,0xff62b2cf,0xff4489af);
                else solid(eye, pose, sink, light, 7.53f,6.57f,3.46f,9.47f,10.52f,3.9f,
                        0xff9fdfea,0xff62b2cf,0xff4489af);
            }
        });
        if (loaded) {
            float lip = z - 1.8f;
            p.translate(x,y,lip);
            p.rotateDegrees(Axis.XP, tilt);
            var local = eye.relativeTo(x,y,lip).pitched(tilt);
            out.submitCustomGeometry(p, RenderTypes.entitySolid(SPRITE), (pose, sink) -> {
                if (bulk) {
                    solid(local,pose,sink,light,-2.17f,-3.54f,-.09f,2.17f,-.25f,3.69f,0xff4e7480,0xff284350,0xff203341);
                    int metal = 0xffbc784d;
                    solid(local,pose,sink,light,-2.23f,-.55f,-.15f,2.23f,-.06f,3.75f,0xffedb774,metal,0xff825033);
                    solid(local,pose,sink,light,-.86f,-.07f,1.18f,.86f,.33f,2.42f,0xff182c35,metal,0xff754c32);
                    if (near) {
                        solid(local,pose,sink,light,-2.23f,-3.32f,-.15f,2.23f,-2.96f,3.75f,metal,0xff995f40,0xff693e2e);
                        solid(local,pose,sink,light,-.98f,-2.96f,-.16f,.98f,-.55f,3.76f,0xff2a4550,0xff18323c,0xff162a33);
                    }
                    if (level > 0) {
                        solid(local,pose,sink,light,-.87f,-2.9f,-.18f,.87f,-2.9f+2.29f*level,3.78f,
                                0xff9fdfea,0xff59aacb,0xff438bad);
                        cap(pose,sink,light,-.73f,.34f,1.28f,.73f,2.32f,0xff539fc7);
                    }
                    return;
                }
                solid(local,pose,sink,light,-1.77f,-3.46f,.28f,1.77f,-2.95f,3.3f,0xff354750,0xff71848b,0xff48565a);
                if (!near) {
                    solid(local,pose,sink,light,-1.93f,-3,.1f,1.93f,0,3.53f,
                            level > .4f ? 0xff529fc2 : 0xff314754,0xffa1b2b6,0xff6b8790);
                    return;
                }
                int rim = 0xffd0ded8, side = 0xff9eb1b4, shade = 0xff72858a;
                solid(local,pose,sink,light,-1.95f,-3.05f,.05f,1.95f,0,.45f,rim,side,shade);
                solid(local,pose,sink,light,-1.95f,-3.05f,3.15f,1.95f,0,3.55f,rim,side,shade);
                solid(local,pose,sink,light,-1.95f,-3.05f,.45f,-1.56f,0,3.15f,rim,side,shade);
                solid(local,pose,sink,light,1.56f,-3.05f,.45f,1.95f,0,3.15f,rim,side,shade);
                solid(local,pose,sink,light,-1.37f,-1.8f,-.02f,1.37f,-1.39f,.06f,0xffbc875b,0xff976241,0xff744327);
                if (level > 0)
                    cap(pose,sink,light,-1.57f,-2.93f + 2.78f * level,.445f,1.57f,3.155f,0xff539fc7);
            });
        }
        p.popPose();
    }
}
