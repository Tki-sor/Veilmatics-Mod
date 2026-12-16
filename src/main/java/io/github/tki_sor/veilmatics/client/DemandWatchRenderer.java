package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.DemandWatchBlock;
import io.github.tki_sor.veilmatics.server.DemandDial;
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
import net.minecraft.util.LightCoordsUtil;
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

    public static final class State extends BlockEntityRenderState {
        float yaw, needle;
        int held, set, strip;
        boolean alarm, near, stem;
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
        state.yaw = 180 - block.getValue(DemandWatchBlock.OUTPUT).toYRot();
        state.alarm = block.getValue(DemandWatchBlock.TRIPPED);
        state.needle = dial.needle(level == null ? 0 : level.getGameTime(), fraction);
        state.held = watch.peak();
        state.set = watch.threshold();
        state.strip = watch.strip();
        state.near = dial.getBlockPos().distToCenterSqr(camera) < 24 * 24;
        state.stem = level != null && level.getBlockState(dial.getBlockPos().below()).getBlock() instanceof PowerCableBlock;
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, state.yaw);
        poses.scale(1f/16, 1f/16, 1f/16);
        poses.translate(-8, 0, -8);
        // One solid pass: jaws, coloured pins, dial, drag hand and running strip.
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (pose, sink) -> draw(pose, sink, state));
        poses.popPose();
    }

    private static void draw(PoseStack.Pose pose, VertexConsumer out, State s) {
        int bright = LightCoordsUtil.lightCoordsWithEmission(s.lightCoords, 11);
        if (s.stem) {
            LiquidMesh.volume(pose, out, s.lightCoords, 6.75f,-6,6.75f,9.25f,.1f,9.25f,
                    0xFFDFA565,0xFF91603A,0xFF30242B);
            if (s.near) LiquidMesh.volume(pose, out, s.lightCoords, 5.7f,-5.95f,5.7f,10.3f,-4.35f,10.3f,
                    0xFF8D9E9D,0xFF3D535E,0xFF15212D);
        }
        if (s.alarm) LiquidMesh.volume(pose, out, bright, 6.7f,8.8f,.11f,9.3f,9.91f,.99f,
                0xFFFFBE59,0xFFFF4730,0xFF8C2818);
        // The three radial bands never cover one another. When the current
        // has just set a record, all three tips still read independently.
        if (s.near) {
            for (int i=0; i<=8; ++i) {
                boolean major = (i & 1) == 0;
                ray(pose,out,s.lightCoords,DemandWatch.MAX*i/8f,9.555f,
                        major ? 4.83f : 5.18f,5.62f,major ? .33f : .18f,major ? 0xFFFFE4BB : 0xFFA3AC9B);
            }
            for (int i=0; i<DemandWatch.HISTORY; ++i) {
                int value = s.strip >>> (i*4) & 15;
                float x = 4.12f+i;
                LiquidMesh.cap(pose,out,bright,x,9.59f,2.22f,x+.76f,2.33f+value*.099f,
                        value == 0 ? 0xFF394F59 : value < 8 ? 0xFF56BFAC : 0xFF85E8CC);
            }
        }
        ray(pose,out,bright,s.set,9.66f,5.73f,6.58f,1.04f,0xFFFF553A);
        ray(pose,out,bright,s.held,9.725f,4.77f,5.61f,.72f,0xFFFFB235);
        ray(pose,out,s.lightCoords,s.needle,9.825f,.48f,4.7f,.86f,0xFF08232D);
        ray(pose,out,bright,s.needle,9.95f,.48f,4.63f,.54f,0xFF73F4CE);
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
