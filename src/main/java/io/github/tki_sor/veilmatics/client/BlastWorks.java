package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.simulation.HotBlast;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;

import static io.github.tki_sor.veilmatics.client.KineticSkin.box;
import static io.github.tki_sor.veilmatics.client.KineticSkin.cut;

/// Moving parts belong to the hearth alone; none of the refractory courses
/// adds a ticking block entity. An open tap requires a confirmed delivery.
final class BlastWorks {
    private static final Identifier METAL = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,
            "textures/block/blast_lining.png");
    private static final KineticSkin IRON = cut(0, 8, 4, 12), COPPER = cut(4, 8, 8, 12);
    private static final KineticSkin SLAG = cut(8, 12, 12, 16), WATER = cut(12, 8, 16, 12);
    private static final KineticSkin GOLD = cut(8, 8, 12, 12), HONEY = cut(4, 12, 8, 16);
    private static final KineticSkin SEAL = cut(0, 12, 4, 16), EDGE = cut(12, 12, 16, 16);
    private static final int HOT = 0xf000f0;

    private BlastWorks() {}

    static void submit(VesselRenderer.State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        double range = s.blockPos.distToCenterSqr(camera.pos);
        if (range > 48 * 48) return;
        var eye = SolidView.facing(camera.pos.x - s.blockPos.getX() - .5,
                camera.pos.y - s.blockPos.getY() - .5, camera.pos.z - s.blockPos.getZ() - .5,
                s.facing.getStepX(), s.facing.getStepZ());
        if (eye.z() > 5 || eye.y() < 1) return;
        boolean close = range < 22 * 22;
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
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(METAL), (pose, sink) ->
                pit(s, pose, sink, eye, close));
        poses.popPose();
    }

    private static void pit(VesselRenderer.State s, PoseStack.Pose pose, VertexConsumer sink,
                            SolidView eye, boolean close) {
        int light = s.lightCoords;
        int left = HotBlast.credit(s.recipe);
        if (left > 0)
            box(pose, sink, light, eye, 2.1f, 5, .54f, 3.5f, 5 + 6f * left / HotBlast.MAX_CREDIT, .98f, GOLD, COPPER);
        if (s.level > 0)
            box(pose, sink, light, eye, 12.5f, 5, .54f, 13.9f, 5 + 6f * s.level, .98f, WATER, WATER);

        float p = Math.clamp(s.time / 10, 0f, 1f);
        float lift = s.ejecting ? 1.8f * (float) Math.sin(p * Math.PI) : 0;
        box(pose, sink, light, eye, 6.5f, 9.35f + lift, 1.8f, 9.5f, 11.5f + lift, 3.1f, EDGE, SEAL);
        if (s.active || s.phase > 0) {
            int glow = s.active ? HOT : light;
            float band = s.ejecting ? 1 - p : s.phase;
            box(pose, sink, glow, eye, 5.13f, 6.15f, 4.7f, 10.87f, 7 + band * 3, 5.8f, GOLD, s.active ? HONEY : SLAG);
        }
        if (!s.ejecting) return;
        if (p < .62f) {
            float bottom = 5.04f + Math.max(0, 1 - p * 5) * 4.3f;
            box(pose, sink, HOT, eye, 7.36f, bottom, 2.2f, 8.64f, 9.6f + lift, 2.9f, GOLD, HONEY);
        }
        if (p > .14f && p < .96f) {
            float z = 2.14f - Math.max(0, p - .49f) * 4;
            float h = Math.min(1f, (p - .14f) * 3.4f);
            var casting = (s.recipe & HotBlast.COPPER) != 0 ? COPPER : IRON;
            box(pose, sink, p < .57f ? HOT : light, eye,
                    5.88f, 4.99f, z, 10.12f, 4.99f + h, z + 1.75f,
                    p < .57f ? GOLD : casting, p < .57f ? HONEY : casting);
        }
        // Flecks stop inside the firebox. No particle entities or ambient loop.
        if (close && p > .18f && p < .75f) {
            float t = (p - .18f) / .57f;
            for (int i = 0; i < 3; i++) {
                float x = 8f + (i == 0 ? -1 : 1) * (1 + t * (i == 2 ? 1.55f : .95f));
                float y = 5.88f + (2.3f + .46f * i) * (float) Math.sin(t * Math.PI);
                box(pose, sink, HOT, eye, x, y, 1.52f, x + .21f, y + .24f, 1.76f, GOLD, HONEY);
            }
        }
    }
}
