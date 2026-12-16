package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.TransferTrayBlock;
import io.github.tki_sor.veilmatics.server.TransferTrayEntity;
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

/// A deck is quiet when empty. The material nameplate rides on a deeper stack as the real cell fills.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class TransferTrayRenderer implements BlockEntityRenderer<TransferTrayEntity, TransferTrayRenderer.State> {
    private final ItemModelResolver models;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.TRAY_CELLS.getId(),
                () -> (BlockEntityRendererProvider<TransferTrayEntity, State>) TransferTrayRenderer::new);
    }

    private TransferTrayRenderer(BlockEntityRendererProvider.Context context) { models = context.itemModelResolver(); }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState[] icons = new ItemStackRenderState[TransferTrayEntity.SLOTS];
        int heights;
        float turn;
        boolean near;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(TransferTrayEntity tray, State state, float partial,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(tray, state, partial, camera, overlay);
        var level = tray.getLevel();
        var pos = tray.getBlockPos();
        state.heights = 0;
        if (level == null || pos.getY() > WorkshopCutaway.ceiling()) return;
        state.near = camera.distanceToSqr(pos.getX() + .5, pos.getY() + .25, pos.getZ() + .5) <= 22 * 22;
        state.turn = -tray.getBlockState().getValue(TransferTrayBlock.FACE).toYRot();
        for (int i = 0; i < state.icons.length; i++) {
            if (tray.height(i) == 0 || tray.mark(i) == Items.AIR) continue;
            state.heights |= tray.height(i) << (2 * i);
            if (!state.near) continue;
            var icon = state.icons[i];
            if (icon == null) icon = state.icons[i] = new ItemStackRenderState();
            icon.clear();
            models.updateForTopItem(icon, new ItemStack(tray.mark(i)), ItemDisplayContext.FIXED, level, null, 0);
        }
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        int heights = state.heights, light = state.lightCoords;
        if (heights == 0) return;
        poses.pushPose();
        poses.translate(.5F, 0, .5F);
        poses.scale(.0625F, .0625F, .0625F);
        poses.rotateDegrees(Axis.YP, state.turn);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            for (int i = 0; i < TransferTrayEntity.SLOTS; i++) {
                int pile = (heights >> (2 * i)) & 3;
                if (pile == 0) continue;
                float x = (i % 3 - 1) * 4, z = (i / 3 - 1) * 4;
                float h = 3.32F + pile * .58F;
                LiquidMesh.volume(m, out, light, x - 1.76F, 3F, z - 1.76F, x + 1.76F, h, z + 1.76F,
                        0xFF364C5B, 0xFF254052, 0xFF132A37);
                int lip = pile == 3 ? 0xFFEBA866 : pile == 2 ? 0xFF68CDB4 : 0xFF578A89;
                LiquidMesh.volume(m, out, light, x - 1.76F, h - .5F, z + 1.62F, x + 1.76F, h + .04F, z + 1.81F,
                        lip, lip, 0xFF182C36);
            }
        });
        if (state.near) for (int i = 0; i < state.icons.length; i++) {
            int pile = (heights >> (2 * i)) & 3;
            if (pile == 0 || state.icons[i].isEmpty()) continue;
            poses.pushPose();
            poses.translate((i % 3 - 1) * 4F, 4.18F + pile * .58F, (i / 3 - 1) * 4F);
            poses.rotateDegrees(Axis.XP, -90);
            // Thin shafts, bent pipe fittings and flat tags have very
            // different FIXED transforms. Centre the baked silhouette, not
            // the block's invisible 16 px cube, inside a single pocket.
            var box = state.icons[i].getModelBoundingBox();
            double width = Math.max(box.getXsize(), box.getYsize());
            if (Double.isFinite(width) && width > .001 && Double.isFinite(box.getZsize())) {
                float xy = (float) Math.min(8D, 3.28D / width);
                float depth = (float) Math.min(3.4D, 1.44D / Math.max(.001D, box.getZsize()));
                poses.scale(xy, xy, depth);
                poses.translate((float) (-(box.minX + box.maxX) / 2), (float) (-(box.minY + box.maxY) / 2),
                        (float) (-(box.minZ + box.maxZ) / 2));
            } else poses.scale(3.6F, 3.6F, 2.1F);
            state.icons[i].submit(poses, collector, light, OverlayTexture.NO_OVERLAY, 0);
            poses.popPose();
        }
        poses.popPose();
    }
}
