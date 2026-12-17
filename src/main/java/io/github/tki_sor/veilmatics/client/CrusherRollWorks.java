package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.OreCrusherBlock.Feed;
import io.github.tki_sor.veilmatics.simulation.CellMotion;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;

import static io.github.tki_sor.veilmatics.client.LiquidMesh.solid;

/// The body and both axles stay baked. At workbench distance, show the paid
/// rock entering the nip and the two actual rows of teeth closing around it.
final class CrusherRollWorks {
    private CrusherRollWorks() {}

    static void submit(VesselRenderer.State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        var feed = Feed.read(s.recipe);
        if (feed == null) return;
        var eye = SolidView.facing(camera.pos.x - s.blockPos.getX() - .5,
                camera.pos.y - s.blockPos.getY() - .5, camera.pos.z - s.blockPos.getZ() - .5,
                s.facing.getStepX(), s.facing.getStepZ());
        boolean moving = s.active && !WorkshopMotion.reduced();
        float phase = moving ? Math.clamp(s.time / PowerWindow.TICKS, 0f, 1f) : 0f;
        int light = s.lightCoords;
        int rock = switch (feed) {
            case IRON -> 0xffc7aa93;
            case COPPER -> 0xffcf845b;
            case STONE -> 0xff8d979c;
            case GRAVEL -> 0xffb6ab98;
        };
        pose.pushPose();
        pose.translate(.5f, 0, .5f);
        pose.rotateDegrees(Axis.YP, switch (s.facing) {
            case SOUTH -> 180f;
            case EAST -> -90f;
            case WEST -> 90f;
            default -> 0f;
        });
        pose.scale(.0625f, .0625f, .0625f);
        pose.translate(-8, 0, -8);
        out.submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (matrix, sink) -> {
            if (moving) teeth(eye, matrix, sink, light, phase);
            if (!s.ejecting) {
                float drop = CellMotion.eased(phase, .26f, .83f);
                float y = 10.58f - drop * 1.45f;
                float size = .71f - drop * .15f;
                solid(eye, matrix, sink, light, 8-size, y, 7.28f, 8+size, y+.82f, 8.64f,
                        rock, 0xff69534c, 0xff3b3033);
                solid(eye, matrix, sink, light, 7.72f, y+.82f, 7.36f, 8.21f, y+1.08f, 7.97f,
                        feed == Feed.COPPER ? 0xff7da397 : rock, 0xff866656, 0xff453631);
            } else if (moving) {
                var outlet = Port.product(s.outlets);
                // Colored fragments follow the configured face, staying inside
                // the tray until the animated handoff ends.
                for (int i = 0; i < 2; ++i) {
                    float t = CellMotion.eased(phase, .25f * i, 1);
                    float x = 7.54f + i*.61f + outlet.x * 5.9f * t;
                    float y = 5.87f + outlet.y * 4.7f * t;
                    float z = 7.64f + outlet.z * 5.78f * t;
                    solid(eye, matrix, sink, light, x,y,z,x+.47f,y+.36f,z+.55f,rock,0xff755a4d,0xff473d39);
                }
            }
        });
        pose.popPose();
    }

    private static void teeth(SolidView eye, PoseStack.Pose pose, VertexConsumer sink, int light, float phase) {
        for (int roll = 0; roll < 2; ++roll) {
            float center = roll == 0 ? 5.22f : 10.78f;
            int inward = roll == 0 ? 1 : -1;
            for (int tooth = 0; tooth < 4; ++tooth) {
                double clock = (phase + tooth/4.0 + roll/8.0) * Math.TAU;
                double dy = Math.cos(clock);
                if (dy < .23) continue; // below the cover, do not submit hidden teeth
                float x = center + inward * 2.24f * (float) Math.sin(clock);
                float y = 8.08f + 2.22f * (float) dy;
                solid(eye, pose, sink, light, x-.21f,y-.07f,3.38f,x+.21f,y+.24f,12.62f,
                        0xff738f94,0xff4e6972,0xff233945);
            }
        }
    }
}
