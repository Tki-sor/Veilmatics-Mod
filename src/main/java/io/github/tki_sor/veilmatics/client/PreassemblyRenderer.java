package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.JigTableEntity;
import io.github.tki_sor.veilmatics.server.PreassemblyHeadEntity;
import io.github.tki_sor.veilmatics.server.PreassemblyHeadEntity.Phase;
import io.github.tki_sor.veilmatics.simulation.AssemblyClock;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// The large jaws, cam housing and rail sockets are baked. Only paid
/// energy turns the eccentric; the platen shows a part only on delivery.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class PreassemblyRenderer implements BlockEntityRenderer<PreassemblyHeadEntity, PreassemblyRenderer.State> {
    private final DeckIcons icons;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.PREASSEMBLY_RAM.getId(),
                () -> (BlockEntityRendererProvider<PreassemblyHeadEntity, State>) PreassemblyRenderer::new);
    }

    private PreassemblyRenderer(BlockEntityRendererProvider.Context c) { icons = new DeckIcons(c.itemModelResolver()); }

    public static final class State extends BlockEntityRenderState {
        @Nullable ItemStackRenderState part;
        SolidView eye;
        RunLight.Lens light;
        float degrees, jaw;
        boolean visible, near, upright;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(PreassemblyHeadEntity head, State s, float partial,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(head, s, partial, camera, overlay);
        var pos = head.getBlockPos();
        var level = head.getLevel();
        s.visible = pos.getY() <= WorkshopCutaway.ceiling() && level != null;
        if (!s.visible) return;
        s.near = camera.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) < 24 * 24;
        s.eye = new SolidView(16 * (camera.x() - pos.getX()), 16 * (camera.y() - pos.getY()),
                16 * (camera.z() - pos.getZ()));
        long now = level.getGameTime();
        Phase phase = head.phase(now);
        float t = Math.clamp((now - head.last() + partial) / JigTableEntity.STEP, 0F, 1F);
        boolean delivered = phase == Phase.SENT;
        boolean running = (phase == Phase.WORK || delivered) && t < 1;
        boolean lit = running || phase == Phase.WORK && AssemblyClock.indicated(now - head.last(), true);
        s.light = (lit ? RunLight.WORK : switch (phase) {
            case POWER -> RunLight.OFF;
            case FULL -> RunLight.BLOCKED;
            default -> RunLight.IDLE;
        }).at(now, partial, pos);
        float amount = delivered ? JigTableEntity.WORK_J : head.charge();
        if (running && !WorkshopMotion.reduced()) amount -= head.draw() * (1 - t);
        float turn = amount / JigTableEntity.WORK_J;
        s.degrees = turn * 360F;
        s.jaw = turn < .70F ? turn / .70F : Math.max(0F, (.84F - turn) / .14F);
        s.part = s.near && delivered && s.eye.y() > 8 && t > .36F && t < 1 ? icons.icon(head.part(), level) : null;
        s.upright = CarriedPart.upright(head.part(), s.part);
    }

    @Override public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        if (!s.visible) return;
        int light = s.lightCoords;
        pose.pushPose();
        pose.scale(.0625F, .0625F, .0625F);
        out.submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, v) -> {
            LiquidMesh.solid(s.eye, m, v, light, 6.74F, 10.59F, 7.21F, 9.26F, 11.1F, 8.79F, s.light);
            float x = 10.09F + 1.84F * s.jaw;
            LiquidMesh.solid(s.eye, m, v, light, x, 7.96F, 10.84F, x + 1, 9.35F, 14.5F,
                    0xffdc9359, 0xff8f5335, 0xff532f26);
            if (s.near && s.jaw > .06F) LiquidMesh.solid(s.eye, m, v, light,
                    Math.max(10.01F, x - .9F), 8.14F, 11.94F, x, 8.98F, 13.38F,
                    0xff90a6a7, 0xff435e70, 0xff20313b);
        });
        if (s.part != null) {
            pose.pushPose();
            pose.translate(13.07F, 7.98F, 12.65F);
            CarriedPart.bed(s.part, pose, out, light, 3.02F, 1.18F, s.upright);
            pose.popPose();
        }
        if (s.near && s.eye.y() > 9) {
            pose.translate(3.36F, 0, 12.64F);
            pose.rotateDegrees(Axis.YP, s.degrees);
            var view = s.eye.relativeTo(3.36, 0, 12.64);
            double c = Math.cos(Math.toRadians(s.degrees)), d = Math.sin(Math.toRadians(s.degrees));
            var eye = new SolidView(view.x() * c - view.z() * d, view.y(), view.x() * d + view.z() * c);
            out.submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, v) -> {
                LiquidMesh.solid(eye, m, v, light, -.54F, 11.93F, -1.59F, .54F, 12.38F, 1.59F,
                        0xff95a6a4, 0xff465868, 0xff1a2b34);
                LiquidMesh.solid(eye, m, v, light, -.68F, 12.38F, -.55F, .68F, 12.87F, .55F,
                        0xffecdebc, 0xff83828a, 0xff3b424a);
                LiquidMesh.cap(m, v, light, -.44F, 12.41F, -1.49F, .44F, -.78F, 0xff234453);
            });
        }
        pose.popPose();
    }
}
