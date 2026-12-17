package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.*;
import static io.github.tki_sor.veilmatics.simulation.CellMotion.eased;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.client.process.LapFace;
import io.github.tki_sor.veilmatics.server.OpticalPolisherBlock;
import io.github.tki_sor.veilmatics.server.OpticalSpindleBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;

/// Pays no client attention to neighbouring machines. The individual
/// spindle's received cut advances its own orbit, blank finish and pressure shoe.
final class OpticalSpindleWorks {
    private static final double DETAIL_RANGE = 24 * 24;
    private OpticalSpindleWorks() {}

    static void read(ProcessBuffer tank, VesselRenderer.State s) {
        int recipe = tank.recipe();
        boolean paid = (recipe & OpticalSpindleBlock.PAID) != 0;
        s.ejecting = paid && s.active;
        // The shared head owns the energy; this spindle only gets a paid cut percentage.
        s.recipe = s.active || !paid && tank.assemblyTicks() > 0 ? recipe : 0;
        float end = paid ? 1 : Math.clamp(tank.assemblyTicks() * .01f, 0, 1);
        float start = Math.max(0, end - PowerWindow.TICKS / (float) OpticalPolisherBlock.CYCLE);
        boolean moving = s.active && !WorkshopMotion.reduced();
        s.phase = !paid && moving ? start + (end - start) * s.time / PowerWindow.TICKS : end;
        s.mark = s.ejecting && moving ? s.time / PowerWindow.TICKS : 0;
    }

    static void submit(VesselRenderer.State s, PoseStack p, SubmitNodeCollector out, CameraRenderState camera) {
        var eye = SolidView.facing(camera.pos.x-s.blockPos.getX()-.5, camera.pos.y-s.blockPos.getY()-.5,
                camera.pos.z-s.blockPos.getZ()-.5, s.facing.getStepX(), s.facing.getStepZ());
        int count = OpticalPolisherBlock.blanks(s.recipe);
        boolean detail = count > 0 && s.blockPos.distToCenterSqr(camera.pos) <= DETAIL_RANGE;
        float dip = count == 0 ? 0 : eased(s.phase, .05f, .19f) - eased(s.phase, .82f, .98f);
        float lift = 8.97f - .25f * dip;
        p.pushPose();
        p.translate(.5f, 0, .5f);
        p.rotateDegrees(Axis.YP, switch (s.facing) {
            case SOUTH -> 180; case EAST -> -90; case WEST -> 90; default -> 0;
        });
        p.scale(.0625f,.0625f,.0625f);
        p.translate(-8,0,-8);
        int light = s.lightCoords;
        out.submitCustomGeometry(p, RenderTypes.entitySolid(SPRITE), (pose, sink) -> {
            solid(eye,pose,sink,light,10.37f,6.95f,12.02f,11.32f,7.1f,12.55f,s.pilot);
            // The narrow eccentric shoe is aligned to the short copper bridge from the drive tower.
            solid(eye,pose,sink,light,4.7f,lift+.31f,4.1f,6.8f,lift+.74f,5.2f,
                    0xff7799a6,0xff36515f,0xff26414b);
            solid(eye,pose,sink,light,6.11f,lift+.2f,4.37f,7.63f,lift+.65f,5.17f,
                    0xffd3a16a,0xff9a6447,0xff694634);
            solid(eye,pose,sink,light,7.03f,lift,4.19f,7.82f,lift+.27f,5.39f,
                    0xffb1c8c8,0xff5b7983,0xff324b57);
            if (!detail) return;
            double turn = Math.toRadians(LapFace.rotation(s.phase));
            float seat = 8.47f - .43f * eased(s.mark, .25f, .9f);
            // One concentric tool mark on the moving rim makes its speed
            // readable even when the blanks are almost the color of the lap.
            float rimX=8 + 2.62f*(float)Math.cos(turn), rimZ=7 + 2.62f*(float)Math.sin(turn);
            cap(pose,sink,light,rimX-.11f,8.453f,rimZ-.11f,rimX+.11f,rimZ+.11f,0xffbc986f);
            int tint = (s.recipe & 3) == OpticalPolisherBlock.QUARTZ
                    ? LapFace.finish(s.phase) : s.phase < .55f ? 0xff96b6bd : 0xffb8ded3;
            for (int n=0; n<count; n++) {
                float x=8 + 1.85f*(float)Math.cos(turn), z=7 + 1.85f*(float)Math.sin(turn);
                solid(eye,pose,sink,light,x-.49f,seat,z-.4f,x+.49f,seat+.2f,z+.4f,
                        tint,0xff577f91,0xff2a5262);
                cap(pose,sink,light,x-.34f,seat+.21f,z-.31f,x+.19f,z-.1f,0xffd6e8df);
                turn += 2 * Math.PI / count;
            }
        });
        p.popPose();
    }
}
