package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import io.github.tki_sor.veilmatics.server.MoonLensBlock;
import io.github.tki_sor.veilmatics.server.MoonLensBlock.Eye;
import net.minecraft.core.Direction;

/// Three cast petals have a common pivot. The exposed wheel opens upward;
/// the indoor wheel folds downward into the vessel. A dart is only drawn
/// between the pair after an actual moonlight increment on the server.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class MoonLensRenderer implements BlockEntityRenderer<Eye, MoonLensRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.MOON_EYE.getId(),
                () -> (BlockEntityRendererProvider<Eye, State>) context -> new MoonLensRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        float yaw, pulse, age;
        int span;
        boolean down, close;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public boolean shouldRender(Eye mount, Vec3 camera) {
        return mount.getBlockPos().getY() <= WorkshopCutaway.ceiling()
                && BlockEntityRenderer.super.shouldRender(mount, camera);
    }

    @Override public void extractRenderState(Eye eye, State state, float partial, Vec3 camera,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(eye, state, partial, camera, overlay);
        var level = eye.getLevel();
        var pos = eye.getBlockPos();
        var block = eye.getBlockState();
        state.down = level != null && MoonLensBlock.receiver(level, pos);
        Direction side = level == null ? block.getValue(MoonLensBlock.FACING) : eye.renderSide(level, state.down);
        state.yaw = 180 - side.toYRot();
        state.close = pos.distToCenterSqr(camera) < 24 * 24;
        state.age = level == null || side != eye.beam() ? 1 : eye.age(level.getGameTime(), partial);
        state.span = state.age < 1 && state.down ? eye.distance() : 0;
        float f = state.down ? state.age * 1.36f - .36f : state.age * 1.4f;
        state.pulse = f <= 0 || f >= 1 ? 0 : 4 * f * (1 - f);
    }

    @Override public void submit(State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        poses.pushPose();
        poses.translate(.5f, 9.25f/16, .5f);
        poses.rotateDegrees(Axis.YP, s.yaw);
        poses.scale(1f/16, 1f/16, 1f/16);
        var solid = RenderTypes.entitySolid(LiquidMesh.SPRITE);
        out.submitCustomGeometry(poses, solid, (p, v) -> bridge(p, v, s));
        for (int i = 0; i < 3; i++) {
            poses.pushPose();
            poses.rotateDegrees(Axis.YP, 120 * i + (s.down ? 60 : 0));
            poses.translate(0, .5f, 2.85f);
            poses.rotateDegrees(Axis.XP, (s.down ? 49 : 14) + s.pulse * (s.down ? -20 : 18));
            out.submitCustomGeometry(poses, solid, (p,v) -> blade(p,v,s));
            poses.popPose();
        }
        poses.popPose();
    }

    private static void blade(PoseStack.Pose p, VertexConsumer v, State s) {
        int l = s.lightCoords;
        int lit = LightCoordsUtil.lightCoordsWithEmission(l, s.pulse > .12f ? 13 : 6);
        LiquidMesh.volume(p,v,l, -1.5f,0,-.5f,1.5f,2.4f,.75f, 0xFFEDBA6C,0xFF9B583D,0xFF512F31);
        LiquidMesh.volume(p,v,l, -1.28f,1.68f,-1.14f,1.28f,4.15f,.24f, 0xFFD2BCFC,0xFF7365B1,0xFF34295F);
        LiquidMesh.volume(p,v,lit, -.8f,3.85f,-1.42f,.8f,5.15f,-.45f,
                0xFFFFF6D6,0xFFC5D2FF,0xFF6C71B0);
        if (s.close) {
            LiquidMesh.volume(p,v,l, -1.32f,2.26f,.21f,1.32f,3.24f,.56f, 0xFFFDDA83,0xFFBC753F,0xFF482731);
            LiquidMesh.volume(p,v,lit, -.48f,1.5f,-1.24f,.48f,3.27f,-.88f, 0xFFFFFBDF,0xFFD8CEFF,0xFFA17BCE);
        }
    }

    private static void bridge(PoseStack.Pose p, VertexConsumer v, State s) {
        int l = s.lightCoords;
        int warm = LightCoordsUtil.lightCoordsWithEmission(l, s.pulse > .15f ? 12 : 4);
        LiquidMesh.volume(p,v,l, -4.91f,-.86f,-.9f,4.91f,.86f,.9f, 0xFFFFCC70,0xFFB76C46,0xFF574256);
        LiquidMesh.volume(p,v,l, -2.75f,-2.55f,-2.75f,2.75f,1.52f,2.75f, 0xFF6763A4,0xFF443A63,0xFF1B213A);
        LiquidMesh.volume(p,v,warm,-1.65f,-3.25f,-1.65f,1.65f,2.14f,1.65f,
                0xFFECE2FF,0xFFB6B7F4,0xFF6C68BB);
        LiquidMesh.volume(p,v,l, -2.14f,-2.11f,-4.43f,2.14f,2.11f,-2.67f, 0xFFF7C576,0xFFB26A3F,0xFF62385A);
        LiquidMesh.volume(p,v,warm, -1.51f,-1.51f,-4.98f,1.51f,1.51f,-4.4f,
                s.pulse > .1f ? 0xFFFFFFFF : 0xFFC4A8E7, s.pulse > .1f ? 0xFFCEEDFF : 0xFF675AA8,0xFF464680);
        if (s.close) {
            LiquidMesh.cap(p,v,warm,-1.05f,2.15f,-1.05f,1.05f,1.05f, s.down ? 0xFF6DE5CF : 0xFFFFE19B);
            LiquidMesh.volume(p,v,warm, -.72f,-.72f,-5.09f,.72f,.72f,-4.87f,
                    0xFF886FC7,0xFFFFF2E7,0xFF645184);
            LiquidMesh.volume(p,v,l,-1.91f,-1.85f,2.69f,1.91f,1.59f,3.3f,
                    0xFFB49358,0xFF684543,0xFF292039);
        }
        if (s.span == 0 || s.age >= .87f) return;
        // Only the receiving half owns this segment. The beam crosses
        // a glass wall as three tapered silver dashes, never a solid pipe.
        int bright = LightCoordsUtil.lightCoordsWithEmission(l, 15);
        float start = 5.18f - 16 * s.span, end = -5.18f;
        float distance = end-start;
        float progress = Math.min(1, s.age / .73f);
        float head = start + distance * progress;
        float tail = Math.max(start, head - 2.1f - distance * .22f);
        if (s.age < .73f && head > tail + .1f) {
            LiquidMesh.volume(p,v,bright, -.25f,-.25f,tail,.25f,.25f,head,0xFFF4EBFF,0xFFD2BFFF,0xFF9478DE);
            LiquidMesh.volume(p,v,bright, -.58f,-.58f,head-1,.58f,.58f,head+.33f,0xFFFFFFFF,0xFFD5F4FF,0xFF9683E6);
        }
        if (!s.close) return;
        for (int i = 0; i < 3; i++) {
            float z = head - 3 - (3 + i)*i;
            if (z < start || z > end) continue;
            float x = i == 1 ? -.93f : .93f, y = i == 0 ? .61f : -.61f;
            LiquidMesh.volume(p,v,bright,x-.21f,y-.21f,z-.62f,x+.21f,y+.21f,z+.62f,
                    0xFFECE6FF,0xFFC1A3F9,0xFF8F76F0);
        }
    }
}
