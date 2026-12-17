package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.*;
import static io.github.tki_sor.veilmatics.server.OpticalPolisherBlock.*;
import static io.github.tki_sor.veilmatics.simulation.CellMotion.eased;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.process.LapFace;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;

/// One geometry submission: an offset pressure shoe and two or four pieces
/// on the lap. The case, ring, cantilever and drive are all baked.
final class PolisherWorks {
    private PolisherWorks() {}

    static void read(ProcessBuffer tank, VesselRenderer.State s) {
        s.level = Math.min(1, (float)tank.waterMb() / WATER_MB);
        s.recipe = tank.recipe();
        boolean paid = (s.recipe & PAID) != 0;
        s.ejecting = paid && s.active;
        if (paid && !s.active || !s.active && tank.joules() == 0) s.recipe = 0;
        float end = s.ejecting ? 1 : Math.min(1, (float)tank.joules() / WORK_J);
        float start = Math.clamp(tank.assemblyTicks() * .01f, 0, end);
        s.phase = s.active && !WorkshopMotion.reduced() ? start + (end - start) * s.time / PowerWindow.TICKS : end;
    }

    static void submit(VesselRenderer.State s, PoseStack p, SubmitNodeCollector out, CameraRenderState camera) {
        boolean near = s.blockPos.distToCenterSqr(camera.pos) <= 27 * 27;
        var eye = SolidView.facing(camera.pos.x - s.blockPos.getX() - .5,
                camera.pos.y - s.blockPos.getY() - .5, camera.pos.z - s.blockPos.getZ() - .5,
                s.facing.getStepX(), s.facing.getStepZ());
        int count = blanks(s.recipe);
        float dip = count == 0 ? 0 : eased(s.phase, 0, .1f) - eased(s.phase, .88f, .985f);
        float shoe = 9.08f - .39f * dip;
        int light = s.lightCoords;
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
            solid(eye, pose, sink, light, 11.85f,8.7f,13.47f,14.25f,8.98f,14.72f, s.pilot);
            if (s.level > 0 && near) {
                float edge = 5.1f * s.level;
                cap(pose, sink, light, 8-edge,8.155f,6.51f,8+edge,7.49f,0xff407b90);
                cap(pose, sink, light, 7.45f,8.16f,7-edge,8.55f,7+edge,0xff427f91);
            }
            solid(eye, pose, sink, light, 6.24f,shoe,5.26f,9.76f,9.38f,8.74f,
                    0xff788995,0xff45616b,0xff233743);
            solid(eye, pose, sink, light, 8.5f,shoe,6.45f,12.91f,shoe+.58f,7.61f,
                    0xffd49462,0xff995639,0xff633e2a);
            if (count == 0) return;
            double turn = Math.toRadians(LapFace.rotation(s.phase));
            float dx = 3.63f * (float)Math.cos(turn), dz = 3.63f * (float)Math.sin(turn);
            int tint = LapFace.finish(s.phase);
            for (int i = 0; i < count; i++) {
                float x = 8 + dx, z = 7 + dz;
                if (near) {
                    solid(eye, pose, sink, light, x-1.16f,8.18f,z-.86f,x+1.16f,8.67f,z+.86f,
                            tint,0xff47767c,0xff234552);
                    cap(pose, sink, light,x-.79f,8.66f,z-1.11f,x+.79f,z+1.11f,tint);
                    cap(pose, sink, light,x-.71f,8.69f,z-.65f,x+.12f,z-.24f,0xffe9fbeb);
                } else {
                    cap(pose, sink, light,x-1.03f,8.67f,z-1.03f,x+1.03f,z+1.03f,tint);
                }
                if (count == 4) {
                    float next = -dz;
                    dz = dx; dx = next;
                } else {
                    dx = -dx; dz = -dz;
                }
            }
        });
        p.popPose();
    }
}
