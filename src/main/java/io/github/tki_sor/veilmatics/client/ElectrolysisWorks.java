package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.LightCoordsUtil;

/// The fixed frame, insulators, glazing and copper terminals bake into the chunk. The
/// movable pair takes its stroke from work already paid for, not a looping client timer.
final class ElectrolysisWorks {
    private static final int BRASS = 0xFFF6BA6C, COPPER = 0xFFC9743E, DARK = 0xFF233545;
    private static final int NICKEL = 0xFF92BBC4, SILVER = 0xFFCAEBE9, LIVE = 0xFF85FFE8;
    private static final int VIOLET = 0xFFAE8BEA, WAFER = 0xFF72529E;

    private ElectrolysisWorks() {}

    static void submit(VesselRenderer.State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        double range = state.blockPos.distToCenterSqr(camera.pos);
        if (range > 56 * 56) return;
        boolean close = range < 20 * 20, mid = range < 36 * 36;
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, switch (state.facing) {
            case EAST -> -90f;
            case WEST -> 90f;
            case SOUTH -> 180f;
            default -> 0f;
        });
        poses.scale(.0625f, .0625f, .0625f);
        poses.translate(-8, 0, -8);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, sink) -> {
            var bath = new Bath(pose, sink, state.lightCoords);
            bath.signal(state.mode, state.boosted);
            if (mid) {
                bath.rakes(state.phase, close);
                if (state.active) bath.work(state.phase, state.recipe, state.level, close);
                if (state.mode == ProcessBuffer.JAMMED) bath.backup();
            }
            if (state.level > 0 && !close) bath.water(state.level, false);
        });
        if (close && state.level > 0) {
            out.submitCustomGeometry(poses, RenderTypes.entityTranslucentCull(LiquidMesh.SPRITE), (pose, sink) ->
                    new Bath(pose, sink, state.lightCoords).water(state.level, true));
        }
        poses.popPose();
    }

    private record Bath(PoseStack.Pose pose, VertexConsumer sink, int light) {
        private void solid(float x, float y, float z, float w, float h, float d, int top, int side) {
            LiquidMesh.volume(pose,sink,light,x,y,z,x+w,y+h,z+d,top,side,DARK);
        }
        private void lamp(float x, float y, float z, float w, float h, float d, int color, int emission) {
            int lit = LightCoordsUtil.lightCoordsWithEmission(light, emission);
            LiquidMesh.volume(pose,sink,lit,x,y,z,x+w,y+h,z+d,color,color,DARK);
        }

        private void water(float level, boolean translucent) {
            float surface = CellMotion.surface(level);
            LiquidMesh.volume(pose,sink,light,1.55f,3.58f,1.45f,14.45f,surface,10.62f,
                    translucent ? 0xA051D9E9 : 0xFF3EBFDF, translucent ? 0xCD218AC3 : 0xFF216F9A, 0xFF163E65);
            if (translucent) {
                solid(2.15f,surface-.08f,1.36f,11.7f,.11f,.13f,0xFFA3F4FF,0xFF69DEED);
                solid(1.46f,surface-.08f,2.1f,.13f,.11f,7.6f,0xFFA3F4FF,0xFF69DEED);
                solid(14.41f,surface-.08f,2.1f,.13f,.11f,7.6f,0xFFA3F4FF,0xFF69DEED);
            }
        }

        private void rakes(float p, boolean close) {
            float seated = CellMotion.stroke(p);
            float depth = 10.75f - seated * 5.7f;
            boolean underLoad = CellMotion.current(p) > .35f;
            for (int pole = 0; pole < 2; pole++) {
                float x = 4 + 8 * pole;
                int plate = pole == 0 ? COPPER : NICKEL;
                int tip = pole == 0 ? BRASS : SILVER;
                if (close) {
                    solid(x-1.42f,depth+.77f,4.35f,2.84f,.8f,5.25f,tip,plate);
                    for (int tooth = 0; tooth < 3; tooth++) {
                        float z = 4.5f + tooth * 1.85f;
                        solid(x-.48f,depth,z,.96f,12.6f-depth,1.23f,tip,plate);
                        if (underLoad) lamp(x-.55f,depth-.07f,z-.06f,1.1f,.42f,1.35f,LIVE,9);
                    }
                } else {
                    solid(x-.67f,depth,4.4f,1.34f,12.6f-depth,5.1f,tip,plate);
                }
                if (underLoad) lamp(x-.5f,15.26f,6.65f,1,.24f,1.3f,LIVE,8);
            }
        }

        private void work(float p, int recipe, float level, boolean close) {
            float release = CellMotion.eject(p);
            float current = CellMotion.current(p);
            float surface = CellMotion.surface(level);
            float lifted = CellMotion.stroke(p);
            float z = 7.4f - 6.8f * release;
            float y = 10.78f - lifted * 4.75f;
            // A complete discharge window still shows its wafer after the tank has been debited.
            if (p > .03f && p < .985f) {
                int product = switch (recipe) {
                    case 2 -> SILVER;
                    case 3 -> BRASS;
                    case 4 -> NICKEL;
                    default -> VIOLET;
                };
                float amount = CellMotion.eased(p,.22f,.72f);
                solid(6.02f,y-.52f,z-.05f,3.96f,.42f,3.22f,NICKEL,DARK);
                solid(6.41f,y,z+.23f,3.18f,.38f,2.67f,amount < .2f ? BRASS : product,
                        amount < .2f ? COPPER : WAFER);
                if (close && amount >= .2f) {
                    solid(7.52f,y+.38f,z+.55f,.94f,.22f,1.98f,SILVER,product);
                    solid(6.9f,y+.39f,z+1.1f,2.2f,.2f,.73f,SILVER,product);
                }
                if (release > .30f && release < .88f) {
                    float side = 10 + (release - .3f) * 7.5f;
                    solid(side,10.49f,4.26f,1,.78f,1,recipe == 2 ? SILVER : BRASS,recipe == 2 ? NICKEL : COPPER);
                }
            }
            if (!close || level <= 0) return;
            if (p < .13f && surface < 8.8f) {
                float t = CellMotion.eased(p,0,.13f);
                lamp(2.85f,surface,2.66f,.50f,(9.16f-surface)*(1-t),.56f,0xFF7EEBFA,2);
            }
            if (current > .05f) for (int i = 0; i < 7; i++) {
                float f = (p * 5 + i / 7f) % 1;
                float x = (i % 2 == 0 ? 5.2f : 10.65f) + (i % 3) * .2f;
                float radius = (.18f + .24f * f) * current;
                lamp(x, surface - .23f + f * .78f, 2.2f + i,
                        radius, radius, radius, 0xFFB9F8F1, 7);
            }
        }

        private void backup() {
            // Raised red stops, not counterfeit product stacks.
            for (int i = 0; i < 3; i++)
                lamp(5.65f+i*1.75f,7.15f,.42f,1.1f,2,.45f,0xFFFF6942,8);
        }

        private void signal(int mode, boolean boosted) {
            // The fault has a location and a shape, not just a colour. These marks are
            // visible from above and remain honest on a stationary or unloaded line.
            switch (mode) {
                case ProcessBuffer.RUNNING -> {
                    lamp(6.7f,14.8f,12.8f,2.6f,.55f,.68f,LIVE,7);
                    if (boosted) lamp(6.7f,14.8f,13.63f,2.6f,.55f,.36f,LIVE,7);
                }
                case ProcessBuffer.DRY -> {
                    lamp(2.6f,10.31f,1.33f,2.4f,.34f,.62f,0xFF69C8FF,7);
                    lamp(11f,10.31f,1.33f,2.4f,.34f,.62f,0xFF69C8FF,7);
                }
                case ProcessBuffer.UNPOWERED -> {
                    lamp(2.88f,15.3f,7.22f,2.24f,.54f,.87f,BRASS,8);
                    lamp(10.88f,15.3f,7.22f,2.24f,.54f,.87f,BRASS,8);
                }
                case ProcessBuffer.JAMMED -> lamp(5.8f,10.31f,1.22f,4.4f,.85f,.83f,0xFFFF5234,9);
                case ProcessBuffer.NO_STOCK -> lamp(7.2f,14.8f,13f,1.6f,.42f,.67f,NICKEL,3);
                case ProcessBuffer.PAUSED -> {
                    lamp(6.92f,14.8f,12.74f,.62f,.46f,1.25f,SILVER,3);
                    lamp(8.43f,14.8f,12.74f,.62f,.46f,1.25f,SILVER,3);
                }
            }
        }
    }
}
