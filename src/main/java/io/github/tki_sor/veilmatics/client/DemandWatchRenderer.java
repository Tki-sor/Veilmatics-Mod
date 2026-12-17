package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.DemandWatchBlock;
import io.github.tki_sor.veilmatics.server.DemandDial;
import io.github.tki_sor.veilmatics.server.ConduitHost;
import io.github.tki_sor.veilmatics.server.LoomContents;
import io.github.tki_sor.veilmatics.server.LoomGeometry;
import io.github.tki_sor.veilmatics.server.LoomPart;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import java.util.WeakHashMap;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import io.github.tki_sor.veilmatics.simulation.DemandWatch;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class DemandWatchRenderer implements BlockEntityRenderer<DemandDial, DemandWatchRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.DEMAND_DIAL.getId(),
                () -> (BlockEntityRendererProvider<DemandDial, State>) context -> new DemandWatchRenderer());
    }

    /// An insulating shoe needs a physical landing, even when a different
    /// pipe crosses above the selected cable. Cache in the renderer (not
    /// the save); a remade elbow or a different pickup invalidates the fit.
    private record Bracket(LoomContents.Geometry layout, LoomPart wire, float foot) {}
    private final WeakHashMap<DemandDial, Bracket> mounts = new WeakHashMap<>();

    private float landing(DemandDial dial, LoomContents.Geometry layout, LoomPart wire, Vec3 centre) {
        var previous = mounts.get(dial);
        if (previous != null && previous.layout == layout && previous.wire == wire) return previous.foot;
        double x = Math.clamp(centre.x, 4, 12), z = Math.clamp(centre.z, 4, 12);
        double height = centre.y + 1.76;
        for (var form : layout.forms()) {
            for (var b : form.boxes()) {
                if (b.maxY > height && b.minX < x + .98 && b.maxX > x - .98
                        && b.minZ < z + .98 && b.maxZ > z - .98) height = b.maxY;
            }
        }
        // The collision envelope includes a 3/8 px collar on plain spans.
        float bottom = (float) (height - 16.40);
        mounts.put(dial, new Bracket(layout, wire, bottom));
        return bottom;
    }

    public static final class State extends BlockEntityRenderState {
        float yaw, needle, tapX, tapY, tapZ, foot;
        boolean overBelt;
        int held, set, strip;
        boolean alarm, near, mounted, sleeve, storage;
        SolidView eye = SolidView.RELATIVE;
        RunLight.Lens current = RunLight.OFF.still();
    }


    @Override public State createRenderState() { return new State(); }

    @Override public boolean shouldRender(DemandDial entity, Vec3 camera) {
        return entity.getBlockPos().getY() <= WorkshopCutaway.ceiling()
                && BlockEntityRenderer.super.shouldRender(entity, camera);
    }

    @Override public void extractRenderState(DemandDial dial, State state, float fraction, Vec3 camera,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(dial, state, fraction, camera, overlay);
        var level = dial.getLevel();
        var block = dial.getBlockState();
        var watch = dial.watch();
        var pos = dial.getBlockPos();
        var face = block.getValue(DemandWatchBlock.OUTPUT);
        state.yaw = 180 - face.toYRot();
        state.eye = SolidView.facing(camera.x - pos.getX() - .5, camera.y - pos.getY() - .5,
                camera.z - pos.getZ() - .5, face.getStepX(), face.getStepZ());
        state.near = pos.distToCenterSqr(camera) < 24 * 24;
        var below = level == null ? null : level.getBlockState(pos.below());
        var tap = dial.pickup();
        state.tapY = 0;
        if (tap != null) {
            var centre = LoomGeometry.centre(tap);
            float dx = (float) centre.x - 8, dz = (float) centre.z - 8;
            state.tapX = 8 + dz * face.getStepX() - dx * face.getStepZ();
            state.tapZ = 8 - dx * face.getStepX() - dz * face.getStepZ();
            state.tapY = (float) centre.y - 16;
            state.overBelt = below != null && below.getValueOrElse(TransportBlock.UNDER, false);
            state.foot = !state.overBelt && level != null && level.getBlockEntity(pos.below()) instanceof ConduitHost host
                    ? landing(dial, host.conduits().geometry(), tap, centre) : 0;
        }
        state.storage = DemandDial.storage(below);
        state.mounted = state.storage ? watch.reserve() && !watch.incomplete()
                : !watch.reserve() && below != null && (PowerCableBlock.isConductor(below) || tap != null);
        state.sleeve = state.near && below != null && below.getBlock() instanceof PowerCableBlock;
        state.alarm = block.getValue(DemandWatchBlock.TRIPPED);
        state.current = (!state.mounted ? RunLight.OFF : watch.reading() > 0 ? RunLight.WORK : RunLight.IDLE).still();
        state.needle = !state.mounted || level == null ? 0 : WorkshopMotion.reduced() ? watch.reading()
                : dial.needle(level.getGameTime(), fraction);
        state.held = watch.incomplete() ? 0 : watch.peak();
        state.set = watch.threshold();
        state.strip = state.mounted ? watch.strip() : 0;
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, state.yaw);
        poses.scale(1f/16, 1f/16, 1f/16);
        poses.translate(-8, 0, -8);
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (pose, sink) -> draw(pose, sink, state));
        poses.popPose();
    }

    private static void draw(PoseStack.Pose pose, VertexConsumer out, State s) {
        int light = s.lightCoords;
        if (s.mounted && s.tapY < 0) {
            if (s.overBelt) {
                // Keep the full center and all four side inlets clear. Two
                // opposite corner feet and a cantilever over the belt bed.
                for (int i = 0; i < 2; ++i) {
                    float edge = i == 0 ? 1.15f : 14.85f;
                    float lo = i == 0 ? .54f : 10.55f;
                    LiquidMesh.solid(s.eye,pose,out,light,edge-.59f,-9.44f,edge-.59f,edge+.59f,-.80f,edge+.59f,
                            0xFF608188,0xFF38545B,0xFF152731);
                    LiquidMesh.solid(s.eye,pose,out,light,lo,-.97f,lo,lo+4.91f,.08f,lo+4.91f,
                            0xFF658389,0xFF39505B,0xFF172632);
                }
            } else if (s.foot < -.45f) {
                float x = Math.clamp(s.tapX, 4, 12), z = Math.clamp(s.tapZ, 4, 12);
                LiquidMesh.solid(s.eye,pose,out,light,x-.95f,s.foot,z-.95f,x+.95f,.08f,z+.95f,
                        0xFF899C99,0xFF415B62,0xFF1A3037);
                if (s.near && s.foot < -3) LiquidMesh.solid(s.eye,pose,out,light,x-1.25f,-1.28f,z-1.25f,x+1.25f,.04f,z+1.25f,
                        0xFF9BA9A3,0xFF344A55,0xFF132431);
            }
            // Only the actual current transformer is copper.
            if (s.near) {
                float x = s.tapX, y = s.tapY, z = s.tapZ;
                LiquidMesh.solid(s.eye,pose,out,light,x-1.81f,y-1.81f,z-1.81f,x+1.81f,y+1.81f,z+1.81f,
                        0xFFC49157,0xFF805030,0xFF453832);
                LiquidMesh.solid(s.eye,pose,out,light,x-1.86f,y-.75f,z-1.86f,x+1.86f,y+.75f,z+1.86f,
                        0xFF627679,0xFF36505B,0xFF142936);
                LiquidMesh.cap(pose,out,s.current.light(light),x-.9f,y+1.84f,z-.9f,x+.9f,z+.9f,s.current.top());
            }
        } else if (s.mounted) {
            /// Reach the three-pixel run as well as the taller elbow and bridge casings.
            LiquidMesh.solid(s.eye,pose,out,light,6.75f,s.storage ? -.75f : -7.25f,6.75f,9.25f,.1f,9.25f,
                    0xFFDFA565,0xFF91603A,0xFF30242B);
            if (s.sleeve) LiquidMesh.solid(s.eye,pose,out,light,5.7f,-6.625f,5.7f,10.3f,-4.35f,10.3f,
                    0xFF8D9E9D,0xFF3D535E,0xFF15212D);
        }
        int bright = RunLight.FULL.still().light(light);
        if (s.storage && s.near && s.eye.y() > 9.5) {
            // Differentiate the storage pickup without covering the pointer sweep.
            LiquidMesh.cap(pose,out,light,6.82f,9.59f,11.25f,9.18f,11.73f,0xFFA9D2C4);
            LiquidMesh.cap(pose,out,light,6.82f,9.59f,11.96f,9.18f,12.44f,0xFFCF9E72);
        }
        if (s.alarm) LiquidMesh.solid(s.eye,pose,out,bright,6.7f,8.8f,.11f,9.3f,9.91f,.99f,
                0xFFFFBE72,0xFFDC6747,0xFF8C382A);
        if (s.eye.y() <= 9.5) return;
        if (s.near && s.tapY < 0) {
            // Three short notches mirror the height of the selected conductor.
            int active = s.tapY > -6 ? 0 : s.tapY > -11 ? 1 : 2;
            for (int row = 0; row < 3; row++) {
                float z = 11.45f + .83f * row;
                LiquidMesh.cap(pose,out,light,12.2f,9.6f,z,13.7f,z+.48f,
                        row == active ? 0xFFE4AF6B : 0xFF324954);
            }
        }
        /// Three concentric bands keep the setting, peak and live needle distinct.
        if (s.near) {
            for (int i=0; i<=8; ++i) {
                boolean major = (i & 1) == 0;
                ray(pose,out,light,DemandWatch.MAX*i/8f,9.555f,
                        major ? 4.83f : 5.18f,5.62f,major ? .33f : .18f,major ? 0xFFFFE4BB : 0xFFA3AC9B);
            }
            for (int i=0; i<DemandWatch.HISTORY; ++i) {
                int value = s.strip >>> (i*4) & 15;
                float x = 4.12f+i;
                LiquidMesh.cap(pose,out,bright,x,9.59f,2.22f,x+.76f,2.33f+value*.099f,
                        value == 0 ? 0xFF394F59 : value < 8 ? 0xFF489888 : 0xFF7CCDBF);
            }
        }
        ray(pose,out,bright,s.set,9.66f,5.73f,6.58f,1.04f,0xFFE77355);
        ray(pose,out,bright,s.held,9.725f,4.77f,5.61f,.72f,0xFFE4AE68);
        ray(pose,out,light,s.needle,9.825f,.48f,4.7f,.86f,0xFF08232D);
        ray(pose,out,s.current.light(light),s.needle,9.95f,.48f,4.63f,.54f,s.current.top());
    }

    private static void ray(PoseStack.Pose pose, VertexConsumer out, int light,
                            float watts, float y, float r0, float r1, float width, int colour) {
        double rad = Math.toRadians(20 + 140 * watts / DemandWatch.MAX);
        float x = (float)Math.cos(rad), z = (float)Math.sin(rad);
        for (int i=0; i<4; ++i) {
            float radius = i<2 ? r0 : r1, side = i==0 || i==3 ? -width*.5f : width*.5f;
            out.addVertex(pose,8 + radius*x - side*z, y,6.45f + radius*z + side*x)
                    .setColor(colour).setUv(LiquidMesh.WHITE,LiquidMesh.WHITE)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,0,1,0);
        }
    }
}
