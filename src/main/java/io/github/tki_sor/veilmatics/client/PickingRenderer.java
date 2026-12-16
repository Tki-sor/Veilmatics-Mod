package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PickingBenchBlock;
import io.github.tki_sor.veilmatics.server.PickingEntity;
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
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// The raised order tab is a sample. Only a lowered carriage and amber
/// seats mean the material has actually left its source bin.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class PickingRenderer implements BlockEntityRenderer<PickingEntity, PickingRenderer.State> {
    private final ItemModelResolver models;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.PICKING_TRAY.getId(),
                () -> (BlockEntityRendererProvider<PickingEntity, State>) PickingRenderer::new);
    }

    private PickingRenderer(BlockEntityRendererProvider.Context context) { models = context.itemModelResolver(); }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState order = new ItemStackRenderState();
        final ItemStackRenderState[] cells = new ItemStackRenderState[9];
        Direction facing;
        PickingEntity.State phase;
        float press;
        int occupied, missing;
        boolean visible, detail;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(PickingEntity bench, State state, float partial,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(bench, state, partial, camera, overlay);
        var level = bench.getLevel();
        var pos = bench.getBlockPos();
        state.visible = level != null && pos.getY() <= WorkshopCutaway.ceiling() && bench.target() != Items.AIR;
        if (!state.visible) return;
        state.facing = bench.getBlockState().getValue(PickingBenchBlock.FACING);
        state.phase = bench.phase();
        state.missing = bench.missing();
        state.occupied = 0;
        state.detail = camera.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) < 16 * 16;
        float age = bench.lastStroke() == Long.MIN_VALUE ? 1 :
                Math.clamp((level.getGameTime() - bench.lastStroke() + partial) / 10F, 0F, 1F);
        state.press = age * age * (3 - 2 * age);
        state.order.clear();
        models.updateForTopItem(state.order, new ItemStack(bench.target()), ItemDisplayContext.FIXED, level, null, 0);
        for (int i = 0; i < 9; i++) {
            Item item = bench.icon(i);
            if (item == Items.AIR) continue;
            state.occupied |= 1 << i;
            if (!state.detail) continue;
            if (state.cells[i] == null) state.cells[i] = new ItemStackRenderState();
            else state.cells[i].clear();
            models.updateForTopItem(state.cells[i], new ItemStack(item), ItemDisplayContext.FIXED, level, null, 0);
        }
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.visible) return;
        poses.pushPose();
        poses.translate(.5F, 0, .5F);
        poses.rotateDegrees(Axis.YP, 180 - state.facing.toYRot());
        poses.scale(.0625F, .0625F, .0625F);
        poses.translate(-8, 0, -8);
        int light = state.lightCoords;
        int lamp = switch (state.phase) {
            case READY -> 0xFFFFDD8A;
            case PLANNED, BLANK -> 0xFF66D8C2;
            case POWER -> 0xFFFFA35F;
            default -> 0xFFED6341;
        };
        int mask = state.occupied, missing = state.missing;
        boolean ready = state.phase == PickingEntity.State.READY;
        float reach = 1 + (ready ? state.press * 9.7F : 0);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            LiquidMesh.volume(m, out, light, 11.86F, 12.98F, 12.55F, 14.18F, 13.9F, 12.79F,
                    lamp, lamp, 0xFF192438);
            for (int i = 0; i < 9; i++) if ((mask & (1 << i)) != 0) {
                int tint = (missing & (1 << i)) != 0 ? 0xFFFF704D : ready ? 0xFFFFD78E : 0xFF5FB8AD;
                float x = 12 - (i % 3) * 4, z = 10.5F - (i / 3) * 4;
                LiquidMesh.volume(m, out, light, x - 1.42F, 10.57F, z - 1.77F, x + 1.42F, 10.76F, z - 1.4F,
                        tint, tint, 0xFF121B24);
            }
            for (int rail = 1; rail <= 15; rail += 14) {
                LiquidMesh.volume(m, out, light, rail - .69F, 10.85F, reach - .6F,
                        rail + .69F, 11.45F, reach + 1, 0xFFFBE3B3, 0xFFB87440, 0xFF633C25);
                LiquidMesh.volume(m, out, light, rail - .42F, 11.42F, reach - .16F,
                        rail + .42F, 11.72F, reach + .58F, 0xFFADC3CD, 0xFF546475, 0xFF213342);
            }
        });
        if (!state.order.isEmpty()) {
            poses.pushPose();
            poses.translate(8, 13.65F, 12.14F);
            poses.rotateDegrees(Axis.YP, 180);
            poses.scale(4.35F, 4.35F, .69F);
            state.order.submit(poses, collector, light, OverlayTexture.NO_OVERLAY, 0);
            poses.popPose();
        }
        if (state.detail) for (int i = 0; i < 9; i++) {
            if ((mask & (1 << i)) == 0 || state.cells[i].isEmpty()) continue;
            float scale = (missing & (1 << i)) != 0 ? 2F : ready ? 3.49F : 2.94F;
            poses.pushPose();
            poses.translate(12 - (i % 3) * 4, 11.17F + .35F * (1 - state.press), 10.5F - (i / 3) * 4);
            poses.rotateDegrees(Axis.YP, 180);
            poses.rotateDegrees(Axis.XP, -90);
            poses.scale(scale, scale, .84F);
            state.cells[i].submit(poses, collector, light, OverlayTexture.NO_OVERLAY, 0);
            poses.popPose();
        }
        poses.popPose();
    }
}
