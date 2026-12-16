package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.SwageBlock.Die;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;

import static io.github.tki_sor.veilmatics.client.KineticSkin.box;
import static io.github.tki_sor.veilmatics.client.KineticSkin.cut;

/// Two octagonal rolls run on one bridge. A completed draw is the only
/// animation clock, including the short free return of the idle carriage.
final class SwageWorks {
    private static final Identifier METAL = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,
            "textures/block/swage_mat.png");
    private static final KineticSkin STEEL = cut(8, 0, 16, 4);
    private static final KineticSkin CU = cut(8, 4, 16, 8);
    private static final KineticSkin FE = cut(0, 12, 8, 16);
    private static final KineticSkin END = cut(8, 10, 16, 15);
    private static final KineticSkin BAND = cut(0, 0, 8, 4);

    private SwageWorks() {}

    static void submit(VesselRenderer.State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        double range = s.blockPos.distToCenterSqr(camera.pos);
        if (range > 54 * 54) return;
        boolean near = range < 25 * 25;
        var view = SolidView.facing(camera.pos.x - s.blockPos.getX() - .5,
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
        int light = s.lightCoords;
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(METAL), (pose, sink) -> {
            load(s, pose, sink, view, light, false, near);
            load(s, pose, sink, view, light, true, near);
        });
        cylinder(s, poses, out, view, light, false, near);
        cylinder(s, poses, out, view, light, true, near);
        poses.popPose();
    }

    private static void load(VesselRenderer.State s, PoseStack.Pose pose, VertexConsumer sink,
                             SolidView eye, int light, boolean copper, boolean near) {
        float x = copper ? 11.5f : 4.5f;
        var coat = copper ? CU : FE;
        boolean busy = s.active && s.boosted == copper;
        int n = busy ? 9 : (copper ? Die.COPPER : Die.IRON).filled(s.recipe);
        float travel = busy ? Math.clamp(s.time / 5.5f, 0, 1) : 0;
        float maker = 9.75f - 6 * travel;
        if (near) {
            for (int i = 0; i < n; i++) {
                float u = x - 1.85f + (i % 3) * 1.375f, z = 8.5f - (i / 3) * 1.625f;
                if (z >= maker) continue;
                box(pose, sink, light, eye, u, 5.08f, z, u + 1, 5.65f, z + 1.125f, coat, coat);
            }
        } else if (n > 0 && !busy) {
            box(pose, sink, light, eye, x - 1.75f, 5.08f, 9.75f - n * .5f,
                    x + 1.75f, 5.6f, 10, coat, coat);
        }
        if (travel > .04f) {
            float shift = Math.max(0, s.time - 5.5f) * .98f;
            float start = maker - shift;
            float end = 9.75f - shift;
            // Recede into the mouth instead of letting the workpiece clip the front rail.
            float height = 5.09375f - Math.max(0, 3 - start) * .58f;
            box(pose, sink, light, eye, x - 1.72f, height, start, x + 1.72f, height + .36f, end, coat, coat);
        }
        if (near) {
            for (int k = 0; k < 3; k++) {
                float u = x - 1.5f + k * 1.125f;
                var stripe = n >= (k + 1) * 3 ? coat : STEEL;
                box(pose, sink, light, eye, u, 10.65f, 13.06f, u + .81f, 10.875f, 14.82f, stripe, stripe);
            }
        }
    }

    private static void cylinder(VesselRenderer.State s, PoseStack poses, SubmitNodeCollector out,
                                 SolidView view, int light, boolean copper, boolean near) {
        float x = copper ? 11.5f : 4.5f;
        float tick = s.active && s.boosted == copper ? s.time : 0;
        float sweep = Math.clamp(tick / 5.5f, 0, 1) - Math.clamp((tick - 5.5f) / 4.5f, 0, 1);
        float z = 9.75f - 6 * sweep;
        float y = 7.375f + Math.max(0, tick > 5.5f ? (float) Math.sin(Math.PI * (tick - 5.5f) / 4.5f) : 0);
        float angle = sweep * (float) Math.PI;
        float cos = (float) Math.cos(angle), sin = (float) Math.sin(angle);
        double ey = view.y() - y, ez = view.z() - z;
        var eye = new SolidView(view.x() - x, ey * cos + ez * sin, -ey * sin + ez * cos);
        poses.pushPose();
        poses.translate(x, y, z);
        poses.rotateDegrees(Axis.XP, 180 * sweep);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(METAL), (pose, sink) -> {
            var cap = copper ? CU : FE;
            box(pose, sink, light, eye, -2.5f, -1.52f, -1.52f, 2.5f, 1.52f, 1.52f, STEEL, STEEL);
            box(pose, sink, light, eye, -2.48f, -1.97f, -.92f, 2.48f, 1.97f, .92f, cap, STEEL);
            box(pose, sink, light, eye, -2.48f, -.92f, -1.97f, 2.48f, .92f, 1.97f, STEEL, cap);
            if (!near) return;
            box(pose, sink, light, eye, -3.38f, -.65f, -.65f, 3.38f, .65f, .65f, END, END);
            for (int side = -1; side <= 1; side += 2) {
                float u = side * 1.74f;
                box(pose, sink, light, eye, u - .25f, -2.02f, -.98f, u + .25f, 2.02f, .98f, END, END);
                box(pose, sink, light, eye, u - .25f, -.98f, -2.02f, u + .25f, .98f, 2.02f, END, END);
            }
            box(pose, sink, light, eye, -1.43f, 1.98f, -.31f, 1.43f, 2.06f, .31f, BAND, BAND);
        });
        poses.popPose();
    }
}
