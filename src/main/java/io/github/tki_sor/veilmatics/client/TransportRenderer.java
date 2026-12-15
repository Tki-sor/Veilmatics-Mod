package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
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
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class TransportRenderer implements BlockEntityRenderer<TransportBlockEntity, TransportRenderer.State> {
    private static final float SCALE = .4F;
    private final ItemModelResolver models;

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.TRANSPORT.getId(),
                () -> (BlockEntityRendererProvider<TransportBlockEntity, State>) TransportRenderer::new);
    }

    private TransportRenderer(BlockEntityRendererProvider.Context context) {
        models = context.itemModelResolver();
    }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState item = new ItemStackRenderState();
        float x, y, z, tiltX, tiltZ, thicknessOffset;
        float stopLift;
        int stopSlope;
        Direction stopDirection;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(TransportBlockEntity entity, State state, float partialTicks,
                                   Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(entity, state, partialTicks, camera, overlay);
        state.item.clear();
        state.stopLift = 0;
        var level = entity.getLevel();
        if (level == null || entity.getBlockPos().getY() > WorkshopCutaway.ceiling()) return;
        var cargo = entity.cargo();
        if (cargo.isEmpty()) return;
        models.updateForTopItem(state.item, cargo, ItemDisplayContext.FIXED, level, null, 0);

        /// 分流器到交割时才选出口，货物从真实入口移至盘心等待。
        boolean splitter = entity.getBlockState().is(ContentRegistry.SPLITTER.get());
        Direction entry = entity.entrySide();
        Direction exit = TransportBlock.output(entity.getBlockState());
        float age = (level.getGameTime() - entity.receivedAt()) + partialTicks;
        float progress = Math.clamp(age / entity.travelTicks(), 0F, 1F);
        state.tiltX = state.tiltZ = 0F;
        // With FIXED rotated 90 degrees around X the lowest point is the largest local Z.
        var bounds = state.item.getModelBoundingBox();
        state.thicknessOffset = (float) bounds.maxZ * SCALE + .004F;
        boolean bend = !splitter && exit.getAxis().isHorizontal() && entry.getAxis().isHorizontal()
                && entry.getAxis() != exit.getAxis();
        if (progress >= .5F && entity.getBlockState().is(ContentRegistry.BELT.get())) {
            int rise = grade(entity.getBlockState(), exit);
            var next = entity.getBlockPos().relative(exit);
            if (rise > 0) next = next.above();
            var receiver = level.getBlockState(next);
            if (!(receiver.getBlock() instanceof TransportBlock)
                    && !(receiver.isAir() && level.getBlockState(next.below()).getBlock() instanceof TransportBlock)) {
                float extent = SCALE * (float) (exit.getAxis() == Direction.Axis.X
                        ? Math.max(-bounds.minX, bounds.maxX) : Math.max(-bounds.minY, bounds.maxY));
                progress = ConveyorMotion.terminal(progress, extent, bend);
                state.stopDirection = exit;
                state.stopSlope = rise;
                state.stopLift = ConveyorMotion.rollerLift(age, entity.travelTicks());
            }
        }
        Direction side = splitter || progress < 0.5F ? entry : exit;
        float offset = splitter ? (1F - progress) * 0.5F : Math.abs(progress - 0.5F);
        float beltHeight = ConveyorMotion.DECK;
        float center = exit.getAxis().isVertical() ? 0.5F : beltHeight;
        state.x = 0.5F + side.getStepX() * offset;
        state.z = 0.5F + side.getStepZ() * offset;
        if (bend) {
            // Quarter circle tangent to both belt centres at the shared block boundaries.
            double angle = progress * Math.PI / 2;
            float a = (float) (1 - Math.sin(angle)) * .5F;
            float b = (float) (1 - Math.cos(angle)) * .5F;
            state.x = .5F + entry.getStepX() * a + exit.getStepX() * b;
            state.z = .5F + entry.getStepZ() * a + exit.getStepZ() * b;
        }
        float edge = switch (side) {
            case UP -> 1F;
            case DOWN -> 0F;
            default -> beltHeight;
        };
        state.y = center + (edge - center) * offset * 2F;
        if (splitter) return;
        if (side == Direction.DOWN && entity.getBlockState().is(ContentRegistry.BELT.get())
                && grade(entity.getBlockState(), exit) > 0) {
            /// 货物从下方升起，半程时与坡面中心的高度和倾角一致。
            float rise = progress * 2F;
            state.y = (beltHeight + .5F) * rise;
            state.tiltX = -45F * rise * exit.getStepZ();
            state.tiltZ = 45F * rise * exit.getStepX();
        } else if (side.getAxis().isHorizontal() && exit.getAxis().isHorizontal()) {
            var block = entity.getBlockState();
            int grade = grade(block, side);
            if (grade != 0) state.y += .5F + grade * offset;
            float radius = SCALE * (float) (side.getAxis() == Direction.Axis.X
                    ? Math.max(-bounds.minX, bounds.maxX) : Math.max(-bounds.minY, bounds.maxY));
            float distance = .5F - offset;
            float tangent = grade;
            if (distance < radius) {
                var seam = entity.getBlockPos().relative(side);
                int next = nextGrade(level, grade > 0 ? seam.above() : seam, side);
                if (next != grade) {
                    // The item bridges a valley on both edges or pivots on the crest.
                    tangent = ConveyorMotion.edge(radius, distance, grade, next);
                    state.y += ConveyorMotion.rise(radius, distance, grade, next, tangent);
                }
            }
            float angle = (float) Math.toDegrees(Math.atan(tangent));
            state.tiltX = -angle * side.getStepZ();
            state.tiltZ = angle * side.getStepX();
        }
    }

    private static int grade(BlockState block, Direction side) {
        var slope = block.getValueOrElse(TransportBlock.SLOPE, TransportBlock.Slope.FLAT);
        if (slope == TransportBlock.Slope.FLAT) return 0;
        Direction exit = block.getValue(TransportBlock.FACING);
        if (exit.getAxis() != side.getAxis()) return 0;
        return (exit == side) == (slope == TransportBlock.Slope.UP) ? 1 : -1;
    }

    private static int nextGrade(BlockGetter world, BlockPos seam, Direction side) {
        var adjacent = world.getBlockState(seam);
        if (adjacent.isAir()) return Math.min(0, grade(world.getBlockState(seam.below()), side));
        return Math.max(0, grade(adjacent, side));
    }

    @Override
    public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.item.isEmpty()) return;
        if (state.stopLift > 0) detent(state, poses, collector);
        poses.pushPose();
        poses.translate(state.x, state.y, state.z);
        if (state.tiltX != 0F) poses.rotateDegrees(Axis.XP, state.tiltX);
        if (state.tiltZ != 0F) poses.rotateDegrees(Axis.ZP, state.tiltZ);
        poses.translate(0, state.thicknessOffset, 0);
        poses.rotateDegrees(Axis.XP, 90F);
        poses.scale(SCALE, SCALE, SCALE);
        state.item.submit(poses, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        poses.popPose();
    }
    /// A pair of copper catches rises at the actual full outlet. Backed-up cargo stays on
    /// the slipping rollers. No polling of a remote chest, timer packet or item entity.
    private static void detent(State state, PoseStack poses, SubmitNodeCollector collector) {
        float height = ConveyorMotion.DECK + (state.stopSlope == 0 ? 0 : .5F + state.stopSlope * .405F);
        float top = height + state.stopLift * .165F;
        int light = state.lightCoords;
        poses.pushPose();
        poses.translate(.5F, 0, .5F);
        poses.rotateDegrees(Axis.YP, -state.stopDirection.toYRot());
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (pose, out) -> {
            for (int i = -1; i <= 1; i += 2) {
                float x = i * .34F;
                LiquidMesh.volume(pose, out, light, x-.075F,height-.05F,.337F,x+.075F,top,.465F,
                        0xFFFCAC54,0xFFB64A31,0xFF603125);
                LiquidMesh.volume(pose, out, light, x-.047F,top,.344F,x+.047F,top+.027F,.451F,
                        0xFFFFEBA0,0xFFFFCF74,0xFFBC552D);
            }
        });
        poses.popPose();
    }
}
