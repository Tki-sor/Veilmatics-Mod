package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.simulation.CellMotion;
import io.github.tki_sor.veilmatics.simulation.CellMotion.Port;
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
        var eye = SolidView.facing(camera.pos.x - state.blockPos.getX() - .5,
                camera.pos.y - state.blockPos.getY() - .5, camera.pos.z - state.blockPos.getZ() - .5,
                state.facing.getStepX(), state.facing.getStepZ());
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
            var bath = new Bath(pose, sink, state.lightCoords, eye);
            if (!mid || state.mode != ProcessBuffer.JAMMED
                    || (Port.blocked(state.outlets) != Port.UP && Port.blocked(state.outlets) != Port.REAR))
                bath.signal(state.mode, state.boosted);
            if (mid) {
                if (state.intake != null) {
                    bath.socket(state.intake, close);
                    if (close && state.arrival > 0 && state.band >= 0 && state.level > 0)
                        bath.inlet(state.intake, state.level, state.arrival, CellJet.dose(state.band));
                }
                bath.rakes(state.phase, state.level, close);
                if (state.active) bath.work(state, close);
                if (state.mode == ProcessBuffer.JAMMED) bath.backup(state.outlets);
            }
            if (state.level > 0 && !close) bath.water(state.level, false);
        });
        if (close && state.level > 0) {
            out.submitCustomGeometry(poses, RenderTypes.entityTranslucentCull(LiquidMesh.SPRITE), (pose, sink) ->
                    new Bath(pose, sink, state.lightCoords, eye).water(state.level, true));
        }
        poses.popPose();
    }

    private record Bath(PoseStack.Pose pose, VertexConsumer sink, int light, SolidView eye) {
        private void solid(float x, float y, float z, float w, float h, float d, int top, int side) {
            LiquidMesh.solid(eye,pose,sink,light,x,y,z,x+w,y+h,z+d,top,side,DARK);
        }
        private void lamp(float x, float y, float z, float w, float h, float d, int color, int emission) {
            int lit = LightCoordsUtil.lightCoordsWithEmission(light, emission);
            LiquidMesh.solid(eye,pose,sink,lit,x,y,z,x+w,y+h,z+d,color,color,DARK);
        }

        private void socket(Port side, boolean close) {
            for (var part : CellSocket.pieces(side)) {
                if (part.detail() && !close) continue;
                int top = switch (part.finish()) {
                    case BLACK -> DARK;
                    case IRON -> 0xFF698198;
                    case BRASS -> BRASS;
                    case TEAL -> 0xFF8BDAD9;
                };
                int wall = switch (part.finish()) {
                    case BLACK -> 0xFF131D29;
                    case IRON -> 0xFF37536A;
                    case BRASS -> COPPER;
                    case TEAL -> 0xFF348B89;
                };
                solid(part.x(),part.y(),part.z(),part.w(),part.h(),part.d(),top,wall);
            }
        }

        /// The water inlet and the production stroke are independent. Only an observed,
        /// committed delivery can disturb the meniscus, even while the cell is idle.
        private void inlet(Port side, float level, float strength, CellJet jet) {
            float surface = CellMotion.surface(level);
            var nozzle = CellSocket.spout(side);
            float x = nozzle.x(), z = nozzle.z(), tip = nozzle.lip(), gap = tip-surface;
            float age = 1-strength, r = jet.radius();
            boolean submerged = gap < .38f;
            if (!submerged && jet.drops() > 0) {
                for (int i = 0; i < jet.drops(); i++) {
                    float f = jet.leading(age,i);
                    if (f <= 0 || f >= 1) continue;
                    float h = Math.min(gap*.86f, r*(2 + f));
                    float y = tip-h - (gap-h)*f;
                    solid(x-r,y,z-r,2*r,h,2*r,0xFFCAF5F4,0xFF64C6DC);
                }
            } else if (!submerged) {
                float front = tip-gap*jet.leading(age,0), back = tip-gap*jet.trailing(age);
                if (back-front > .025f) {
                    solid(x-r,front,z-r,2*r,back-front,2*r,0xFFAAE9EF,0xFF53BBCF);
                    if (r > .25f && back-front > .08f)
                        solid(x-r*.5f,front+.015f,z-r-.025f,r*.52f,back-front-.03f,.035f,0xFFCCF9FA,0xFFA2E8EC);
                }
            }
            float impact = jet.impact(age,submerged);
            if (impact == 0) return;
            float swell = (.40f + .60f * impact) * jet.ripple();
            float rx = swell * nozzle.radiusX(), rz = swell * nozzle.radiusZ();
            float width = (.126f + .37f*r) * (1-impact);
            if (width < .035f) return;
            // A broken glint, not a persistent flowing texture on stationary water.
            float y = surface + .061f;
            LiquidMesh.cap(pose,sink,light,x-rx,y,z-rz,x+rx,z-rz+width,0xFFC6FAF6);
            LiquidMesh.cap(pose,sink,light,x-rx*.52f,y,z+rz-width,x+rx*.77f,z+rz,0xFF92E6EB);
            LiquidMesh.cap(pose,sink,light,x+rx-width,y,z-rz*.33f,x+rx,z+rz*.55f,0xFFA8F5F4);
        }

        private void water(float level, boolean translucent) {
            float surface = CellMotion.surface(level);
            LiquidMesh.volume(pose,sink,light,1.55f,3.58f,1.45f,14.45f,surface,10.62f,
                    translucent ? 0xA051D9E9 : 0xFF3EBFDF, translucent ? 0xCD218AC3 : 0xFF216F9A, 0xFF163E65);
            if (translucent) {
                solid(2.15f,surface-.08f,1.36f,11.7f,.11f,.13f,0xFFA3F4FF,0xFF69DEED);
                solid(2.15f,surface-.08f,10.57f,11.7f,.11f,.13f,0xFFA3F4FF,0xFF69DEED);
                solid(1.46f,surface-.08f,2.1f,.13f,.11f,7.6f,0xFFA3F4FF,0xFF69DEED);
                solid(14.41f,surface-.08f,2.1f,.13f,.11f,7.6f,0xFFA3F4FF,0xFF69DEED);
            }
        }

        private void rakes(float p, float level, boolean close) {
            float depth = CellMotion.electrodeY(level, p);
            boolean underLoad = level > 0 && CellMotion.current(p) > .35f;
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
                if (underLoad) lamp(x-.68f,14.49f,9.02f,1.36f,.41f,1.39f,LIVE,8);
            }
        }

        private void work(VesselRenderer.State state, boolean close) {
            float p = state.phase, level = state.level;
            int recipe = state.recipe;
            float release = state.ejecting ? CellMotion.eject(p) : 0;
            float current = CellMotion.current(p);
            float surface = CellMotion.surface(level);
            Port main = Port.product(state.outlets);
            float x = main.x * 5.93f * release;
            float y = CellMotion.trayY(level, p) + release * (main.y > 0 ? 4.3f : main.y < 0 ? -9.9f : 0f);
            float z = 7.4f + (main.z * 5.98f - 1.1f) * release;
            // A complete discharge window still shows its wafer after the tank has been debited.
            if (p > .03f && p < .985f) {
                int product = switch (recipe) {
                    case 2 -> SILVER;
                    case 3 -> BRASS;
                    case 4 -> NICKEL;
                    default -> VIOLET;
                };
                float amount = CellMotion.eased(p,.22f,.72f);
                solid(x+6.02f,y-.52f,z-.05f,3.96f,.42f,3.22f,NICKEL,DARK);
                solid(x+6.41f,y,z+.23f,3.18f,.38f,2.67f,amount < .2f ? BRASS : product,
                        amount < .2f ? COPPER : WAFER);
                if (close && amount >= .2f) {
                    solid(x+7.52f,y+.38f,z+.55f,.94f,.22f,1.98f,SILVER,product);
                    solid(x+6.9f,y+.39f,z+1.1f,2.2f,.2f,.73f,SILVER,product);
                }
                if (release > .08f && release < .98f) {
                    // Present the smaller stream on the actual side, not a permanently
                    // right-handed chute. The physical belt owns all motion past the rim.
                    Port by = Port.residue(state.outlets);
                    float part = CellMotion.eased(release, .08f, .98f);
                    boolean iron = recipe == 2 || recipe == 4;
                    solid(7.46f + by.x * 7f * part, 10.43f + by.y * part * (by.y > 0 ? 4.6f : 10f),
                            4.26f + (by.z * 7f + 3.22f) * part, 1,.79f,1,
                            iron ? SILVER : BRASS, iron ? NICKEL : COPPER);
                }
            }
            if (!close || level <= 0) return;
            if (current > .05f) for (int i = 0; i < 7; i++) {
                float f = (p * 5 + i / 7f) % 1;
                float px = (i % 2 == 0 ? 5.2f : 10.65f) + (i % 3) * .2f;
                float radius = (.18f + .24f * f) * current;
                lamp(px, surface - .23f + f * .78f, 2.2f + i,
                        radius, radius, radius, 0xFFB9F8F1, 7);
            }
        }

        private void backup(int outlets) {
            // A belt or the top rail used to conceal a stopped side, especially the
            // front one. The bar rises above both, without drawing any phantom cargo.
            var parts = CellShutter.parts(outlets);
            int lit = LightCoordsUtil.lightCoordsWithEmission(light, 8);
            for (int i = 0; i < parts.size(); i++) {
                var part = parts.get(i);
                boolean frame = part.face() == CellShutter.Face.FRAME;
                boolean ivory = part.face() == CellShutter.Face.IVORY;
                int top = frame ? 0xFF4F6579 : ivory ? 0xFFFFF1C1 : 0xFFFF7746;
                int wall = frame ? DARK : ivory ? 0xFFE2CE97 : 0xFFFF4826;
                LiquidMesh.solid(eye, pose, sink, frame ? light : lit,
                        part.x(), part.y(), part.z(), part.x()+part.w(), part.y()+part.h(), part.z()+part.d(),
                        top, wall, DARK);
            }
        }

        private void signal(int mode, boolean boosted) {
            // The fault has a location and a shape, not just a colour. These marks are
            // visible from above and remain honest on a stationary or unloaded line.
            switch (mode) {
                case ProcessBuffer.RUNNING -> {
                    lamp(6.4f,13.84f,13.55f,3.2f,.58f,.64f,LIVE,7);
                    if (boosted) lamp(6.4f,14.02f,12.85f,3.2f,.4f,.42f,LIVE,7);
                }
                case ProcessBuffer.DRY -> {
                    // A dry cut-out opens like the empty sight glass. From behind,
                    // both prongs are above the cap instead of buried below a belt.
                    int dry = 0xFF62BAFF;
                    lamp(6.36f,14.07f,12.90f,3.28f,.49f,.95f,dry,8);
                    for (int i = 0; i < 2; i++) {
                        lamp(6.36f+i*2.54f,14.56f,12.90f,.74f,1.24f,.95f,dry,8);
                        lamp(2.85f+i*8.32f,10.30f,1.11f,1.98f,.65f,.93f,dry,7);
                    }
                }
                case ProcessBuffer.UNPOWERED -> {
                    // Open knife contacts, one on each busbar. No working glow or arc.
                    for (int i = 0; i < 2; i++) {
                        float x = 3.13f + i * 8;
                        lamp(x,14.54f,8.78f,1.74f,.73f,.83f,BRASS,8);
                        lamp(x,14.87f,10.70f,1.74f,.99f,.80f,BRASS,8);
                    }
                }
                case ProcessBuffer.JAMMED -> lamp(6.37f,14.07f,12.92f,3.26f,.73f,.95f,0xFFFF5234,9);
                case ProcessBuffer.NO_STOCK -> lamp(7.2f,14.03f,13.29f,1.6f,.41f,.83f,NICKEL,3);
                case ProcessBuffer.PAUSED -> {
                    lamp(6.92f,14.02f,12.85f,.62f,.66f,1.16f,SILVER,3);
                    lamp(8.43f,14.02f,12.85f,.62f,.66f,1.16f,SILVER,3);
                }
            }
        }
    }
}
