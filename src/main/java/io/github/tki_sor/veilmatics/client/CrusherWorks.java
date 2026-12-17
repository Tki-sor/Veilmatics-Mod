package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.OreCrusherBlock.Feed;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.solid;

/// Only the working edges travel. Both barrels, their bearings, chute and the
/// feed ledge are chunk geometry. In a stalled mill the rock stays on the lip.
final class CrusherWorks {
    private CrusherWorks() {}

    static void submit(VesselRenderer.State s, PoseStack stack, SubmitNodeCollector out, CameraRenderState camera) {
        var eye = SolidView.facing(camera.pos.x - s.blockPos.getX() - .5,
                camera.pos.y - s.blockPos.getY() - .5, camera.pos.z - s.blockPos.getZ() - .5,
                s.facing.getStepX(), s.facing.getStepZ());
        boolean near = s.blockPos.distToCenterSqr(camera.pos) < 27 * 27;
        var feed = Feed.read(s.recipe);
        boolean moving = s.active && !WorkshopMotion.reduced();
        int light = s.lightCoords;
        stack.pushPose();
        stack.translate(.5f, 0, .5f);
        stack.rotateDegrees(Axis.YP, switch (s.facing) {
            case SOUTH -> 180f;
            case EAST -> -90f;
            case WEST -> 90f;
            default -> 0f;
        });
        stack.scale(.0625f, .0625f, .0625f);
        stack.translate(-8, 0, -8);
        out.submitCustomGeometry(stack, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, sink) -> {
            solid(eye, pose, sink, light, 7, 10.95f, .89f, 9, 11.61f, 2.4f, s.pilot);
            if (s.mode == ProcessBuffer.JAMMED) blocked(s, pose, sink, eye, Port.blocked(s.outlets));
            if (near || moving) teeth(eye, pose, sink, light, moving ? s.time : 0, near);
            if (feed == null) return;
            int color = switch (feed) {
                case IRON -> 0xffebc8a8;
                case COPPER -> 0xffed955b;
                case STONE -> 0xff919598;
                case GRAVEL -> 0xffbdab9d;
            };
            if (!s.ejecting) {
                float t = moving ? CellMotion.eased(s.time, 0, 8) : 0;
                float z = 10.95f - t * 3.6f, y = 11.3f - t * .33f;
                solid(eye, pose, sink, light, 6.88f, y, z - 1.15f, 9.12f, y + 1.35f, z + 1.15f,
                        color, 0xff8a6955, 0xff432f2e);
                if (near) solid(eye, pose, sink, light, 7.3f, y + 1.35f, z - .78f, 8.55f, y + 1.79f, z + .55f,
                        feed == Feed.COPPER ? 0xff65af9f : color, 0xffb18f74, 0xff63453b);
            } else if (near && moving) {
                if (s.time < 4) {
                    float t = CellMotion.eased(s.time, 0, 4);
                    float half = 1.1f - .88f * t;
                    solid(eye, pose, sink, light, 8 - half, 10.99f - t, 6.4f, 8 + half, 12.5f - 2.3f * t,
                            8.45f, color, 0xff946a50, 0xff432f2e);
                }
                if (Port.product(s.outlets) == Port.FRONT)
                    spray(eye, pose, sink, light, s.time, false, feed == Feed.GRAVEL ? 0xffeadba4 : color);
                if (feed.ore() && Port.residue(s.outlets) == Port.RIGHT)
                    spray(eye, pose, sink, light, s.time, true, 0xffeadba4);
            }
        });
        stack.popPose();
    }

    /// The upper semicircles move toward one another. Opposite teeth are
    /// offset by half a pitch so the rock falls between alternating edges.
    private static void teeth(SolidView eye, PoseStack.Pose pose, VertexConsumer sink, int light,
                              float time, boolean near) {
        for (int j = 0; j < 3; j++) {
            double angle = (time * .2 + j) * Math.PI / 3;
            for (int face = -1; face <= 1; face += 2) {
                if (face == 1) angle += Math.PI / 6;
                float u = (float) Math.sin(angle), v = (float) Math.cos(angle);
                if (v < 0) { u = -u; v = -v; }
                float x = 8 + face * (2.5f - 1.96f * u);
                float y = 8.75f + 2.02f * v;
                solid(eye, pose, sink, light, x - .36f, y - .44f, 3.41f, x + .36f, y + .44f, 11.95f,
                        0xffafbfbd, 0xff63838b, 0xff243640);
                if (near && v > .4f) solid(eye, pose, sink, light, x - .37f, y + .41f, 5.2f, x + .37f,
                        y + .51f, 6.35f, 0xff718d93, 0xff506975, 0xff354552);
            }
        }
    }

    private static void spray(SolidView eye, PoseStack.Pose pose, VertexConsumer sink, int light,
                              float time, boolean sand, int tint) {
        for (int k = 0; k < 3; k++) {
            float t = (time - 3.6f - .52f * k) / 5.1f;
            if (t < 0 || t >= 1) continue;
            float x = sand ? 14.66f + .95f * t : 6.5f + k;
            float z = sand ? 6.75f + k : 2.14f - t * 2.1f;
            float y = (sand ? 3.37f : 3.86f) + .25f * (1 - t * t);
            solid(eye, pose, sink, light, x, y, z, x + .38f, y + .32f, z + .45f, tint, 0xff997b55, 0xff583d30);
        }
    }

    private static void blocked(VesselRenderer.State s, PoseStack.Pose pose, VertexConsumer sink, SolidView eye,
                                Port outlet) {
        float x = outlet.x < 0 ? .51f : outlet.x > 0 ? 13.08f : 6.8f;
        float z = outlet.z < 0 ? .23f : outlet.z > 0 ? 13.45f : 7;
        float y = outlet.x != 0 ? 12.49f : outlet.z != 0 ? (outlet == Port.FRONT ? 3.76f : 12.86f)
                : outlet == Port.UP ? 12.9f : 1.24f;
        if (outlet.y > 0) z = 13.4f;
        if (outlet.y < 0) z = .07f;
        solid(eye, pose, sink, s.lightCoords, x, y, z, x + 2.41f, y + .49f, z + 1.59f, s.pilot);
    }
}
