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
    private static final int NICKEL = 0xFF92BBC4, SILVER = 0xFFCAEBE9, LIVE = 0xFF76CCBE;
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
            boolean blocked = state.mode == ProcessBuffer.JAMMED;
            if (blocked) {
                var port = Port.blocked(state.outlets);
                if (!mid || (port != Port.UP && port != Port.REAR)) bath.barrier(CellShutter.trip(state.outlets), state.cellLens);
            } else bath.signal(state.mode, state.boosted, state.cellLens);
            if (mid) {
                if (close && state.intake != null && state.arrival > 0 && state.band >= 0 && state.level > 0)
                    bath.inlet(state.intake, state.level, state.arrival, CellJet.dose(state.band), state.directValve);
                bath.rakes(state.phase, state.level, close, state.active);
                if (state.cargo != null) bath.work(state, state.cargo);
                if (blocked) bath.barrier(CellShutter.parts(state.outlets), state.cellLens);
            }
            if (state.level > 0 && !close) bath.water(state.level, false);
        });
        if (close && state.cargo != null) state.cargo.submit(poses, out, state.lightCoords);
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

        /// The water inlet and the production stroke are independent. Only an observed,
        /// committed delivery can disturb the meniscus, even while the cell is idle.
        /// A flush valve feeds through the wall; only a fitted pipe has a lip to drip from.
        private void inlet(Port side, float level, float strength, CellJet jet, boolean directValve) {
            float surface = CellMotion.surface(level);
            var nozzle = CellSocket.spout(side);
            float x = nozzle.x(), z = nozzle.z(), tip = nozzle.lip(), gap = tip-surface;
            float age = 1-strength, r = jet.radius();
            boolean submerged = directValve || gap < .38f;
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
                    translucent ? 0x7254BACC : 0xFF3BA6C1, translucent ? 0xBA218AC3 : 0xFF216F9A, 0xFF163E65);
            if (translucent) {
                solid(2.15f,surface-.08f,1.36f,11.7f,.11f,.13f,0xD18CD5DF,0xB450B8CB);
                solid(2.15f,surface-.08f,10.57f,11.7f,.11f,.13f,0xD18CD5DF,0xB450B8CB);
                solid(1.46f,surface-.08f,2.1f,.13f,.11f,7.6f,0xD18CD5DF,0xB450B8CB);
                solid(14.41f,surface-.08f,2.1f,.13f,.11f,7.6f,0xD18CD5DF,0xB450B8CB);
            }
        }

        private void rakes(float p, float level, boolean close, boolean powered) {
            float depth = CellMotion.electrodeY(level, p);
            boolean underLoad = powered && level > 0 && depth < CellMotion.surface(level) && CellMotion.current(p) > .35f;
            for (int pole = 0; pole < 2; pole++) {
                float x = 4 + 8 * pole;
                int plate = pole == 0 ? COPPER : NICKEL;
                int tip = pole == 0 ? BRASS : SILVER;
                if (close) {
                    solid(x-1.42f,depth+.77f,4.35f,2.84f,.8f,5.25f,tip,plate);
                    for (int tooth = 0; tooth < 3; tooth++) {
                        float z = 4.5f + tooth * 1.85f;
                        solid(x-.48f,depth,z,.96f,12.6f-depth,1.23f,tip,plate);
                        if (underLoad && tooth == 1) lamp(x-.53f,depth-.04f,z-.04f,1.06f,.22f,1.31f,LIVE,5);
                    }
                } else {
                    solid(x-.67f,depth,4.4f,1.34f,12.6f-depth,5.1f,tip,plate);
                }
            }
        }

        private void work(VesselRenderer.State state, CellTray.Frame load) {
            // The two lips straddle an open centre. A downward discharge passes
            // between them, not through a plate. End the travel at the block face:
            // the receiving belt / hopper owns anything beyond that point.
            float y = load.trayY(), z = load.trayZ();
            solid(6.02f,y-.44f,z-1.92f,3.96f,.42f,.63f,NICKEL,DARK);
            solid(6.02f,y-.44f,z+1.29f,3.96f,.42f,.63f,NICKEL,DARK);
            var plate = load.plate();
            if (plate.icon() == null) {
                // A resource pack may lack a model. For ambiguous salvage feed
                // show a stack of sheared scrap, not a guessed shaft or cable.
                int recipe = state.recipe;
                if (recipe == 4 && !load.finished()) {
                    for (int strip = 0; strip < 3; ++strip)
                        solid(6.50f,plate.y(),z-1.35f+.99f*strip,3,.43f,.66f,strip == 1 ? COPPER : NICKEL,DARK);
                } else {
                    int top = recipe == 2 ? SILVER : load.finished() && recipe == 1 ? VIOLET : BRASS;
                    billet(plate,top,top == SILVER ? NICKEL : top == VIOLET ? WAFER : COPPER);
                }
            }
            var by = load.scrap();
            if (by != null && by.icon() == null) {
                boolean iron = state.recipe == 2 || state.recipe == 4;
                billet(by,iron ? SILVER : BRASS,iron ? NICKEL : COPPER);
            }
            if (state.effervescent) fizz(state.phase,state.level);
        }

        private void billet(CellTray.Piece piece, int face, int edge) {
            float w = piece.span();
            solid(piece.x()-w*.5f,piece.y(),piece.z()-w*.38f,w,piece.thickness(),w*.76f,face,edge);
        }

        /// Two short wakes and four pin bubbles, all driven by the paid stroke.
        /// No particles in the world, no idle scroll, no effect out of the bath.
        private void fizz(float p, float level) {
            float current = CellMotion.current(p);
            if (current <= .05f) return;
            float surface = CellMotion.surface(level);
            float tip = CellMotion.electrodeY(level,p);
            if (tip >= surface) return;
            float wet = Math.min(1,(surface-tip)*3) * current;
            for (int i = 0; i < 4; i++) {
                float f = (p*3.2f + .618f*i) % 1;
                float side = i%2 == 0 ? -1 : 1;
                float x = 8 + side*(2.84f-.19f*f);
                float z = 4.95f + (i/2)*2.08f + f*.64f;
                float size = wet*(.12f + .17f*f);
                float y = Math.max(tip,surface-1.38f);
                y += f*(surface-y+.19f);
                if (size > .035f && f < .94f)
                    solid(x-size*.5f,y,z-size*.5f,size,size,size,0xFFC2E9DF,0xFF82CFD7);
                float w = 3.5f*wet*f*(1-f);
                if (w < .09f) continue;
                float dz = z + .33f*f;
                LiquidMesh.cap(pose,sink,light,x-w*.53f,surface+.049f,dz,x+w*.53f,dz+.13f,0xFF88D4D9);
                LiquidMesh.cap(pose,sink,light,x-w*.25f,surface+.049f,dz+.17f,x+w*.4f,dz+.27f,0xFF6DBCCA);
            }
        }

        private void barrier(java.util.List<CellShutter.Part> parts, RunLight.Lens lens) {
            // A belt or the top rail used to conceal a stopped side, especially the
            // front one. The bar rises above both, without drawing any phantom cargo.
            int lit = lens.light(light);
            for (int i = 0; i < parts.size(); i++) {
                var part = parts.get(i);
                boolean frame = part.face() == CellShutter.Face.FRAME;
                boolean ivory = part.face() == CellShutter.Face.IVORY;
                int top = frame ? 0xFF4F6579 : ivory ? 0xFFFFE5B5 : lens.top();
                int wall = frame ? DARK : ivory ? 0xFFD2B37B : lens.side();
                LiquidMesh.solid(eye, pose, sink, frame ? light : lit,
                        part.x(), part.y(), part.z(), part.x()+part.w(), part.y()+part.h(), part.z()+part.d(),
                        top, wall, frame ? DARK : lens.shade());
            }
        }

        private void pilot(float x, float y, float z, float w, float h, float d, RunLight.Lens lens) {
            LiquidMesh.solid(eye,pose,sink,lens.light(light),x,y,z,x+w,y+h,z+d,lens.top(),lens.side(),lens.shade());
        }

        private void signal(int mode, boolean boosted, RunLight.Lens lens) {
            // The fault has a location and a shape, not just a colour. These marks are
            // visible from above and remain honest on a stationary or unloaded line.
            switch (mode) {
                case ProcessBuffer.RUNNING -> {
                    pilot(6.4f,13.84f,13.55f,3.2f,.58f,.64f,lens);
                    if (boosted) pilot(6.4f,14.02f,12.85f,3.2f,.4f,.42f,lens);
                }
                case ProcessBuffer.DRY -> {
                    // A dry cut-out opens like the empty sight glass. From behind,
                    // both prongs are above the cap instead of buried below a belt.
                    int dry = 0xFF6EABC4;
                    lamp(6.36f,14.07f,12.90f,3.28f,.49f,.95f,dry,4);
                    for (int i = 0; i < 2; i++) {
                        lamp(6.36f+i*2.54f,14.56f,12.90f,.74f,1.24f,.95f,dry,4);
                        lamp(2.85f+i*8.32f,10.30f,1.11f,1.98f,.65f,.93f,dry,4);
                    }
                }
                case ProcessBuffer.UNPOWERED -> {
                    // Open knife contacts, one on each busbar. No working glow or arc.
                    for (int i = 0; i < 2; i++) {
                        float x = 3.13f + i * 8;
                        solid(x,14.54f,8.78f,1.74f,.73f,.83f,COPPER,DARK);
                        solid(x,14.87f,10.70f,1.74f,.99f,.80f,COPPER,DARK);
                    }
                    pilot(6.4f,13.84f,13.55f,3.2f,.58f,.64f,lens);
                }
                case ProcessBuffer.NO_STOCK -> pilot(7.2f,14.03f,13.29f,1.6f,.41f,.83f,lens);
                case ProcessBuffer.PAUSED -> {
                    pilot(6.92f,14.02f,12.85f,.62f,.66f,1.16f,lens);
                    pilot(8.43f,14.02f,12.85f,.62f,.66f,1.16f,lens);
                }
                default -> pilot(6.4f,13.84f,13.55f,3.2f,.58f,.64f,lens);
            }
        }
    }
}
