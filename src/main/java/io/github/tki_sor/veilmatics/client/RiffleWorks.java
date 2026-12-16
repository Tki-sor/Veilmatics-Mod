package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.RiffleBlock;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;

import static io.github.tki_sor.veilmatics.client.KineticSkin.box;
import static io.github.tki_sor.veilmatics.client.KineticSkin.cut;

/// Inclined wet deck on short links. A paid step drives the eccentric once.
/// Only the final, metered wash releases a sheet of water and its two cuts.
final class RiffleWorks {
    private static final Identifier TRAY = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,
            "textures/block/riffle_tray.png");
    private static final KineticSkin TIN = cut(8, 0, 16, 4);
    private static final KineticSkin BED = cut(0, 4, 8, 9);
    private static final KineticSkin CU = cut(8, 4, 16, 8);
    private static final KineticSkin FE = cut(0, 12, 8, 16);
    private static final KineticSkin TOOTH = cut(8, 10, 16, 16);
    private static final KineticSkin LIGHT = cut(0, 0, 8, 2);
    private static final KineticSkin FLOW = cut(0, 1, 8, 4);
    private static final float COS = .9238795f, SIN = .38268343f;

    private RiffleWorks() {}

    static void submit(VesselRenderer.State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        double range = s.blockPos.distToCenterSqr(camera.pos);
        if (range > 54 * 54) return;
        boolean near = range < 25 * 25;
        var view = SolidView.facing(camera.pos.x - s.blockPos.getX() - .5,
                camera.pos.y - s.blockPos.getY() - .5, camera.pos.z - s.blockPos.getZ() - .5,
                s.facing.getStepX(), s.facing.getStepZ());
        float swing = s.active ? (float) Math.sin(s.time * Math.PI * .2) : 0;
        float dx = swing * .32f;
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
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, sink) -> {
            if (s.level > 0) {
                float h = 5.25f + (5.9f * s.level);
                LiquidMesh.solid(view, pose, sink, light, 4.03f, 5.25f, 11.81f, 11.97f, h, 14.49f,
                        0xff88ede4, 0xff258dba, 0xff175383);
                if (near) LiquidMesh.solid(view, pose, sink, light, 4.03f, Math.max(5.25f, h - .22f),
                        11.79f, 11.97f, h, 11.81f, 0xffb6f7ef, 0xff71dfef, 0xff387ca2);
            }
            int flag = switch (s.mode) {
                case ProcessBuffer.JAMMED -> 0xffef5738;
                case ProcessBuffer.UNPOWERED -> 0xffffa348;
                case ProcessBuffer.DRY -> 0xff4caeff;
                case ProcessBuffer.RUNNING -> 0xff57debc;
                default -> 0xff496072;
            };
            LiquidMesh.solid(view, pose, sink, light, 7.5f, 6.4f, .5f, 8.5f, 7.31f, 1.625f,
                    flag, flag, 0xff293c4e);
            if (near && s.ejecting && s.time < 3.75f) {
                float end = 10.3f - Math.min(1.06f, s.time);
                if (end < 10.29f) for (int i = 0; i < 3; i++) {
                    float x = 5.09f + 2.625f * i;
                    LiquidMesh.solid(view, pose, sink, light, x, end, 11.25f, x + .56f, 10.3f, 11.75f,
                            0xffb5eedc, 0xff68cee0, 0xff19648a);
                }
            }
        });
        // Invert the exact same tilt for the local eye used by the face culler.
        float y = 5.125f + .125f * swing, z = 2.9f;
        poses.translate(dx, y, z);
        poses.rotateDegrees(Axis.XP, -22.5f);
        var eye = new SolidView(view.x() - dx, COS * (view.y() - y) - SIN * (view.z() - z),
                SIN * (view.y() - y) + COS * (view.z() - z));
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(TRAY),
                (pose, sink) -> deck(s, pose, sink, eye, light, near));
        poses.popPose();
    }

    private static void deck(VesselRenderer.State s, PoseStack.Pose pose, VertexConsumer sink,
                             SolidView eye, int light, boolean near) {
        box(pose, sink, light, eye, 3, -.625f, 0, 13, 0, 9.25f, BED, TIN);
        box(pose, sink, light, eye, 3, 0, 0, 3.5f, .875f, 9.25f, CU, TOOTH);
        box(pose, sink, light, eye, 12.5f, 0, 0, 13, .875f, 9.25f, CU, TOOTH);
        box(pose, sink, light, eye, 7.75f, 0, 0, 8.25f, .625f, 6.125f, CU, TOOTH);
        if (!near) return;
        for (int i = 0; i < 5; ++i) {
            float z = 1 + i * 1.625f;
            box(pose, sink, light, eye, 3.5f, 0, z, 12.5f, .25f, z + .3125f, TIN, FE);
        }
        // Keep the observed ore on the wet deck while an outlet is blocked.
        if ((s.recipe & 3) == 0) return;
        boolean white = (s.recipe & RiffleBlock.WHITE) != 0;
        boolean iron = (s.recipe & 3) == RiffleBlock.IRON;
        if (!s.ejecting) {
            float z = 8.1f - 1.9f * s.phase;
            var ore = iron ? FE : CU;
            box(pose, sink, light, eye, 7.125f, .28f, z, 8.875f, 1.25f, z + 1, ore, ore);
            return;
        }
        float wet = Math.clamp(s.time / 8, 0, 1);
        float front = 9 * (1 - wet);
        float back = Math.min(9.2f, 12.5f - s.time * 1.25f);
        if (back > front) {
            box(pose, sink, light, eye, 3.5f, .025f, front, 12.5f, .15625f, back, FLOW, LIGHT);
            box(pose, sink, light, eye, 3.5f, .15625f, front, 12.5f, .1875f,
                    Math.min(front + .375f, back), LIGHT, FLOW);
        }
        grains(pose, sink, eye, light, 5.55f, s.time, white, white == iron ? 6 : 2);
        grains(pose, sink, eye, light, 10.45f, s.time, !white, white == iron ? 2 : 6);
    }

    private static void grains(PoseStack.Pose pose, VertexConsumer sink, SolidView eye, int light,
                               float x, float time, boolean iron, int count) {
        var grain = iron ? FE : CU;
        for (int i = 0; i < count; ++i) {
            float age = time - i * .32f;
            if (age < 0 || age >= 8) continue;
            float z = 7.6f - age;
            float u = x + ((i & 1) == 1 ? .75f : -.75f) - .3125f;
            float h = .26f + .55f * Math.abs((float) Math.sin(1.935f * age));
            box(pose, sink, light, eye, u, h, z, u + .625f, h + .5f, z + .61f, grain, grain);
        }
    }
}
