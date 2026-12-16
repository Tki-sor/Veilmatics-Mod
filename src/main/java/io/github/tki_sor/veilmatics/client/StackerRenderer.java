package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PalletFrameBlock;
import io.github.tki_sor.veilmatics.server.StackerEntity;
import io.github.tki_sor.veilmatics.simulation.StackerTiming;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// The forks travel just inside the gap left in front of every pallet deck.
/// A delivery and a return can share a journey, changing the visible load
/// only at the actual handoff. No entity, particles or motion packets per tick.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class StackerRenderer implements BlockEntityRenderer<StackerEntity, StackerRenderer.State> {
    private final DeckIcons icons;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.STACKER_CARRIAGE.getId(),
                () -> (BlockEntityRendererProvider<StackerEntity, State>) StackerRenderer::new);
    }

    private StackerRenderer(BlockEntityRendererProvider.Context context) {
        icons = new DeckIcons(context.itemModelResolver());
    }

    public static final class State extends BlockEntityRenderState {
        @Nullable ItemStackRenderState pallet, handIn, handOut, sample;
        Direction facing;
        SolidView eye;
        RunLight.Lens lamp;
        float position, ceiling;
        boolean visible, close, loaded, banded, receiving, shipping;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public AABB getRenderBoundingBox(StackerEntity machine) {
        return new AABB(machine.getBlockPos()).expandTowards(0, Math.max(machine.from(), machine.floor()), 0);
    }

    @Override
    public void extractRenderState(StackerEntity crane, State state, float partial,
                                   Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(crane, state, partial, camera, overlay);
        var pos = crane.getBlockPos();
        var level = crane.getLevel();
        int layer = WorkshopCutaway.ceiling();
        state.visible = level != null && pos.getY() <= layer;
        if (!state.visible) return;
        MotorWorks.water(crane, crane.waterSide(), crane.movedAt(), StackerTiming.STEP_TICKS, camera);
        state.ceiling = layer == Integer.MAX_VALUE ? Float.MAX_VALUE : (layer - pos.getY() + 1) * 16F;
        var face = crane.getBlockState().getValue(PalletFrameBlock.FACE);
        state.facing = face;
        state.eye = SolidView.facing(camera.x() - pos.getX() - .5, camera.y() - pos.getY() - .5,
                camera.z() - pos.getZ() - .5, face.getStepX(), face.getStepZ());
        float age = 1;
        if (crane.signal() == StackerEntity.Signal.MOVING && crane.movedAt() != Long.MIN_VALUE) {
            long passed = level.getGameTime() - crane.movedAt();
            age = Math.clamp((passed + partial) / StackerTiming.STEP_TICKS, 0F, 1F);
        }
        var lamp = switch (crane.signal()) {
            case MOVING -> age < 1 && crane.floor() != crane.from() ? RunLight.WORK : RunLight.IDLE;
            case FULL -> RunLight.BLOCKED;
            case NO_RACK -> RunLight.FULL;
            case UNPOWERED, PAUSED -> RunLight.OFF;
            case EMPTY, IDLE, READY -> RunLight.IDLE;
        };
        state.lamp = lamp.at(level.getGameTime(), partial, pos);
        // Short easing shoulders; the centre of a long run is almost linear.
        float t = StackerTiming.travel(age);
        state.position = 6.5F + 16F * (crane.from() + (crane.floor() - crane.from()) * t);
        double range = camera.distanceToSqr(pos.getX() + .5, pos.getY() + state.position / 16, pos.getZ() + .5);
        state.close = range < 24 * 24;
        state.loaded = crane.lifted() != Items.AIR;
        state.banded = crane.sampleBand() > 0;
        state.receiving = crane.incoming() != Items.AIR;
        state.shipping = crane.outgoing() != Items.AIR;
        boolean readFork = range < 36 * 36 && state.eye.z() < .61 && state.position + 5.65f <= state.ceiling;
        boolean readBase = state.close && state.eye.z() < .47;
        state.pallet = readFork && state.loaded ? icons.icon(crane.lifted(), level) : null;
        state.handIn = readBase && state.receiving ? icons.icon(crane.incoming(), level) : null;
        state.handOut = readBase && state.shipping ? icons.icon(crane.outgoing(), level) : null;
        state.sample = state.close && state.eye.z() < 3.5 && crane.sample() != Items.AIR
                ? icons.icon(crane.sample(), level) : null;
    }

    /// A single renderer spans up to eight shelves. The build slice can cut
    /// through the guides or the fork without concealing the loading dock.
    private static void part(State s, PoseStack.Pose pose, VertexConsumer out, float x, float y, float z,
                             float x1, float y1, float z1, int top, int side, int bottom) {
        if (y < s.ceiling)
            LiquidMesh.solid(s.eye, pose, out, s.lightCoords, x, y, z, x1, Math.min(y1, s.ceiling), z1,
                    top, side, bottom);
    }

    @Override
    public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.visible) return;
        poses.pushPose();
        poses.translate(.5F, 0, .5F);
        poses.rotateDegrees(Axis.YP, 180 - state.facing.toYRot());
        poses.scale(.0625F, .0625F, .0625F);
        poses.translate(-8, 0, -8);
        int light = state.lightCoords;
        float y = state.position;
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            part(state, m, out, 2.1F, y, .22F, 13.9F, y + 1, 2.94F,
                    0xFFF0AD67, 0xFFAF5A39, 0xFF512B2B);
            part(state, m, out, 2.1F, y + 1, .48F, 3.15F, y + 3.1F, 2.48F,
                    0xFF96ABBA, 0xFF45586D, 0xFF172436);
            part(state, m, out, 12.85F, y + 1, .48F, 13.9F, y + 3.1F, 2.48F,
                    0xFF96ABBA, 0xFF45586D, 0xFF172436);
            LiquidMesh.solid(state.eye, m, out, light, 6.5F, 3.2F, .06F, 9.5F, 4.1F, .96F, state.lamp);
            if (y + .65F < state.ceiling)
                LiquidMesh.solid(state.eye, m, out, light, 6, y + .65F, .12F, 10,
                        Math.min(y + 1.12F, state.ceiling), .58F, state.lamp);
            if (state.loaded) {
                part(state, m, out, 3.42F, y + 1, .61F, 12.58F, y + 5.65F, 2.84F,
                        0xFF65898D, 0xFF36565E, 0xFF182E36);
                if (state.close) for (float x = 4; x <= 11; x += 7)
                    part(state, m, out, x, y + 1, .45F, x + 1, y + 5.8F, 2.88F,
                            0xFFFFD196, 0xFFCC7241, 0xFF462831);
            }
            if (state.receiving)
                part(state, m, out, 2.2F, 5.4F, .16F, 5.8F, 6.15F, .82F, 0xFFDBA16B, 0xFF9F6440, 0xFF52342A);
            if (state.shipping)
                part(state, m, out, 10.2F, 5.4F, .16F, 13.8F, 6.15F, .82F, 0xFFDBA16B, 0xFF9F6440, 0xFF52342A);
            if (!state.close) return;
            // Two copper straps frame the material swatch only for exact lot orders.
            if (state.banded) for (float x = 5.35F; x < 11; x += 4.65F)
                part(state, m, out, x, 8, 3.08F, x + .62F, 12, 3.52F,
                        0xFFFFD49C, 0xFFCF8851, 0xFF632D28);
            if (y > 6.6F) for (float x = 2.35F; x < 14; x += 10.9F)
                part(state, m, out, x, 6.5F, 1.17F, x + .42F, y, 2.18F,
                        0xFF96ABBA, 0xFF51667A, 0xFF1C2939);
        });
        ticket(poses, collector, light, state.pallet, 8, y + 3.38F, .39F, 4.1F);
        ticket(poses, collector, light, state.handIn, 4.2F, 3, .28F, 3.4F);
        ticket(poses, collector, light, state.handOut, 11.8F, 3, .28F, 3.4F);
        ticket(poses, collector, light, state.sample, 8, 10, 3.12F, 3.5F);
        poses.popPose();
    }

    private static void ticket(PoseStack pose, SubmitNodeCollector collector, int light,
                               @Nullable ItemStackRenderState item, float x, float y, float z, float size) {
        if (item == null) return;
        pose.pushPose();
        pose.translate(x, y, z);
        pose.rotateDegrees(Axis.YP, 180);
        CarriedPart.hold(item, pose, collector, light, size, .2F, 90);
        pose.popPose();
    }
}
