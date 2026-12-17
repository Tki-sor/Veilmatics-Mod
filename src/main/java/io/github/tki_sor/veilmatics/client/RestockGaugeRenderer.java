package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.RestockGaugeEntity;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// The brass slider shows booked units ahead of the solid teal inventory.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class RestockGaugeRenderer implements BlockEntityRenderer<RestockGaugeEntity, RestockGaugeRenderer.State> {
    private final DeckIcons deck;

    private RestockGaugeRenderer(BlockEntityRendererProvider.Context context) {
        deck = new DeckIcons(context.itemModelResolver());
    }

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.RESTOCK_GAUGE_ENTITY.getId(),
                () -> (BlockEntityRendererProvider<RestockGaugeEntity, State>) RestockGaugeRenderer::new);
    }

    public static final class State extends BlockEntityRenderState {
        Direction facing = Direction.DOWN;
        @Nullable ItemStackRenderState icon;
        boolean visible, running;
        float stock, ordered;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(RestockGaugeEntity meter, State s, float partial, Vec3 camera,
            ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(meter, s, partial, camera, overlay);
        var level = meter.getLevel();
        var pos = meter.getBlockPos();
        var face = meter.face();
        double x = camera.x - pos.getX() - .5, y = camera.y - pos.getY() - .5, z = camera.z - pos.getZ() - .5;
        double d = x*x + y*y + z*z;
        s.visible = level != null && pos.getY() <= WorkshopCutaway.ceiling() && meter.item() != Items.AIR
                && d < 38*38 && x*face.getStepX()+y*face.getStepY()+z*face.getStepZ() < .5;
        if (!s.visible) return;
        s.facing = face;
        s.icon = d < 25*25 ? deck.icon(meter.item(), level) : null;
        s.stock = meter.signal()/15F;
        s.ordered = meter.inbound()/15F;
        s.running = meter.linked() && !meter.stopped();
    }

    @Override public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        if (s.visible) draw(pose, out, s.lightCoords, s.facing, s.icon, s.stock, s.ordered, s.running);
    }

    static void sample(PoseStack pose, SubmitNodeCollector out, int light, Direction facing,
            @Nullable ItemStackRenderState icon, float fill, float due) {
        draw(pose, out, light, facing, icon, fill, due, true);
    }

    private static void draw(PoseStack pose, SubmitNodeCollector out, int light, Direction facing,
            @Nullable ItemStackRenderState icon, float fill, float due, boolean running) {
        pose.pushPose();
        pose.translate(.5F,.5F,.5F);
        if (facing.getAxis().isHorizontal()) pose.rotateDegrees(Axis.YP, 180 - facing.toYRot());
        else pose.rotateDegrees(Axis.XP, facing == Direction.DOWN ? -90 : 90);
        pose.scale(.0625F,.0625F,.0625F);
        pose.translate(-8,-8,-8);
        float a = 3 + 10 * Math.clamp(fill, 0, 1);
        float b = Math.min(13, a + 10 * Math.max(0, due));
        out.submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (p,m) -> {
            if (a > 3) LiquidMesh.volume(p,m,light,3,3.52F,3.8F,a,5.12F,4.05F,
                    0xff89cdbe,0xff4da89b,0xff367975);
            if (b > a) LiquidMesh.volume(p,m,light,a,3.7F,3.8F,b,4.8F,4.05F,
                    0xffffcd83,0xffce8a53,0xffa05e39);
            LiquidMesh.volume(p,m,light,b-.21F,3.32F,4.06F,b+.21F,5.28F,4.69F,
                    0xfff9e7b8,0xffe5c38f,0xffa0805d);
            if (!running) LiquidMesh.volume(p,m,light,4.87F,12,4.51F,11.13F,13.12F,4.79F,
                    0xff937252,0xff694531,0xff523727);
        });
        if (icon != null) {
            pose.translate(8,8.72F,3.34F);
            pose.rotateDegrees(Axis.XP,90);
            CarriedPart.rest(icon, pose, out, light, 5.25F, 1.41F);
        }
        pose.popPose();
    }
}
