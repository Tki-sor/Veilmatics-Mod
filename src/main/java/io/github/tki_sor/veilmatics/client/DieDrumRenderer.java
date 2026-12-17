package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.DieDrumBlock;
import io.github.tki_sor.veilmatics.server.DieDrumEntity;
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

/// A one-station indexing head. Only the item on its top plaque is public.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class DieDrumRenderer implements BlockEntityRenderer<DieDrumEntity, DieDrumRenderer.State> {
    private final DeckIcons icons;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.DIE_HEAD.getId(),
                () -> (BlockEntityRendererProvider<DieDrumEntity, State>) DieDrumRenderer::new);
    }

    private DieDrumRenderer(BlockEntityRendererProvider.Context context) { icons = new DeckIcons(context.itemModelResolver()); }

    public static final class State extends BlockEntityRenderState {
        @Nullable ItemStackRenderState sample;
        SolidView eye;
        RunLight.Lens lens;
        Direction throat;
        int done, length, filled;
        float degrees;
        boolean draw, near, upright;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(DieDrumEntity head, State s, float partial,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(head, s, partial, camera, overlay);
        var pos = head.getBlockPos();
        var level = head.getLevel();
        s.draw = pos.getY() <= WorkshopCutaway.ceiling() && level != null;
        if (!s.draw) return;
        s.near = camera.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) < 25 * 25;
        s.eye = new SolidView(16 * (camera.x() - pos.getX() - .5), 16 * (camera.y() - pos.getY()),
                16 * (camera.z() - pos.getZ() - .5));
        var face = head.getBlockState().getValue(DieDrumBlock.FACING);
        s.throat = head.phase() == DieDrumEntity.Phase.SPARES || head.phase() == DieDrumEntity.Phase.RETURNING
                ? face.getOpposite() : face;
        s.length = head.length();
        s.done = head.line();
        s.filled = head.restocking() ? head.shutters() : -1;
        long now = level.getGameTime();
        float f = switch (head.phase()) {
            case EMPTY, DONE -> 0;
            case TURN -> Math.clamp((now - head.enteredAt() + partial) / DieDrumEntity.TURN, 0F, 1F);
            default -> 1;
        };
        s.degrees = (head.sector() + (WorkshopMotion.reduced() ? Math.round(f) : f * f * (3 - 2 * f))) * 45F;
        var light = switch (head.phase()) {
            case TURN -> f < 1 ? RunLight.WORK : RunLight.IDLE;
            case SPARES, CLEAR, NO_ROOM, SHELF -> RunLight.BLOCKED;
            case NO_TABLE, UNSUPPORTED, BUSY, LOST, RESEARCH, NO_BIN -> RunLight.FULL;
            case EMPTY, DONE, WORK, READY, DRY -> RunLight.IDLE;
            case RETURNING -> RunLight.WORK;
            case STOP -> RunLight.OFF;
        };
        s.lens = light.at(now, partial, pos);
        s.sample = s.near && s.eye.y() > 12 && head.sign() != Items.AIR && !face.getAxis().isVertical()
                ? icons.icon(head.sign(), level) : null;
        s.upright = CarriedPart.upright(head.sign(), s.sample);
    }

    @Override public void submit(State s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!s.draw) return;
        int light = s.lightCoords;
        pose.pushPose();
        pose.translate(.5F, 0, .5F);
        pose.scale(.0625F, .0625F, .0625F);
        collector.submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            var face = s.throat;
            var axis = face.getAxis();
            if (axis.isVertical()) {
                float y = face == Direction.UP ? 14.12F : .12F;
                LiquidMesh.solid(s.eye, m, out, light, 3, y, -.7F, 3.49F, y + 1.76F, .7F, s.lens);
            } else {
                float x = face.getStepX() * 7.48F, z = face.getStepZ() * 7.48F;
                float w = axis == Direction.Axis.X ? .44F : 2, d = axis == Direction.Axis.Z ? .44F : 2;
                LiquidMesh.solid(s.eye, m, out, light, x - w, 8.8F, z - d, x + w, 9.46F, z + d, s.lens);
            }
            if (!s.near || s.eye.y() <= 5.04) return;
            for (int i = 0; i < s.length; i++) {
                float along = i % 6 * 1.5F - 4.25F, edge = i < 6 ? 6.07F : -6.93F;
                boolean full = s.filled < 0 ? i < s.done : (s.filled & 1 << i) != 0;
                int ink = full ? 0xFFC59261 : i == s.done ? s.lens.top() : 0xFF233B4B;
                if (axis == Direction.Axis.Z)
                    LiquidMesh.cap(m, out, light, edge, 5.04F, along, edge + .84F, along + 1, ink);
                else LiquidMesh.cap(m, out, light, along, 5.04F, edge, along + 1, edge + .84F, ink);
            }
        });
        // The faceted rim is made from two interlocking forgings. The
        // shutters share a transform, so no per-frame mesh is rebaked.
        forging(s, pose, collector, s.degrees, true);
        forging(s, pose, collector, s.degrees + 45, false);
        if (s.sample != null) {
            pose.translate(0, 12, 0);
            CarriedPart.bed(s.sample, pose, collector, light, 6F, 1.3F, s.upright);
        }
        pose.popPose();
    }

    private static void forging(State s, PoseStack pose, SubmitNodeCollector collector, float angle, boolean first) {
        int light = s.lightCoords;
        boolean near = s.near;
        double cos = Math.cos(Math.toRadians(angle)), sin = Math.sin(Math.toRadians(angle));
        var view = s.eye;
        SolidView eye = new SolidView(view.x() * cos - view.z() * sin, view.y(), view.x() * sin + view.z() * cos);
        pose.pushPose();
        pose.rotateDegrees(Axis.YP, angle);
        collector.submitCustomGeometry(pose, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            float y = first ? 11.28F : 11.23F;
            LiquidMesh.solid(eye, m, out, light, -4.92F, first ? 9F : 9.10F, -4.92F, 4.92F, y, 4.92F,
                    0xFF475E72, 0xFF233C50, 0xFF182534);
            if (first) {
                LiquidMesh.solid(eye, m, out, light, -3.6F, 11.28F, -3.6F, 3.6F, 11.94F, 3.6F,
                        0xFF253847, 0xFF829794, 0xFF152531);
                if (eye.y() > 11.95)
                    LiquidMesh.cap(m, out, light, -3.16F, 11.96F, -3.16F, 3.16F, 3.16F, 0xFF142536);
            }
            for (int side = -1; side <= 1; side += 2) {
                float u = side * 4.98F;
                LiquidMesh.solid(eye, m, out, light, u - 1.29F, 9.64F, -1.59F, u + 1.29F, 11.94F, 1.59F,
                        0xFFD29B66, 0xFF925237, 0xFF492E2D);
                LiquidMesh.solid(eye, m, out, light, -1.59F, 9.64F, u - 1.29F, 1.59F, 11.94F, u + 1.29F,
                        0xFF91A6AC, 0xFF576F80, 0xFF223443);
                if (eye.y() <= 12) continue;
                // The index dog repeats the throat signal above stacked equipment.
                boolean index = first && side > 0;
                if (index)
                    LiquidMesh.cap(m, out, s.lens.light(light), u - .88F, 11.96F, -1.09F,
                            u + .88F, 1.09F, s.lens.top());
                if (!near) continue;
                if (!index) {
                    LiquidMesh.cap(m, out, light, u - .75F, 11.96F, -.85F, u + .75F, .85F, 0xFF513933);
                    LiquidMesh.cap(m, out, light, u - .46F, 11.98F, -.42F, u + .46F, .42F, 0xFFD09052);
                }
                LiquidMesh.cap(m, out, light, -1.07F, 11.96F, u - .88F, 1.07F, u + .88F, 0xFF253B4B);
                // A pair of copper catches distinguishes the repeating
                // roll from a one-shot ticket without another HUD badge.
                int clip = s.filled >= 0 && first ? 0xffdda15f : 0xff667f87;
                LiquidMesh.cap(m, out, light, -.65F, 11.98F, u - .47F, .65F, u + .47F, clip);
            }
        });
        pose.popPose();
    }
}
