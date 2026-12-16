package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.CaseRollerBlock;
import io.github.tki_sor.veilmatics.server.CaseRollerEntity;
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

/// Press the clasp on the same beat as the committed transfer. No decorative cargo in an idle lane.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class CaseRollerRenderer implements BlockEntityRenderer<CaseRollerEntity, CaseRollerRenderer.State> {
    private final ItemModelResolver models;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.ROLLER_DRUM.getId(),
                () -> (BlockEntityRendererProvider<CaseRollerEntity, State>) CaseRollerRenderer::new);
    }

    private CaseRollerRenderer(BlockEntityRendererProvider.Context context) { models = context.itemModelResolver(); }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState parcel = new ItemStackRenderState();
        Direction front, source, outlet, loose;
        CaseRollerEntity.Phase phase;
        CaseRollerEntity.Job job;
        float time;
        int progress;
        boolean visible, detail;
    }

    private static float ease(float t) {
        t = Math.clamp(t, 0F, 1F);
        return t * t * (3 - 2 * t);
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(CaseRollerEntity table, State state, float partial,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(table, state, partial, camera, overlay);
        var level = table.getLevel();
        var pos = table.getBlockPos();
        state.visible = level != null && pos.getY() <= WorkshopCutaway.ceiling();
        if (!state.visible) return;
        state.front = table.getBlockState().getValue(CaseRollerBlock.FACING);
        state.phase = table.phase();
        state.job = table.job();
        state.progress = table.output();
        state.detail = camera.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) < 22 * 22;
        state.source = table.origin();
        state.outlet = table.outlet();
        state.loose = table.loosePort();
        state.parcel.clear();
        state.time = table.movedAt() == Long.MIN_VALUE ? 1 :
                Math.clamp((level.getGameTime() - table.movedAt() + partial) / CaseRollerEntity.INTERVAL, 0F, 1F);
        if (state.detail && state.time < 1 && table.sample() != Items.AIR)
            models.updateForTopItem(state.parcel, new ItemStack(table.sample()), ItemDisplayContext.FIXED, level, null, 0);
    }

    private static void shift(PoseStack poses, Direction side, float travel) {
        poses.translate(side.getStepX() * travel, side.getStepY() * travel, side.getStepZ() * travel);
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.visible) return;
        int light = state.lightCoords;
        float t = state.time;
        boolean opening = state.job == CaseRollerEntity.Job.OPEN;
        boolean skip = state.job == CaseRollerEntity.Job.RETURN;
        int lamp = switch (state.phase) {
            case SENT, RUN -> opening ? 0xFFF8BB68 : 0xFF76E9CA;
            case FEED, BAY, RETURN, JAM -> 0xFFE96F4C;
            case POWER, SLIP -> 0xFFDEA552;
            case PAUSED -> 0xFFCB8963;
            default -> 0xFF435D66;
        };
        float yaw = 180 - state.front.toYRot();
        float slide = skip ? 0 : ease((t - .22F) / .2F) - ease((t - .48F) / .21F);
        float y = 9.94F - 1.28F * slide;
        float fill = state.progress * .4F;

        poses.pushPose();
        poses.translate(.5F, 0, .5F);
        poses.scale(.0625F, .0625F, .0625F);
        poses.pushPose();
        poses.rotateDegrees(Axis.YP, yaw);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            LiquidMesh.volume(m, out, light, -3.43F, y, -1.78F, 3.43F, 11.02F, 1.78F, 0xFF936447, 0xFF925437, 0xFF452D2F);
            LiquidMesh.volume(m, out, light, -3.65F, y - .21F, -2, 3.65F, y + .38F, 2, 0xFFFFDE9E, 0xFFE69050, 0xFF82442E);
            LiquidMesh.volume(m, out, light, -3.36F, 16, -.8F, 3.36F, 16.19F, .85F, 0xFF172434, 0xFF12303D, 0xFF121C27);
            if (fill > 0) LiquidMesh.volume(m, out, light, -3, 16.19F, -.46F, -3 + fill, 16.38F, .49F,
                    lamp, 0xFF427480, 0xFF273345);
            LiquidMesh.volume(m, out, light, 4.18F, 16, -.82F, 5.8F, 16.42F, .79F, lamp, lamp, 0xFF453838);
        });
        poses.popPose();

        if (t < 1) {
            poses.pushPose();
            float incoming = skip ? 1 - 2 * t : 1 - ease(t / .35F);
            float outgoing = skip ? 2 * t - 1 : ease((t - .62F) / .38F);
            shift(poses, state.source, 5 * Math.max(0, incoming));
            shift(poses, opening ? state.source : state.outlet, 5 * Math.max(0, outgoing));
            poses.rotateDegrees(Axis.YP, yaw);
            float lid = skip ? 0 : (opening ? ease((t - .41F) / .25F) : 1 - ease((t - .21F) / .17F));
            collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
                LiquidMesh.volume(m, out, light, -3.57F, 6.04F, -2.43F, 3.57F, 7.83F, 2.43F,
                        0xFF142337, 0xFF253A51, 0xFF152332);
                for (int sign = -1; sign <= 1; sign += 2) {
                    float x = (1.71F + lid * 1.32F) * sign, w = 1.7F - .9F * lid;
                    LiquidMesh.volume(m, out, light, x - w, 7.83F, -2.34F, x + w, 8.37F, 2.34F,
                            0xFF658197, 0xFF3B536B, 0xFF223344);
                    LiquidMesh.volume(m, out, light, x - .37F, 7.1F, -2.49F, x + .37F, 8.45F, 2.5F,
                            0xFFFFD389, 0xFFC77442, 0xFF834128);
                }
            });
            poses.popPose();
        }
        if (!state.parcel.isEmpty() && (opening ? t > .46F : t < .33F)) {
            float travel = opening ? ease((t - .46F) / .51F) : 1 - ease(t / .33F);
            shift(poses, state.loose, 5.8F * travel);
            poses.translate(0, 8.24F + 1.25F * travel, 0);
            poses.rotateDegrees(Axis.YP, yaw);
            poses.rotateDegrees(Axis.XP, -90);
            poses.scale(3.6F, 3.6F, 1.36F);
            state.parcel.submit(poses, collector, light, OverlayTexture.NO_OVERLAY, 0);
        }
        poses.popPose();
    }
}
