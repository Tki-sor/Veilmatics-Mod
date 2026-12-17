package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.OrderRackEntity;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// The geometric stack, not anyone's order contents, goes to the renderer.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class OrderRackRenderer implements BlockEntityRenderer<OrderRackEntity, OrderRackRenderer.State> {
    private static final RunLight.Lens PAPER = new RunLight.Lens(0xFFDED7AF, 0xFFB9A984, 0xFF8F8068, 0);
    private static final RunLight.Lens EDGE = new RunLight.Lens(0xFFC0AC83, 0xFF958065, 0xFF705949, 0);

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.ORDER_RACK_HEAD.getId(),
                () -> (BlockEntityRendererProvider<OrderRackEntity, State>) ctx -> new OrderRackRenderer());
    }

    public static final class State extends BlockEntityRenderState {
        SolidView eye;
        int queued, done;
        boolean draw, near, working;
        float clip, slide;
        RunLight.Lens stop;
    }

    @Override public State createRenderState() { return new State(); }

    private static float feed(long age, float partial) {
        if (age >= 8 || age < -1 || WorkshopMotion.reduced()) return 1;
        float t = Math.clamp((age + partial) / 8, 0, 1);
        return t * t * (3 - 2 * t);
    }

    @Override public void extractRenderState(OrderRackEntity rack, State s, float partial,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(rack, s, partial, camera, overlay);
        var pos = rack.getBlockPos();
        var level = rack.getLevel();
        s.draw = !rack.isEmpty() && pos.getY() <= WorkshopCutaway.ceiling() && level != null;
        if (!s.draw) return;
        s.eye = new SolidView(16 * (camera.x() - pos.getX() - .5), 16 * (camera.y() - pos.getY()),
                16 * (camera.z() - pos.getZ() - .5));
        s.near = camera.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) < 24 * 24;
        s.queued = rack.waiting();
        s.done = rack.returned();
        s.working = rack.clipped();
        long now = level.getGameTime();
        s.clip = s.near ? feed(now - rack.clippedAt(), partial) : 1;
        s.slide = s.near ? feed(now - rack.returnedAt(), partial) : 1;
        s.stop = (s.done == OrderRackEntity.CAPACITY ? RunLight.BLOCKED
                : s.working ? RunLight.WORK : s.done > 0 ? RunLight.FULL : RunLight.IDLE).at(now, partial, pos);
    }

    @Override public void submit(State s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!s.draw) return;
        int light = s.lightCoords;
        pose.pushPose();
        pose.translate(.5F, 0, .5F);
        pose.scale(.0625F, .0625F, .0625F);
        collector.submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            LiquidMesh.solid(s.eye, m, out, light, -2.4F, 11.91F, -4.92F, 2.4F, 12.23F, -4.10F, s.stop);
            if (s.queued > 0) {
                float top = 9.25F + .36F * s.queued;
                LiquidMesh.solid(s.eye, m, out, light, -3.92F, 9.25F, -2.54F, 3.92F, top, 4.74F, PAPER);
                if (s.near && s.eye.y() > top) {
                    LiquidMesh.cap(m, out, light, -2.7F, top + .02F, .6F, 1.3F, 1.1F, 0xFF807B6C);
                    LiquidMesh.cap(m, out, light, -2.7F, top + .02F, 1.7F, 2.7F, 2.2F, 0xFF807B6C);
                    for (int i = 0; i < s.queued; i++) {
                        float x = -3.65F + i * 1.99F;
                        LiquidMesh.solid(s.eye, m, out, light, x, 9.25F + i * .36F, 4.74F, x + 1.52F,
                                9.58F + i * .36F, 5.22F, EDGE);
                    }
                }
            }
            if (s.working) {
                float y = 10.82F + .26F * s.clip, front = 4.52F - 4.2F * s.clip;
                float back = Math.max(-3.29F, front - 6.95F);
                LiquidMesh.solid(s.eye, m, out, light, -3.42F, y, back, 3.42F, y + .25F, front, PAPER);
                if (s.near && s.eye.y() > y) {
                    LiquidMesh.cap(m, out, light, -2.22F, y + .27F, front - 1.22F, 2.22F, front - .75F, 0xFF81775D);
                    LiquidMesh.cap(m, out, light, -2.22F, y + .27F, front - 2.35F, .86F, front - 1.88F, 0xFF81775D);
                }
            }
            if (s.done > 0) {
                int still = s.slide == 1 ? s.done : s.done - 1;
                float top = 3.4F + .33F * still;
                if (still > 0)
                    LiquidMesh.solid(s.eye, m, out, light, -3.93F, 3.4F, -.49F, 3.93F, top, 7.36F, PAPER);
                if (still < s.done) {
                    LiquidMesh.solid(s.eye, m, out, light, -3.93F, top, -.49F, 3.93F, top + .33F, 7.36F * s.slide, PAPER);
                    top += .33F;
                }
                if (s.near && s.slide == 1 && s.eye.y() > top)
                    LiquidMesh.cap(m, out, light, 1.84F, top + .02F, 5.7F, 3.23F, 6.8F, 0xFFB65938);
            }
        });
        pose.popPose();
    }
}
