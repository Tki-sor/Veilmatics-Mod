package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.MagneticSeparatorBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.solid;

/// The heavy fraction rides the drum, the pale fraction settles in the right channel.
/// Rotation follows actual paid work, including partial power and a suspended batch.
final class MagnetWorks {
    private static final float Y = 9.75f, Z = 6.75f;
    private MagnetWorks() {}

    static float phase(ProcessBuffer machine, VesselRenderer.State s) {
        float end = s.ejecting ? 1 : Math.min(1f, (float) machine.joules() / MagneticSeparatorBlock.WORK_J);
        if (!s.active || WorkshopMotion.reduced()) return end;
        float start = Math.clamp(machine.assemblyTicks() * .01f, 0, end);
        return start + (end - start) * s.time / PowerWindow.TICKS;
    }

    static void submit(VesselRenderer.State s, PoseStack p, SubmitNodeCollector out, CameraRenderState camera) {
        double distance = s.blockPos.distToCenterSqr(camera.pos);
        if (distance > 52 * 52) return;
        boolean near = distance < 24 * 24;
        var view = SolidView.facing(camera.pos.x - s.blockPos.getX() - .5,
                camera.pos.y - s.blockPos.getY() - .5, camera.pos.z - s.blockPos.getZ() - .5,
                s.facing.getStepX(), s.facing.getStepZ());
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
        out.submitCustomGeometry(p, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, sink) -> {
            int light = s.lightCoords;
            float h = 5.5f + s.level * 1.25f;
            if (s.level > 0) {
                solid(view, pose, sink, light, 3.56f, 5.5f, 6.5f, 12.44f, h, 14.45f,
                        0xff51959d, 0xff366e7d, 0xff224e63);
                if (near) solid(view, pose, sink, light, .25f, 5.375f, 10.75f, 3.56f, h, 14.25f,
                        0xff67c6c0, 0xff337d8d, 0xff27586e);
            }
            if (s.mode == ProcessBuffer.JAMMED) {
                var gate = Port.blocked(s.outlets);
                float x = gate.x != 0 ? 7.5f + 7.32f * gate.x : 6;
                float z = gate.x != 0 ? 2.25f : gate == Port.REAR ? 14.7f : .1f;
                solid(view, pose, sink, light, x, 5.58f, z, x + (gate.x != 0 ? 1 : 4), 7.35f, z + 1, s.pilot);
            } else {
                solid(view, pose, sink, light, .9f, 14, 5.5f, 3.1f, 14.32f, 8, s.pilot);
            }
            drum(s, pose, sink, view, near);
            if (near && s.recipe != 0 && s.mode != ProcessBuffer.NO_STOCK)
                separate(s, pose, sink, view, h);
        });
        p.popPose();
    }

    private static void drum(VesselRenderer.State s, PoseStack.Pose pose, VertexConsumer sink, SolidView view,
                             boolean near) {
        float degrees = near && !WorkshopMotion.reduced() ? -720 * s.phase : 0;
        var eye = view.relativeTo(8, Y, Z).pitched(degrees);
        var rotor = pose.copy();
        rotor.translate(8, Y, Z);
        if (degrees != 0) rotor.rotate(Axis.XP, (float) Math.toRadians(degrees));
        int light = s.lightCoords;
        solid(eye, rotor, sink, light, -4, -2.13f, -2.13f, 4, 2.13f, 2.13f,
                0xff536f7b, 0xff304c57, 0xff1c3442);
        solid(eye, rotor, sink, light, -3.96f, -2.76f, -1.22f, 3.96f, 2.76f, 1.22f,
                0xff7e9da2, 0xff4c676e, 0xff263b47);
        solid(eye, rotor, sink, light, -3.96f, -1.22f, -2.76f, 3.96f, 1.22f, 2.76f,
                0xff5e7981, 0xff354e59, 0xff213b45);
        if (near) {
            for (int side = -1; side <= 1; side += 2) {
                float x = side * 3.3f;
                solid(eye, rotor, sink, light, x - .28f, -2.91f, -1.34f, x + .28f, 2.91f, 1.34f,
                        0xffde9864, 0xffab6037, 0xff693f2c);
                solid(eye, rotor, sink, light, x - .28f, -1.34f, -2.91f, x + .28f, 1.34f, 2.91f,
                        0xffd48c59, 0xff995934, 0xff633928);
            }
            solid(eye, rotor, sink, light, -3.02f, 2.76f, -.34f, 3.02f, 2.95f, .34f,
                    0xffaac8bf, 0xff778d8a, 0xff405b61);
        }
    }

    /// Sand collects at the intake, then splits around the pole. No loose pieces
    /// leave the machine until the server has admitted both products.
    private static void separate(VesselRenderer.State s, PoseStack.Pose p, VertexConsumer v, SolidView eye, float h) {
        int light = s.lightCoords;
        float feed = Math.min(1, s.phase * 3);
        float z = 14.96f - 4.86f * feed;
        if (s.phase < .49f) {
            float half = 2.6f * Math.min(1, (.49f - s.phase) * 6);
            solid(eye, p, v, light, 8 - half, h, z - .75f, 8 + half, h + .52f, z + .75f,
                    0xffe6d6a0, 0xffbda572, 0xff907555);
        }
        if (s.phase <= .33f) return;
        float transit = Math.clamp((s.phase - .33f) / .56f, 0, 1);
        float drop = s.ejecting ? Math.clamp((s.phase - .90f) * 10, 0, 1) : 0;
        float run = 8.5f + 3.25f * transit + 3.15f * drop;
        float height = h - Math.max(0, run - 11.5f) / 3.4f * (h - 5.38f);
        solid(eye, p, v, light, run - .93f, height, 11.5f, run + .93f, height + 1.26f, 13.5f,
                0xffebebe2, 0xffc9c4b9, 0xff969997);
        float a = (float) Math.PI * Math.clamp((transit - .2f) / .8f, 0, 1);
        float top = h + Math.min(1, transit * 5) * (Y - h) + 3.3f * (float) Math.sin(a) - 4.14f * drop;
        float depth = Z + 3.56f * (float) Math.cos(a) - 2.45f * drop;
        solid(eye, p, v, light, 6.75f, top, depth - .5f, 9.25f, top + .57f, depth + .5f,
                0xffc75f48, 0xff90372c, 0xff672a2c);
    }
}
