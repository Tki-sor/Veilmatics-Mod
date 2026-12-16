package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.BandingBlock;
import io.github.tki_sor.veilmatics.server.BandingEntity;
import io.github.tki_sor.veilmatics.server.ParcelItem;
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
import io.github.tki_sor.veilmatics.simulation.BandingCycle;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// The jaw travels only after a paid stroke. The arm can remain shut for
/// a disconnected second stroke: no client clock drives the machine itself.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class BandingRenderer implements BlockEntityRenderer<BandingEntity, BandingRenderer.State> {
    private final ItemModelResolver models;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.BANDING_DRIVE.getId(),
                () -> (BlockEntityRendererProvider<BandingEntity, State>) BandingRenderer::new);
    }

    private BandingRenderer(BlockEntityRendererProvider.Context context) { models = context.itemModelResolver(); }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState pile = new ItemStackRenderState();
        final ItemStackRenderState label = new ItemStackRenderState();
        Direction facing;
        BandingEntity.State signal;
        float close, position, fill, crimp;
        boolean detail, visible, wrapped;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(BandingEntity machine, State state, float partial,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(machine, state, partial, camera, overlay);
        var level = machine.getLevel();
        var pos = machine.getBlockPos();
        state.pile.clear();
        state.label.clear();
        state.visible = level != null && pos.getY() <= WorkshopCutaway.ceiling();
        if (!state.visible) return;
        state.facing = machine.getBlockState().getValue(BandingBlock.FACING);
        state.signal = machine.signal();
        state.wrapped = machine.pallet() == ContentRegistry.PARCEL.get();
        double distance = camera.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5);
        state.detail = distance < 22 * 22;
        state.crimp = -1;
        if (machine.clamped() && machine.lastStroke() != Long.MIN_VALUE && distance < 13 * 13 && WorkDust.enabled())
            state.crimp = level.getGameTime() - machine.lastStroke() + partial - .6F * BandingCycle.TICKS;
        float age = machine.lastStroke() == Long.MIN_VALUE ? 1 :
                Math.clamp((level.getGameTime() - machine.lastStroke() + partial) / BandingCycle.TICKS, 0F, 1F);
        float progress = Math.min(1, age * 1.35F);
        float eased = progress * progress * (3 - 2 * progress);
        state.close = machine.clamped() ? eased : 1 - eased;
        state.position = machine.result() ? 8 - 4.75F * age * age : machine.clamped() ? 8 + 2 * (1 - eased) : 10;
        state.fill = state.wrapped || machine.result() ? 1 : Math.min(1, (float) machine.quantity() / machine.lot());
        Item material = machine.material();
        if (machine.pallet() != Items.AIR) {
            var load = state.wrapped && material != Items.AIR
                    ? ParcelItem.seal(new ItemStack(material, machine.quantity())) : new ItemStack(machine.pallet());
            models.updateForTopItem(state.pile, load, ItemDisplayContext.FIXED, level, null, 0);
        }
        Item sample = material == Items.AIR ? machine.sample() : material;
        if (sample != Items.AIR && state.detail)
            models.updateForTopItem(state.label, new ItemStack(sample), ItemDisplayContext.FIXED, level, null, 0);
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.visible) return;
        poses.pushPose();
        poses.translate(.5F, 0, .5F);
        poses.rotateDegrees(Axis.YP, 180 - state.facing.toYRot());
        float crimp = state.crimp;
        poses.scale(.0625F, .0625F, .0625F);
        poses.translate(-8, 0, -8);
        int light = state.lightCoords;
        float y = 11.6F - state.close * 1.98F;
        float filled = state.detail ? state.fill : 0;
        int lamp = switch (state.signal) {
            case READY -> 0xFFFFDA89;
            case PAUSED, UNPOWERED -> 0xFFF07C57;
            case CLAMP -> 0xFF94EED0;
            case GATHERING -> 0xFF5BA9BB;
            default -> 0xFF375162;
        };
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            LiquidMesh.volume(m, out, light, 6.78F, y + .7F, 7.24F, 9.22F, 12.72F, 8.76F,
                    0xFFE1EDF5, 0xFF899EAA, 0xFF3F4C55);
            LiquidMesh.volume(m, out, light, 3.77F, y, 6.35F, 12.23F, y + .88F, 9.65F,
                    0xFFFCC179, 0xFFCA743F, 0xFF5D3228);
            LiquidMesh.volume(m, out, light, 3.9F, y - .4F, 6.88F, 12.1F, y, 9.12F,
                    0xFF536176, 0xFF314654, 0xFF111922);
            LiquidMesh.volume(m, out, light, 6.38F, 13.99F, 5.31F, 9.62F, 14.76F, 5.56F,
                    lamp, lamp, 0xFF1A2330);
            if (crimp >= 0)
                WorkDust.CRIMP.drawPixels(m, out, light, 5.92F, 9.504F, 6.24F, Direction.NORTH, crimp);
            if (filled > 0)
                LiquidMesh.volume(m, out, light, 3.2F, 1.3F, -.04F, 3.2F + 9.6F * filled, 1.91F, .12F,
                        lamp, lamp, 0xFF131C2A);
        });
        if (!state.pile.isEmpty()) {
            poses.pushPose();
            poses.translate(8, state.wrapped ? 7.31F : 6.17F, state.position);
            if (state.wrapped) {
                poses.scale(6.25F, 6.25F, 6.25F);
                state.pile.submit(poses, collector, light, OverlayTexture.NO_OVERLAY, 0);
            } else CarriedPart.hold(state.pile, poses, collector, light, 5.4F, 1.1F, 0);
            poses.popPose();
        }
        if (!state.label.isEmpty()) {
            poses.pushPose();
            poses.translate(1.8F, 10.2F, 3.68F);
            poses.rotateDegrees(Axis.YP, 180);
            poses.scale(2.55F, 2.55F, .23F);
            state.label.submit(poses, collector, light, OverlayTexture.NO_OVERLAY, 0);
            poses.popPose();
        }
        poses.popPose();
    }
}
