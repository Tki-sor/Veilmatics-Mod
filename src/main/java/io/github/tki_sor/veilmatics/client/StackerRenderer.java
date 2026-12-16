package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PalletFrameBlock;
import io.github.tki_sor.veilmatics.server.StackerEntity;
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
import net.minecraft.world.phys.AABB;
import io.github.tki_sor.veilmatics.simulation.StackerTiming;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// The forks travel just inside the gap left in front of every pallet deck.
/// A delivery and a return can share a journey, changing the visible load
/// only at the actual handoff. No entity, particles or motion packets per tick.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class StackerRenderer implements BlockEntityRenderer<StackerEntity, StackerRenderer.State> {
    private final ItemModelResolver models;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.STACKER_CARRIAGE.getId(),
                () -> (BlockEntityRendererProvider<StackerEntity, State>) StackerRenderer::new);
    }

    private StackerRenderer(BlockEntityRendererProvider.Context context) {
        models = context.itemModelResolver();
    }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState pallet = new ItemStackRenderState();
        final ItemStackRenderState handIn = new ItemStackRenderState();
        final ItemStackRenderState handOut = new ItemStackRenderState();
        final ItemStackRenderState sample = new ItemStackRenderState();
        Direction facing;
        StackerEntity.Signal lamp;
        float position;
        boolean close, loaded, banded;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public AABB getRenderBoundingBox(StackerEntity machine) {
        return new AABB(machine.getBlockPos()).expandTowards(0, Math.max(machine.from(), machine.floor()), 0);
    }

    private void resolve(ItemStackRenderState target, Item item, StackerEntity crane, boolean show) {
        target.clear();
        if (show && item != Items.AIR && crane.getLevel() != null)
            models.updateForTopItem(target, new ItemStack(item), ItemDisplayContext.FIXED, crane.getLevel(), null, 0);
    }

    @Override
    public void extractRenderState(StackerEntity crane, State state, float partial,
                                   Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(crane, state, partial, camera, overlay);
        state.facing = crane.getBlockState().getValue(PalletFrameBlock.FACE);
        state.lamp = crane.signal();
        var level = crane.getLevel();
        float age = 1;
        if (level != null && crane.movedAt() != Long.MIN_VALUE) {
            long passed = level.getGameTime() - crane.movedAt();
            age = Math.clamp((passed + partial) / StackerTiming.STEP_TICKS, 0F, 1F);
        }
        // Short easing shoulders; the centre of a long run is almost linear.
        float t = StackerTiming.travel(age);
        state.position = 6.5F + 16F * (crane.from() + (crane.floor() - crane.from()) * t);
        var pos = crane.getBlockPos();
        double range = camera.distanceToSqr(pos.getX() + .5, pos.getY() + state.position / 16, pos.getZ() + .5);
        state.close = range < 24 * 24;
        state.loaded = crane.lifted() != Items.AIR;
        state.banded = crane.sampleBand() > 0;
        resolve(state.pallet, crane.lifted(), crane, range < 36 * 36);
        resolve(state.handIn, crane.incoming(), crane, state.close);
        resolve(state.handOut, crane.outgoing(), crane, state.close);
        resolve(state.sample, crane.sample(), crane, state.close);
    }

    @Override
    public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        poses.pushPose();
        poses.translate(.5F, 0, .5F);
        poses.rotateDegrees(Axis.YP, 180 - state.facing.toYRot());
        poses.scale(.0625F, .0625F, .0625F);
        poses.translate(-8, 0, -8);
        int light = state.lightCoords;
        float y = state.position;
        int lamp = switch (state.lamp) {
            case MOVING, READY -> 0xFF8BD8C2;
            case FULL, NO_RACK -> 0xFFFFBA70;
            case UNPOWERED, PAUSED -> 0xFFDF7654;
            case EMPTY, IDLE -> 0xFF425765;
        };
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            LiquidMesh.volume(m, out, light, 2.1F, y, .22F, 13.9F, y + 1, 2.94F,
                    0xFFF0AD67, 0xFFAF5A39, 0xFF512B2B);
            LiquidMesh.volume(m, out, light, 2.1F, y + 1, .48F, 3.15F, y + 3.1F, 2.48F,
                    0xFF96ABBA, 0xFF45586D, 0xFF172436);
            LiquidMesh.volume(m, out, light, 12.85F, y + 1, .48F, 13.9F, y + 3.1F, 2.48F,
                    0xFF96ABBA, 0xFF45586D, 0xFF172436);
            LiquidMesh.volume(m, out, light, 6.5F, 3.2F, .06F, 9.5F, 4.1F, .96F,
                    lamp, lamp, 0xFF1A2631);
            if (state.loaded) {
                LiquidMesh.volume(m, out, light, 3.42F, y + 1, .61F, 12.58F, y + 5.65F, 2.84F,
                        0xFF85CEBC, 0xFF356765, 0xFF173B40);
                if (state.close) for (float x = 4; x <= 11; x += 7)
                    LiquidMesh.volume(m, out, light, x, y + 1, .45F, x + 1, y + 5.8F, 2.88F,
                            0xFFFFD196, 0xFFCC7241, 0xFF462831);
            }
            if (!state.close) return;
            // Two copper straps frame the material swatch only for exact lot orders.
            if (state.banded) for (float x = 5.35F; x < 11; x += 4.65F)
                LiquidMesh.volume(m, out, light, x, 8, 3.08F, x + .62F, 12, 3.52F,
                        0xFFFFD49C, 0xFFCF8851, 0xFF632D28);
            if (y > 6.6F) for (float x = 2.35F; x < 14; x += 10.9F)
                LiquidMesh.volume(m, out, light, x, 6.5F, 1.17F, x + .42F, y, 2.18F,
                        0xFF96ABBA, 0xFF51667A, 0xFF1C2939);
            LiquidMesh.volume(m, out, light, 6, y + .55F, .12F, 10, y + .83F, .23F,
                    0xFFFDE4B6, 0xFFFDE4B6, 0xFF613A36);
        });
        ticket(poses, collector, light, state.pallet, 8, y + 3.38F, .39F, 4.1F);
        ticket(poses, collector, light, state.handIn, 4.2F, 3, .28F, 3.4F);
        ticket(poses, collector, light, state.handOut, 11.8F, 3, .28F, 3.4F);
        ticket(poses, collector, light, state.sample, 8, 10, 3.12F, 3.5F);
        poses.popPose();
    }

    private static void ticket(PoseStack pose, SubmitNodeCollector collector, int light,
                               ItemStackRenderState item, float x, float y, float z, float size) {
        if (item.isEmpty()) return;
        pose.pushPose();
        pose.translate(x, y, z);
        pose.rotateDegrees(Axis.YP, 180);
        pose.scale(size, size, .2F);
        item.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
    }
}
