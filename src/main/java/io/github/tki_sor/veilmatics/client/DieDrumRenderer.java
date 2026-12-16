package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.DieDrumBlock;
import io.github.tki_sor.veilmatics.server.DieDrumEntity;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// A one-station indexing head. Only the item on its top plaque is public.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class DieDrumRenderer implements BlockEntityRenderer<DieDrumEntity, DieDrumRenderer.State> {
    private final ItemModelResolver models;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.DIE_HEAD.getId(),
                () -> (BlockEntityRendererProvider<DieDrumEntity, State>) DieDrumRenderer::new);
    }

    private DieDrumRenderer(BlockEntityRendererProvider.Context context) { models = context.itemModelResolver(); }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState sample = new ItemStackRenderState();
        int mark, done, length;
        double dx, dy, dz;
        float degrees;
        boolean draw, near, shaft;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(DieDrumEntity head, State s, float partial,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(head, s, partial, camera, overlay);
        var pos = head.getBlockPos();
        var level = head.getLevel();
        s.draw = pos.getY() <= WorkshopCutaway.ceiling() && level != null;
        if (!s.draw) return;
        s.near = camera.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) < 25 * 25;
        s.dx = 16 * (camera.x() - pos.getX() - .5);
        s.dy = 16 * (camera.y() - pos.getY());
        s.dz = 16 * (camera.z() - pos.getZ() - .5);
        s.shaft = head.getBlockState().getValue(DieDrumBlock.FACING).getAxis().isVertical();
        s.length = head.length();
        s.done = head.line();
        float f = Math.clamp(((level.getGameTime() - head.enteredAt()) + partial) / DieDrumEntity.TURN, 0F, 1F);
        if (head.phase() == DieDrumEntity.Phase.DONE || head.phase() == DieDrumEntity.Phase.EMPTY) f = 0;
        s.degrees = (s.done + f * f * (3 - 2 * f)) * 45F;
        s.mark = switch (head.phase()) {
            case WORK, DONE -> 0xFF69DABB;
            case TURN, STOP, BUSY -> 0xFFF0AC5E;
            case EMPTY -> 0xFF456079;
            default -> 0xFFF47548;
        };
        s.sample.clear();
        if (s.near && head.sign() != Items.AIR && !s.shaft)
            models.updateForTopItem(s.sample, head.sign().getDefaultInstance(), ItemDisplayContext.FIXED, level, null, 0);
    }

    @Override public void submit(State s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!s.draw) return;
        int light = s.lightCoords;
        pose.pushPose();
        pose.translate(.5F, 0, .5F);
        pose.scale(.0625F, .0625F, .0625F);
        if (s.near && s.length > 0 && s.dy > 5.02) {
            int done = s.done, length = s.length, ink = s.mark;
            collector.submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
                for (int i = 0; i < length; i++) {
                    float x = i % 6 * 1.5F - 4.25F, z = i < 6 ? 6.07F : -6.93F;
                    LiquidMesh.cap(m, out, light, x, 5.04F, z, x + 1, z + .84F,
                            i < done ? 0xFFF0BF78 : i == done ? ink : 0xFF233B4B);
                }
            });
        }
        // The faceted rim is made from two interlocking forgings. The
        // shutters share a transform, so no per-frame mesh is rebaked.
        forging(s, pose, collector, s.degrees, true);
        forging(s, pose, collector, s.degrees + 45, false);
        if (!s.sample.isEmpty()) {
            pose.translate(0, 12.52F, 0);
            pose.rotateDegrees(Axis.XP, -90);
            pose.scale(6F, 6F, 1.3F);
            s.sample.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, 0);
        }
        pose.popPose();
    }

    private static void forging(State s, PoseStack pose, SubmitNodeCollector collector, float angle, boolean first) {
        int light = s.lightCoords, ink = s.mark;
        boolean near = s.near;
        double cos = Math.cos(Math.toRadians(angle)), sin = Math.sin(Math.toRadians(angle));
        SolidView eye = new SolidView(s.dx * cos - s.dz * sin, s.dy, s.dx * sin + s.dz * cos);
        pose.pushPose();
        pose.rotateDegrees(Axis.YP, angle);
        collector.submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            float y = first ? 11.28F : 11.23F;
            LiquidMesh.solid(eye, m, out, light, -4.92F, first ? 9.05F : 9.10F, -4.92F, 4.92F, y, 4.92F,
                    0xFF475E72, 0xFF233C50, 0xFF182534);
            if (first) {
                LiquidMesh.solid(eye, m, out, light, -3.6F, 11.28F, -3.6F, 3.6F, 11.94F, 3.6F,
                        0xFF253847, 0xFF829794, 0xFF152531);
                if (eye.y() > 11.95)
                    LiquidMesh.cap(m, out, light, -3.16F, 11.96F, -3.16F, 3.16F, 3.16F, 0xFF142536);
            }
            for (int side = -1; side <= 1; side += 2) {
                float u = side * 4.98F;
                LiquidMesh.solid(eye, m, out, light, u - 1.29F, 9.64F, -1.59F, u + 1.29F, 11.94F, 1.59F,
                        0xFFD29B66, 0xFF925237, 0xFF492E2D);
                LiquidMesh.solid(eye, m, out, light, -1.59F, 9.64F, u - 1.29F, 1.59F, 11.94F, u + 1.29F,
                        0xFF91A6AC, 0xFF576F80, 0xFF223443);
                if (eye.y() <= 12) continue;
                LiquidMesh.cap(m, out, light, u - .75F, 11.96F, -.85F, u + .75F, .85F, 0xFF513933);
                LiquidMesh.cap(m, out, light, -1.07F, 11.96F, u - .88F, 1.07F, u + .88F, 0xFF253B4B);
                if (near) {
                    LiquidMesh.cap(m, out, light, u - .46F, 11.98F, -.42F, u + .46F, .42F,
                            first && side > 0 ? 0xFFFFE2A5 : 0xFFD09052);
                    LiquidMesh.cap(m, out, light, -.65F, 11.98F, u - .47F, .65F, u + .47F, ink);
                }
            }
        });
        pose.popPose();
    }
}
