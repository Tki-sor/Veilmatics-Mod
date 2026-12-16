package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
import io.github.tki_sor.veilmatics.simulation.thermal.AlloyStroke;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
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
        boolean hasWork = s.phase > 0;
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
            if (hasWork) bed.billet((int) s.phase, s.active, stroke, close);
            if (jam) bed.stop(Port.product(s.outlets), s.pilot);
            else LiquidMesh.solid(eye, pose, sink, s.lightCoords, 13.29f, 11.9f, .71f, 15.36f, 12.42f, 2.34f, s.pilot);
            if (lost) bed.openLink();
            if (s.active) bed.inductor(s.recipe, (int) s.phase, stroke, s.cooling, close);
            if (close && s.level > 0) bed.glass(s.level, s.arrival, s.band);
        });
        poses.popPose();
    }

    private record Bed(SolidView eye, PoseStack.Pose pose, VertexConsumer sink, int light) {
        void box(int emission, float x0, float y0, float z0, float x1, float y1, float z1, int face, int side) {
            LiquidMesh.solid(eye, pose, sink, LightCoordsUtil.lightCoordsWithEmission(light, emission),
                    x0, y0, z0, x1, y1, z1, face, side, 0xFF283043);
        }

        void billet(int step, boolean moving, float stroke, boolean close) {
            float z = AlloyStroke.centre(step, stroke);
            boolean hot = moving && step >= 2 && step <= 5;
            int face = !hot ? 0xFFB4C5CE : step < 5 ? 0xFFFFEE9A : 0xFFFF9A55;
            int rim = hot ? 0xFFEC5826 : 0xFF536879;
            box(hot ? 14 : 1, 4.82f, 9.16f, z - 1.93f, 11.18f, 9.84f, z + 1.93f, face, rim);
            if (!close) return;
            box(hot ? 14 : 1, 5.34f, 9.84f, z - 1.55f, 10.66f, 9.99f, z + 1.41f,
                    hot ? 0xFFFFB34A : 0xFF768DA0, rim);
            for (int side = 0; side < 2; side++) {
                float x = 4.2f + side * 6.9f;
                box(0, x, 9.22f, z - .88f, x + .7f, 10.3f, z + .88f, 0xFFB1CCD3, 0xFF40596C);
                box(0, x, 10.3f, z - .61f, x + .7f, 10.46f, z + .61f, 0xFF233647, 0xFF233647);
            }
        }

        void inductor(int recipe, int step, float stroke, boolean cooling, boolean close) {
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
            float mist = AlloyStroke.mist(cooling, stroke);
            if (mist <= 0) return;
            box(10, 5.2f, 9.25f, 2.6f, 10.8f, 9.42f, 2.6f + 3.4f * mist, 0xFF89E9FF, 0xFF269ECB);
            for (int i = 0; i < 4; i++) {
                float y = 9.68f + 4 * stroke + (i % 2) * .7f;
                float x = 5.25f + i * 1.55f;
                float z = 2.3f + (i % 3) - .7f * stroke;
                box(6, x, y, z, x + mist, y + 1.2f * mist, z + .72f * mist, 0xFFE3FFFF, 0xFF94C7D2);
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
