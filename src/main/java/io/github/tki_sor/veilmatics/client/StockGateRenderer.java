package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.StockGateBlock;
import io.github.tki_sor.veilmatics.server.StockGateEntity;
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
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// A brass intake shoe, two banks of four sight glasses, one stamped sample.
/// The release jaw moves only when the server has debited the physical store.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class StockGateRenderer implements BlockEntityRenderer<StockGateEntity, StockGateRenderer.State> {
    private final ItemModelResolver models;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.STOCK_GATE_ENTITY.getId(),
                () -> (BlockEntityRendererProvider<StockGateEntity, State>) StockGateRenderer::new);
    }

    private StockGateRenderer(BlockEntityRendererProvider.Context context) {
        models = context.itemModelResolver();
    }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState sample = new ItemStackRenderState();
        Direction source, outlet;
        StockGateEntity.Phase phase;
        int marks, notch;
        boolean close;
        float stroke;
    }

    @Override
    public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(StockGateEntity gate, State state, float partialTicks,
                                   Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(gate, state, partialTicks, camera, overlay);
        state.sample.clear();
        state.source = gate.getBlockState().getValue(StockGateBlock.SOURCE);
        state.outlet = gate.outlet();
        state.phase = gate.phase();
        state.marks = gate.marks();
        state.notch = Math.max(0, Integer.numberOfTrailingZeros(gate.lot()) - 1);
        state.stroke = 0;
        var pos = gate.getBlockPos();
        state.close = camera.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) <= 24 * 24;
        var level = gate.getLevel();
        if (level == null || gate.sample() == Items.AIR) return;
        if (state.close) models.updateForTopItem(state.sample, new ItemStack(gate.sample()),
                ItemDisplayContext.FIXED, level, null, 0);
        long start = gate.lastDispatch();
        if (start != Long.MIN_VALUE) {
            float age = level.getGameTime() - start + partialTicks;
            if (age >= 0 && age < 7) state.stroke = Math.min(age / 2, (7 - age) / 5);
        }
    }

    @Override
    public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.sample.isEmpty()) {
            poses.pushPose();
            poses.translate(.5F, .78F, .5F);
            poses.rotateDegrees(Axis.XP, -90);
            poses.scale(.43F, .43F, .09F);
            state.sample.submit(poses, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            poses.popPose();
        }
        int light = state.lightCoords;
        int signal = switch (state.phase) {
            case BLANK -> 0xFF516575;
            case PAUSED -> 0xFFDF7158;
            case LOW, UNLINKED -> 0xFFCE8652;
            case FILLING -> 0xFFFFD880;
            case READY -> 0xFF85E0C5;
        };
        poses.pushPose();
        poses.scale(1F / 16, 1F / 16, 1F / 16);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, out) -> {
            // Twin lamps, seen from either end of a conveyor.
            LiquidMesh.volume(pose, out, light, 2.25F, 8, 5, 3.75F, 8.32F, 11,
                    signal, 0xFF494347, 0xFF192432);
            LiquidMesh.volume(pose, out, light, 12.25F, 8, 5, 13.75F, 8.32F, 11,
                    signal, 0xFF494347, 0xFF192432);
            if (!state.close) return;
            for (int i = 0; i < state.marks; i++) {
                float x = 3 + i * 1.125F + (i >= 4 ? 1 : 0);
                LiquidMesh.volume(pose, out, light, x, 8, 1.1F, x + .88F, 8.28F, 2.85F,
                        i < 4 ? 0xFFFFBD6A : 0xFF75DCC2, 0xFF584239, 0xFF192432);
            }
            // Selector travels across six mechanical stops; not a fabricated production rate.
            if (state.phase != StockGateEntity.Phase.BLANK) {
                float x = 3.25F + state.notch * 1.625F;
                LiquidMesh.volume(pose, out, light, x, 8, 13.1F, x + 1.35F, 8.5F, 14.9F,
                        0xFFFFD89A, 0xFFBD7447, 0xFF56332C);
            }
        });
        shoe(poses, collector, state.source, light, 0, true);
        if (state.stroke > 0) shoe(poses, collector, state.outlet, light, state.stroke, false);
        poses.popPose();
    }

    private static void shoe(PoseStack poses, SubmitNodeCollector collector, Direction face,
                             int light, float stroke, boolean intake) {
        poses.pushPose();
        poses.translate(8, 0, 8);
        boolean horizontal = face.getAxis().isHorizontal();
        if (horizontal) poses.rotateDegrees(Axis.YP, -face.toYRot());
        float z = horizontal ? 8.06F + (intake ? 0 : stroke * .84F) : 4.65F;
        float y = horizontal ? 6.38F : face == Direction.UP ? 11.15F : 8.04F;
        float width = horizontal ? 3.25F : 1.5F;
        int edge = intake ? 0xFFEFA464 : 0xFF92E9D1;
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, out) -> {
            LiquidMesh.volume(pose, out, light, -width, y, z - 1.05F, width, y + 1.15F, z,
                    edge, intake ? 0xFFAD603A : 0xFF418B83, 0xFF472D2E);
            if (intake) {
                float tab = 0;
                LiquidMesh.volume(pose, out, light, tab - 1, y + 1.15F, z - 1.38F, tab + 1, y + 1.47F, z,
                        0xFFFFE4A0, 0xFFBD7447, 0xFF56332C);
            }
        });
        poses.popPose();
    }
}
