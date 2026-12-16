package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.DemandFeederBlock;
import io.github.tki_sor.veilmatics.server.DemandFeederEntity;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// A moving shuttle, with a miniature die on its right and a request
/// card on its left. The actual item exists on the belt, not in the jaw.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class DemandFeederRenderer implements BlockEntityRenderer<DemandFeederEntity, DemandFeederRenderer.State> {
    private final ItemModelResolver models;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.DEMAND_SHUTTLE.getId(),
                () -> (BlockEntityRendererProvider<DemandFeederEntity, State>) DemandFeederRenderer::new);
    }

    private DemandFeederRenderer(BlockEntityRendererProvider.Context context) { models = context.itemModelResolver(); }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState sample = new ItemStackRenderState();
        SolidView eye = SolidView.RELATIVE;
        int colour, pitch, pocket;
        float front, z;
        boolean draw, near;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(DemandFeederEntity head, State s, float partial,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(head, s, partial, camera, overlay);
        var pos = head.getBlockPos();
        var level = head.getLevel();
        s.draw = level != null && pos.getY() <= WorkshopCutaway.ceiling();
        if (!s.draw) return;
        s.near = camera.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) < 26 * 26;
        var face = head.getBlockState().getValue(DemandFeederBlock.FACING);
        s.front = 180 - face.toYRot();
        s.eye = SolidView.facing(camera.x() - pos.getX() - .5, camera.y() - pos.getY() - .5,
                camera.z() - pos.getZ() - .5, face.getStepX(), face.getStepZ());
        s.pitch = head.pitch();
        s.pocket = head.pocket();
        s.colour = switch (head.phase()) {
            case READY, SENT, SWING -> 0xFF69DBBD;
            case RACK, STRAY, SHORT, CLOSED, BRAKE -> 0xFFFF7850;
            case BUSY, HOLD, DRIVE -> 0xFFE6AE66;
            default -> 0xFF60758B;
        };
        float f = Math.clamp((level.getGameTime() - head.stamped() + partial) / head.travel(), 0F, 1F);
        // The push ends immediately over the belt lip. The springs then
        // pull the cheeks back to the warehouse; no play while stalled.
        float reach = f < .23F ? f / .23F : 1F - (f - .23F) / .77F;
        s.z = 6.85F - 4.25F * reach * reach * (3 - 2 * reach);
        s.sample.clear();
        if (s.near && s.eye.y() > 10.8 && head.part() != Items.AIR)
            models.updateForTopItem(s.sample, head.part().getDefaultInstance(), ItemDisplayContext.FIXED, level, null, 0);
    }

    @Override public void submit(State s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!s.draw) return;
        int light = s.lightCoords;
        pose.pushPose();
        pose.translate(.5F, 0, .5F);
        pose.rotateDegrees(Axis.YP, s.front);
        pose.scale(.0625F, .0625F, .0625F);
        pose.translate(-8F, 0, -8F);
        var eye = s.eye;
        boolean detail = s.near;
        int pitch = s.pitch, ink = s.colour, pocket = s.pocket;
        float z = s.z;
        collector.submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            LiquidMesh.solid(eye,m,out,light, 3.19F,8.19F,z,12.81F,9.87F,z+5.5F,
                    0xFFB37C4C,0xFF794332,0xFF4E2E29);
            LiquidMesh.solid(eye,m,out,light, 3.6F,9.87F,z+.36F,12.4F,10.33F,z+5.13F,
                    0xFF263541,0xFF586874,0xFF182231);
            for (int x = 4; x <= 10; x += 6) {
                LiquidMesh.solid(eye,m,out,light, x+.24F,5.13F,z-1.68F,x+1.76F,8.20F,z+1.45F,
                        0xFF839DAB,0xFF486172,0xFF28354C);
                LiquidMesh.solid(eye,m,out,light, x+.24F,8.20F,z-1.7F,x+1.76F,9.12F,z,
                        0xFFEFA55D,0xFFBA643A,0xFF652D24);
            }
            LiquidMesh.solid(eye,m,out,light, 5.94F,8.76F,z-.08F,10.06F,9.34F,z+.02F,ink,ink,0xFF293448);
            if (!detail || eye.y() <= 10.35) return;
            for (int i = 0; i < 9; i++) {
                float x = 8.69F + (i % 3) * 1.26F, row = z + .94F + (i / 3) * 1.26F;
                LiquidMesh.cap(m,out,light,x,10.37F,row,x+1F,row+1F, i == pocket ? ink : 0xFF42566C);
            }
            LiquidMesh.cap(m,out,light,4,10.36F,z+.74F,8.18F,z+4.82F,0xFF101F2D);
            for (int i = 0; i < 4; i++) {
                float x = 4.6F + i * 1.85F;
                LiquidMesh.cap(m,out,light,x,8.05F,14.38F,x+1.33F,15.54F,i <= pitch ? ink : 0xFF2D434B);
            }
        });
        if (!s.sample.isEmpty()) {
            pose.translate(6.02F,10.83F,z+2.76F);
            pose.rotateDegrees(Axis.XP, -90);
            pose.scale(5.32F,5.32F,1.43F);
            s.sample.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, 0);
        }
        pose.popPose();
    }
}
