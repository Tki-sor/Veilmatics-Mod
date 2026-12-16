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
import io.github.tki_sor.veilmatics.server.MoonPath;
import io.github.tki_sor.veilmatics.simulation.PrismFlight;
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
        PrismFlight path = PrismFlight.EMPTY;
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
        state.path = state.age < .81f && state.down ? eye.track() : PrismFlight.EMPTY;
        float f = state.down ? state.age * 1.36f - .36f : state.age * 1.4f;
        state.pulse = f <= 0 || f >= 1 ? 0 : 4 * f * (1 - f);
    }

    @Override public void submit(State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        poses.pushPose();
        poses.translate(.5f, 9.25f/16, .5f);
        poses.scale(1f/16, 1f/16, 1f/16);
        var solid = RenderTypes.entitySolid(LiquidMesh.SPRITE);
        if (s.path.legs() != 0) out.submitCustomGeometry(poses, solid, (p,v) -> flight(p,v,s));
        poses.rotateDegrees(Axis.YP, s.yaw);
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
            oculus(p,v,s);
            LiquidMesh.volume(p,v,warm, -.72f,-.72f,-5.09f,.72f,.72f,-4.87f,
                    0xFF886FC7,0xFFFFF2E7,0xFF645184);
            LiquidMesh.volume(p,v,l,-1.91f,-1.85f,2.69f,1.91f,1.59f,3.3f,
                    0xFFB49358,0xFF684543,0xFF292039);
        }
    }

    /// One source pulse crossing up to two existing right-angle prisms.
    /// Geometry is walked in world axes from the receiver back outwards.
    /// Tail and core clip independently at each joint, never diagonally.
    private static void flight(PoseStack.Pose p, VertexConsumer v, State s) {
        int bright = LightCoordsUtil.lightCoordsWithEmission(s.lightCoords, 15);
        float span = s.path.distance() * 16f;
        float head = 5 + (span - 10) * (1 - s.age / .81f);
        float size = Math.min(15, span * .18f);
        float x = 0, y = -.66f, z = 0;
        for (int leg = 0; leg < s.path.legs(); leg++) {
            Direction axis = MoonPath.ray(s.path, leg);
            int length = 16 * s.path.span(leg);
            float lo = leg == 0 ? 5 : 0, hi = length - (leg + 1 == s.path.legs() ? 5 : 0);
            if (head < hi && head + 2 * size > lo) {
                streak(p,v,bright,axis,x,y,z, Math.max(lo, head+2), Math.min(hi,head+size),
                        .29f,0xFFD2BFFF,0xFFB199F5);
                streak(p,v,bright,axis,x,y,z, Math.max(lo,head), Math.min(hi,head+2.1f),
                        .7f,0xFFFFFFFF,0xFFDBF5FF);
                if (s.close) {
                    streak(p,v,bright,axis,x,y,z, Math.max(lo,head+1.24f*size), Math.min(hi,head+1.50f*size),
                            .34f,0xFFD4FBFF,0xFFABC1F4);
                    streak(p,v,bright,axis,x,y,z, Math.max(lo,head+1.78f*size), Math.min(hi,head+1.92f*size),
                            .24f,0xFFE3D1FF,0xFFB999E8);
                }
            }
            x += axis.getStepX() * length;
            y += axis.getStepY() * length;
            z += axis.getStepZ() * length;
            head -= length;
        }
    }

    private static void streak(PoseStack.Pose p, VertexConsumer v, int l, Direction axis, float x, float y, float z,
                               float a, float b, float w, int top, int side) {
        if (b <= a) return;
        int dx = axis.getStepX(), dy = axis.getStepY(), dz = axis.getStepZ();
        LiquidMesh.volume(p,v,l, x+(dx==0 ? -w : dx<0 ? -b : a), y+(dy==0 ? -w : dy<0 ? -b : a),
                z+(dz==0 ? -w : dz<0 ? -b : a), x+(dx==0 ? w : dx<0 ? -a : b),
                y+(dy==0 ? w : dy<0 ? -a : b), z+(dz==0 ? w : dz<0 ? -a : b),
                top,side,0xFF9386D7);
    }

    /// Brass bezel, deep glass and a stepped moon glyph. Pale receiver,
    /// gold collector. The pupil remains readable when only six pixels wide.
    private static void oculus(PoseStack.Pose p, VertexConsumer v, State s) {
        int l = LightCoordsUtil.lightCoordsWithEmission(s.lightCoords,s.pulse>.25f?14:7);
        int brass = s.down ? 0xFF70CFBB : 0xFFE6A657;
        int silver = s.down ? 0xFFDAFFFF : 0xFFFFEDAC;
        LiquidMesh.volume(p,v,s.lightCoords,-2.13f,1.63f,-1.34f,2.13f,2.37f,1.34f,brass,0xFF835139,0xFF392541);
        LiquidMesh.volume(p,v,s.lightCoords,-1.34f,1.66f,-2.13f,1.34f,2.36f,2.13f,brass,0xFFAA6738,0xFF4D3440);
        LiquidMesh.cap(p,v,l,-1.66f,2.4f,-1.06f,1.66f,1.06f,0xFF32285A);
        LiquidMesh.cap(p,v,l,-1.06f,2.4f,-1.66f,1.06f,-1.06f,0xFF594284);
        LiquidMesh.cap(p,v,l,-1.06f,2.4f,1.06f,1.06f,1.66f,0xFF45337D);
        LiquidMesh.cap(p,v,l,-1.02f,2.43f,-.61f,-.5f,.59f,silver);
        LiquidMesh.cap(p,v,l,-.5f,2.43f,-1.08f,.14f,-.45f,silver);
        LiquidMesh.cap(p,v,l,-.5f,2.43f,.43f,.53f,1.01f,silver);
        LiquidMesh.cap(p,v,l,.53f,2.43f,.13f,.9f,.43f,silver);
        LiquidMesh.cap(p,v,l,.45f,2.45f,-.94f,.93f,-.46f,0xFFE4CBFF);
        if (s.pulse>.08f) {
            float y=2.7f+s.pulse*1.26f, radius=.26f+s.pulse*.24f;
            LiquidMesh.volume(p,v,l,-radius,y,-radius,radius,y+2*radius,radius,
                    0xFFFFFFFF,0xFFEEE1FF,0xFF9A90E5);
            LiquidMesh.volume(p,v,l,-.18f,2.48f,-.18f,.18f,y,.18f,0xFFFDF2FF,0xFFC5BFFF,0xFF8979CC);
        }
    }
}
