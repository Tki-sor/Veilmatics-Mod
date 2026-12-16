package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ShuttleDockEntity;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// Moving buffer heads and a two-height gantry follow the signed delivery stamp.
/// The item is only a receipt from inside the completed, paid stroke.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class ShuttleDockRenderer implements BlockEntityRenderer<ShuttleDockEntity, ShuttleDockRenderer.State> {
    private final ItemModelResolver models;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.SHUTTLE_DOCK_ENTITY.getId(),
                () -> (BlockEntityRendererProvider<ShuttleDockEntity, State>) ShuttleDockRenderer::new);
    }

    private ShuttleDockRenderer(BlockEntityRendererProvider.Context context) {
        models = context.itemModelResolver();
    }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState item = new ItemStackRenderState();
        float yaw, distance, height, size, latch;
        double cx, cy, cz;
        boolean active, loading, stroke;
        int flag, signal;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public AABB getRenderBoundingBox(ShuttleDockEntity station) {
        var d = station.face();
        return new AABB(station.getBlockPos()).expandTowards(d.getStepX(), .625, d.getStepZ());
    }

    @Override public void extractRenderState(ShuttleDockEntity station, State s, float sub,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(station, s, sub, camera, overlay);
        s.active = s.stroke = false;
        s.item.clear();
        s.size = s.distance = s.height = s.latch = 0;
        var level = station.getLevel();
        if (level == null || camera.distanceToSqr(Vec3.atCenterOf(station.getBlockPos())) > 40 * 40) return;
        s.active = true;
        s.yaw = -station.face().toYRot();
        s.signal = station.signal();
        s.loading = station.limit() != 0;
        s.flag = switch (station.state()) {
            case FREE, WAIT, ARRIVAL -> 0xFF547284;
            case STROKE, DEPART -> 0xFF60DAC3;
            case HELD, LOW, STOCK -> 0xFFF0B856;
            default -> 0xFFCB5535;
        };
        float time = station.stroke(level.getGameTime(), sub);
        if (time >= 1) return;
        if (station.state() == ShuttleDockEntity.State.DEPART) {
            s.latch = 1.75f * (float)Math.sin(Math.PI * Math.min(time * 1.5, 1));
            return;
        }
        if (station.state() != ShuttleDockEntity.State.STROKE) return;
        // Extension covers the open track. Above a cart, raise the grab to clear the lid.
        s.stroke = true;
        float u = time < .62f ? time / .62f : (1 - time) / .38f;
        boolean carry = station.outward() == (time <= .62f);
        s.distance = 17 * ease(u);
        s.height = 7 * ease(Math.min(1, 5 * Math.min(u, 1 - u))) + ease(u);
        if (!carry || camera.distanceToSqr(Vec3.atCenterOf(station.getBlockPos())) > 28 * 28) return;
        var payload = station.badge();
        if (payload.isEmpty()) return;
        models.updateForTopItem(s.item, payload, ItemDisplayContext.FIXED, level, null, 0);
        if (s.item.isEmpty()) return;
        var box = s.item.getModelBoundingBox();
        double extent = Math.max(box.maxX - box.minX, Math.max(box.maxY - box.minY, box.maxZ - box.minZ));
        if (!Double.isFinite(extent) || extent <= .001) return;
        s.size = (float) (3.9 / extent);
        s.cx = -(box.minX + box.maxX) * .5;
        s.cy = -box.minY;
        s.cz = -(box.minZ + box.maxZ) * .5;
    }

    private static float ease(float f) { return f * f * (3 - 2 * f); }

    @Override public void submit(State s, PoseStack poses, SubmitNodeCollector out, CameraRenderState camera) {
        if (!s.active) return;
        poses.pushPose();
        poses.translate(.5F, 0, .5F);
        poses.rotateDegrees(Axis.YP, s.yaw);
        poses.scale(1/16F, 1/16F, 1/16F);
        var metal = RenderTypes.entitySolid(LiquidMesh.SPRITE);
        out.submitCustomGeometry(poses, metal, (p, mesh) -> {
            int light = s.lightCoords;
            // A semaphore on the left cheek and a brass or teal direction key on the right.
            box(p,mesh,light, -6.7F, 15.6F, -5.5F, -3.3F, 16.25F, -3.8F, s.flag, 0xFF30485C);
            int key = s.loading ? 0xFFF3B467 : 0xFF69CBBF;
            float nose = s.loading ? 1.05F : -5.25F;
            box(p,mesh,light, 4.45F, 16.05F, -4, 5.55F, 16.45F, 1, key, 0xFF345364);
            box(p,mesh,light, 3.55F, 16.05F, nose, 6.45F, 16.45F, nose+1.1F, key, 0xFF345364);
            if (s.signal > 0) box(p,mesh,light, -3.1F,10.05F,5.25F,-3.1F+.413F*s.signal,10.51F,6.5F,
                    s.signal == 15 ? 0xFF87E4CF : 0xFFF7C780,0xFF674533);
            for (int i = -1; i <= 1; i+=2) {
                float x = i * 5;
                if (s.latch > 0) {
                    box(p,mesh,light,x-1.55F, 4, 7.9F, x+1.55F, 6, 8+s.latch, 0xFF6A8094, 0xFF344557);
                }
                if (!s.stroke) continue;
                float h = s.height, run = s.distance;
                box(p,mesh,light,x-.6F, 15.9F,-2,x+.6F,17+h,-.6F,0xFF899DAB,0xFF526882);
                box(p,mesh,light,x-.825F,16+h,-3,x+.825F,17.3F+h,run-1,0xFFF0BA71,0xFF995532);
                box(p,mesh,light,i*2.7F-.4F,12+h,run-2.2F,i*2.7F+.4F,16.5F+h,run-.8F,0xFFF7CB87,0xFFC37941);
            }
            if (s.stroke) {
                float z = s.distance;
                box(p,mesh,light, -5,16.8F+s.height,z-2.5F,5,18.2F+s.height,z-.5F,
                        0xFF668095,0xFF324D60);
                box(p,mesh,light,-1.65F,17.85F+s.height,z-2.55F,1.65F,18.45F+s.height,z-.45F,key,0xFF415469);
            }
        });
        if (s.size > 0) {
            poses.translate(0, 11.9F+s.height, s.distance-1.5F);
            poses.scale(s.size, s.size, s.size);
            poses.translate(s.cx, s.cy, s.cz);
            s.item.submit(poses, out, s.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        }
        poses.popPose();
    }

    private static void box(PoseStack.Pose p, VertexConsumer mesh, int light,
                            float x, float y, float z, float X, float Y, float Z, int cap, int face) {
        LiquidMesh.volume(p, mesh, light, x, y, z, X, Y, Z, cap, face, 0xFF263045);
    }
}
