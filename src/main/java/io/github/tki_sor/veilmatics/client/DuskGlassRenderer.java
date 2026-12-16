package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.DuskGlassBlock;
import io.github.tki_sor.veilmatics.server.SandReservoir;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Hot quartz climbs the left return and drains through the central choke.
/// Each square hopper fills by volume, not by height: the last grains in
/// the neck still have a visible surface. Nothing moves when the tap stops.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class DuskGlassRenderer implements BlockEntityRenderer<SandReservoir, DuskGlassRenderer.State> {
    private static final Identifier SAND = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID,
            "textures/block/dusk_sand.png");
    private static final float NECK = 1.52f, RIM = 4.24f;
    private static final float V1 = NECK * NECK * NECK, V2 = RIM * RIM * RIM;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.SAND_RESERVOIR.getId(),
                () -> (BlockEntityRendererProvider<SandReservoir, State>) context -> new DuskGlassRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        float yaw, filled, phase;
        int stroke;
        boolean assist, near;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public boolean shouldRender(SandReservoir entity, Vec3 camera) {
        return entity.getBlockPos().getY() <= WorkshopCutaway.ceiling()
                && BlockEntityRenderer.super.shouldRender(entity, camera);
    }

    @Override public void extractRenderState(SandReservoir glass, State state, float fraction, Vec3 camera,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(glass, state, fraction, camera, overlay);
        var level = glass.getLevel();
        long time = level == null ? 0 : level.getGameTime();
        state.yaw = 180 - glass.getBlockState().getValue(DuskGlassBlock.SOCKET).toYRot();
        state.filled = glass.fraction();
        state.phase = (time % 12 + fraction) / 12;
        state.stroke = glass.stroke(time);
        state.assist = glass.follow();
        state.near = glass.getBlockPos().distToCenterSqr(camera) < 28 * 28;
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        poses.pushPose();
        poses.translate(.5f, 0, .5f);
        poses.rotateDegrees(Axis.YP, state.yaw);
        poses.scale(1f/16, 1f/16, 1f/16);
        int warm = LightCoordsUtil.lightCoordsWithEmission(state.lightCoords, 12);
        float radius = (float) Math.cbrt(V1 + (V2 - V1) * state.filled);
        float depth = (radius - NECK) / (RIM - NECK);
        float surface = 7 - depth * 4.5f;
        out.submitCustomGeometry(poses, RenderTypes.entitySolid(SAND), (pose, sink) -> {
            if (state.filled < 1) hopper(pose, sink, state.lightCoords, 2.5f, surface, RIM, radius, 0);
            if (state.filled > 0) hopper(pose, sink, warm, 8.5f, 8.5f + depth * 4, NECK, radius, 1);
        });
        if (state.near) {
            out.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE),
                    (pose, sink) -> shuttle(pose, sink, state, warm, surface));
            out.submitCustomGeometry(poses, RenderTypes.entityTranslucentCull(LiquidMesh.SPRITE), (pose, sink) -> {
                hopper(pose, sink, state.lightCoords, 2.5f, 7, RIM+.2f, NECK+.2f, -1);
                hopper(pose, sink, state.lightCoords, 8.5f, 12.5f, NECK+.2f, RIM+.2f, -1);
            });
        }
        poses.popPose();
    }

    private static void hopper(PoseStack.Pose pose, VertexConsumer sink, int light, float y0, float y1,
                               float bottom, float top, int bed) {
        float dy = bottom - top, dh = y1 - y0;
        float divisor = (float) Math.sqrt(dy*dy + dh*dh);
        boolean glass = bed < 0;
        for (int face = glass ? 2 : 1; face < 6; face++) {
            int[] edge = LiquidMesh.FACES[face];
            float nx = edge[4] * dh / divisor, nz = edge[6] * dh / divisor;
            float ny = face == 1 ? 1 : dy / divisor;
            for (int i = 0; i < 4; ++i) {
                int vertex = edge[i];
                boolean high = (vertex & 2) != 0;
                float r = high ? top : bottom;
                float x = (vertex & 1) != 0 ? r : -r;
                float z = (vertex & 4) != 0 ? r : -r;
                float u = (bed * 8 + (face == 2 || face == 3 ? z : x) / r * 3.755f + 4) / 16;
                float v = face == 1 ? (z / r * 3.755f + 4) / 16 : high ? .017f : .482f;
                int tint = glass ? (high ? 0x397BE4F4 : 0x205BA9C7)
                        : high ? 0xFFFFFFFF : bed == 0 ? 0xFFC4BAB5 : 0xFFFFB982;
                sink.addVertex(pose, x, high ? y1 : y0, z)
                        .setColor(tint).setUv(glass ? LiquidMesh.WHITE : u, glass ? LiquidMesh.WHITE : v)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
            }
        }
    }

    private static void shuttle(PoseStack.Pose pose, VertexConsumer sink, State state, int warm, float surface) {
        int mode = state.assist ? 0xFFFFC55B : 0xFF9AB6F6;
        LiquidMesh.volume(pose, sink, warm, 5.38f,13.5f,-1,6.83f,13.86f,1,mode,0xFF714832,0xFF241E26);
        if (state.stroke == 0) return;
        for (int i = 0; i < 4; ++i) {
            float t = (state.phase + i*.25f) % 1;
            if (state.stroke > 0) {
                float y = 4.5f + t * 5.28f;
                LiquidMesh.volume(pose, sink, warm, -6.86f,y,-.44f,-6.06f,y+.68f,.44f,
                        0xFFFFF3BC,0xFFFFBB4C,0xFFC06E39);
            } else {
                float y = 6.95f - t * (6.95f - surface);
                float x = (i & 1) == 0 ? -.1f : .095f;
                LiquidMesh.volume(pose, sink, warm, x-.16f,y,-.2f,x+.16f,y+.32f,.2f,
                        0xFFFFE5BA,0xFFF39843,0xFFAF5838);
            }
        }
    }
}
