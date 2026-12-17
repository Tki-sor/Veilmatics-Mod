package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.thermal.AlloyFurnaceRule;
import io.github.tki_sor.veilmatics.simulation.thermal.AlloyStroke;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;

/// The induction yokes, cooling bed and rollers are baked, including at a distance.
/// Only a real billet, water level or changed machine condition needs a draw here.
final class AlloyWorks {
    private AlloyWorks() {}

    static void submit(VesselRenderer.State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        double distance = s.blockPos.distToCenterSqr(camera.pos);
        if (distance > 42 * 42) return;
        boolean jam = s.mode == ProcessBuffer.JAMMED;
        boolean lost = s.mode == ProcessBuffer.UNPOWERED;
        boolean close = distance < 21 * 21;
        boolean hasWork = s.phase > 0 || s.active;
        var eye = SolidView.facing(camera.pos.x - s.blockPos.getX() - .5,
                camera.pos.y - s.blockPos.getY() - .5, camera.pos.z - s.blockPos.getZ() - .5,
                s.facing.getStepX(), s.facing.getStepZ());
        float angle = switch (s.facing) {
            case NORTH -> 0;
            case WEST -> 90;
            case SOUTH -> 180;
            case EAST -> -90;
            default -> throw new IllegalStateException("Non-horizontal furnace");
        };
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, angle);
        poses.scale(.0625f, .0625f, .0625f);
        poses.translate(-8, 0, -8);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, sink) -> {
            var bed = new Bed(eye, pose, sink, s.lightCoords);
            float stroke = AlloyStroke.travel(s.active, s.time);
            if (hasWork) bed.billet((int) s.phase, s.active, s.cooling, stroke, close);
            if (jam) bed.stop(Port.product(s.outlets), s.pilot);
            else LiquidMesh.solid(eye, pose, sink, s.lightCoords, 13.29f, 11.9f, .71f, 15.36f, 12.42f, 2.34f, s.pilot);
            if (lost) bed.openLink();
            if (s.active) bed.inductor(s.recipe, (int) s.phase, stroke, close);
            if (close && s.mark > 0) bed.reserve(s.mark / AlloyFurnaceRule.PLATES_PER_FUEL);
            if (close && s.level > 0) bed.glass(s.level, s.arrival, s.band);
        });
        poses.popPose();
    }

    private record Bed(SolidView eye, PoseStack.Pose pose, VertexConsumer sink, int light) {
        void box(int emission, float x0, float y0, float z0, float x1, float y1, float z1, int face, int side) {
            LiquidMesh.solid(eye, pose, sink, LightCoordsUtil.lightCoordsWithEmission(light, emission),
                    x0, y0, z0, x1, y1, z1, face, side, 0xFF283043);
        }

        void billet(int step, boolean moving, boolean wet, float stroke, boolean close) {
            float z = step == 0 ? AlloyStroke.delivery(wet, stroke) : AlloyStroke.centre(step, stroke);
            if (z + 1.93f <= 0) return;
            float heat = wet ? Math.clamp((z - 3.1f) / 3f, 0, 1) : moving && step >= 2 && step <= 5 ? 1 : 0;
            int glow = 1 + Math.round(13 * heat);
            int face = ARGB.srgbLerp(heat, 0xFFB4C5CE, step < 5 ? 0xFFFFEE9A : 0xFFFF9A55);
            int rim = ARGB.srgbLerp(heat, 0xFF536879, 0xFFEC5826);
            box(glow, 4.82f, 9.16f, Math.max(0, z - 1.93f), 11.18f, 9.84f, z + 1.93f, face, rim);
            if (!close) return;
            if (z + 1.41f > 0) box(glow, 5.34f, 9.84f, Math.max(0, z - 1.55f), 10.66f, 9.99f, z + 1.41f,
                    ARGB.srgbLerp(heat, 0xFF768DA0, 0xFFFFB34A), rim);
            if (wet) quench(z, stroke);
            float grip = Math.max(2.5f, z);
            float hold = step == 0 ? Math.clamp((z + 1.5f) / 4, 0, 1) : 1;
            if (hold == 0) return;
            for (int side = 0; side < 2; side++) {
                float x = side == 0 ? 4.18f : 11.2f;
                float top = 9.14f + 1.16f * hold;
                box(0, x, 9.14f, grip - .88f, x + .62f, top, grip + .88f, 0xFFB1CCD3, 0xFF40596C);
                box(0, x, top, grip - .61f, x + .62f, top + .16f * hold, grip + .61f, 0xFF233647, 0xFF233647);
            }
        }

        void reserve(float fill) {
            box(6, .8f, 13.03f, 14.8f - 2.7f * fill, 1.75f, 13.12f, 14.8f, 0xFFDE9357, 0xFF945636);
        }

        void inductor(int recipe, int step, float stroke, boolean close) {
            boolean heating = step > 0 && step <= 4;
            if (heating) {
                int face = recipe == 2 ? 0xFFFFB467 : recipe == 1 ? 0xFFFFE88D : 0xFFFFBA54;
                int edge = recipe == 1 ? 0xFFFF8E39 : 0xFFDC4F28;
                for (int i = 0; i < 2; i++) {
                    float z = 6.8f + i * 3.86f;
                    box(13, 5.23f, 14.48f, z + .29f, 10.77f, 15.56f, z + 1.38f, face, edge);
                    if (close) {
                        float lip = 13.42f - 2.35f * AlloyStroke.die(step, true, stroke);
                        box(0, 5.46f, lip, z + .17f, 10.54f, 14.19f, z + 1.52f, 0xFF76503F, 0xFF662E2B);
                        box(14, 5.28f, lip - .42f, z, 10.72f, lip, z + 1.69f, face, edge);
                    }
                }
            }
            if (!close) return;
            // The right contact lights only while the electric heater actually advances.
            if (recipe == 1) box(12, 13.6f, 12.45f, 3.76f, 15.07f, 12.69f, 5.71f, 0xFFFFDB6D, 0xFFDD703C);
        }

        /// Spray lands on the passing plate. Only the vapour lingers after the trailing edge.
        void quench(float centre, float stroke) {
            if (centre > 6.62f) return;
            float width = Math.min(6.62f - centre, centre - 2.75f);
            if (width > 0) {
                float span = Math.min(width, 1);
                box(7, 4.71f, 10.77f, 4.39f, 5.07f, 11.85f, 4.39f + .45f * span, 0xFF9FD9E0, 0xFF468DAF);
                box(7, 5f, 10.04f, 4.39f, 5.43f, 10.8f, 4.39f + .45f * span, 0xFF91CEDD, 0xFF4286A5);
                box(8, 5.04f, 10f, 4.45f - .8f * span, 5.43f + 5.1f * span, 10.13f,
                        4.5f + .65f * span, 0xFF91D6E2, 0xFF3691B3);
            }
            float mist = AlloyStroke.mist(true, stroke) * .64f;
            if (mist <= 0) return;
            for (int i = 0; i < 3; i++) {
                float y = 10.16f + 3 * stroke + (i % 2) * .48f;
                float x = 5.73f + i * 1.65f;
                float z = 3.6f + (i % 2) - .7f * stroke;
                box(4, x, y, z, x + mist, y + 1.15f * mist, z + .72f * mist, 0xFFDBEFED, 0xFF93BABA);
            }
        }

        void glass(float fill, float arrival, int band) {
            float top = 12.37f + 1.78f * Math.clamp(fill, 0, 1);
            box(7, .8f, 12.37f, 1.08f, 2.56f, top, 1.32f, 0xFF88E9F3, 0xFF218AC3);
            if (arrival > 0) {
                float x = .86f + 1.15f*arrival;
                box(7, x, Math.max(12.37f,top-.37f), 1.035f,
                        x+.16f+.04f*band, top+.025f, 1.09f, 0xFFE4FFF4, 0xFF8CE6E7);
            }
        }

        /// Keep the parked billet on its own roller. The end stops rise
        /// just beyond its travel; a side discharge uses the outer guide.
        void stop(Port side, RunLight.Lens lens) {
            if (side.x != 0) {
                float x = side.x < 0 ? .54f : 15.06f;
                float y = side.x < 0 ? 12.8f : 11.5f;
                LiquidMesh.solid(eye, pose, sink, light, x, y - .1f, 7.52f, x + .87f, y + .53f, 11.76f, lens);
            } else if (side.y != 0) {
                if (side == Port.DOWN)
                    LiquidMesh.solid(eye, pose, sink, light, 5.65f, 8.81f, 0, 10.35f, 9.18f, .28f, lens);
                else LiquidMesh.solid(eye, pose, sink, light, 5.65f, 15.4f, 6.96f, 10.35f, 15.85f, 8.04f, lens);
            } else {
                float z = side.z < 0 ? 0 : 15.5f;
                box(0, 3.84f, 8.84f, z, 12.16f, 10.27f, z + .5f, 0xff58717b, 0xff324650);
                LiquidMesh.solid(eye, pose, sink, light, 5.2f, 10.21f, z, 10.8f, 10.69f, z + .5f, lens);
            }
        }

        void openLink() {
            box(0, 13.55f, 12.4f, 4.23f, 15.05f, 14.85f, 5.49f, 0xff916a50, 0xff624534);
            box(0, 13.42f, 13.74f, 4.14f, 15.15f, 14.16f, 5.6f, 0xff40515b, 0xff25343a);
        }
    }
}
