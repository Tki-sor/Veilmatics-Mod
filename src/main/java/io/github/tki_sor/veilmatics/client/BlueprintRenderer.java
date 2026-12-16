package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.BlueprintBenchBlock;
import io.github.tki_sor.veilmatics.server.BlueprintEntity;
import io.github.tki_sor.veilmatics.server.BlueprintEntity.Silhouette;
import io.github.tki_sor.veilmatics.simulation.ModulePlot;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// A cyan floor print and one brass registration pin on the physical sheet.
/// Contiguous cells share a single quad. No text, inventory, or world queries.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class BlueprintRenderer implements BlockEntityRenderer<BlueprintEntity, BlueprintRenderer.State> {
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.BLUEPRINT_ROLLER.getId(),
                () -> (BlockEntityRendererProvider<BlueprintEntity, State>) ignored -> new BlueprintRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        Silhouette paper = Silhouette.BLANK;
        Direction facing = Direction.NORTH;
        boolean detail;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(BlueprintEntity table, State state, float partial, Vec3 eye,
                                             ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(table,state,partial,eye,overlay);
        var pos = table.getBlockPos();
        double distance = pos.distToCenterSqr(eye);
        state.paper = distance <= 36 * 36 && pos.getY() <= WorkshopCutaway.ceiling()
                && eye.y > pos.getY() + .8 ? table.image() : Silhouette.BLANK;
        state.detail = distance <= 19 * 19;
        state.facing = table.getBlockState().getValue(BlueprintBenchBlock.FACING);
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.paper.width() == 0) return;
        poses.pushPose();
        poses.translate(.5f,0,.5f);
        poses.rotateDegrees(Axis.YP, 180 - state.facing.toYRot());
        poses.scale(1f / 16,1f / 16,1f / 16);
        poses.translate(-8,0,-8);
        collector.submitCustomGeometry(poses,RenderTypes.entitySolid(LiquidMesh.SPRITE),
                (pose,out) -> ink(pose,out,state));
        poses.popPose();
    }

    private static void ink(PoseStack.Pose pose, VertexConsumer out, State state) {
        var page = state.paper;
        int light = state.lightCoords;
        // The follower on the upper roller only appears with a mounted plan.
        LiquidMesh.cap(pose,out,light,6.5f,15.85f,12.6f,9.5f,14.4f,0xff82e4d6);
        if (!state.detail) return;
        float pitch = Math.min(1.5f,Math.min(10f / page.width(),7f / page.rows().size()));
        float right = 8 + page.width() * pitch / 2, bottom = 6 + page.rows().size() * pitch / 2;
        int pin = page.anchor(), pinRow = pin < 0 ? -1 : ModulePlot.southOf(pin);
        // For a worker standing at the north edge, +X points to the left.
        for (int j = 0; j < page.rows().size(); j++) {
            float z = bottom - j * pitch;
            int mask = page.rows().get(j);
            if (j == pinRow) {
                int col = ModulePlot.eastOf(pin);
                float x = right - col * pitch;
                LiquidMesh.cap(pose,out,light,x - pitch,13.15f,z - pitch,x,z,0xffffcd73);
                mask &= ~(1 << col);
            }
            while (mask != 0) {
                int start = Integer.numberOfTrailingZeros(mask);
                int end = start + Integer.numberOfTrailingZeros(~(mask >>> start));
                LiquidMesh.cap(pose,out,light,right - end * pitch,13.15f,z - pitch,
                        right - start * pitch,z,0xff92e4de);
                mask = end == 32 ? 0 : mask & (-1 << end);
            }
        }
    }
}
