package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.JigTableEntity;
import io.github.tki_sor.veilmatics.server.LocatorTableEntity;
import io.github.tki_sor.veilmatics.server.TransferTrayBlock;
import io.github.tki_sor.veilmatics.server.TransferTrayEntity;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// A deck is quiet when empty. The material nameplate rides on a deeper stack as the real cell fills.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class TransferTrayRenderer implements BlockEntityRenderer<TransferTrayEntity, TransferTrayRenderer.State> {
    private final ItemModelResolver models;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.JIG_SHUTTLE.getId(),
                () -> (BlockEntityRendererProvider<TransferTrayEntity, State>) TransferTrayRenderer::new);
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.LOCATOR_SLIDE.getId(),
                () -> (BlockEntityRendererProvider<TransferTrayEntity, State>) TransferTrayRenderer::new);
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.TRAY_CELLS.getId(),
                () -> (BlockEntityRendererProvider<TransferTrayEntity, State>) TransferTrayRenderer::new);
    }

    private TransferTrayRenderer(BlockEntityRendererProvider.Context context) { models = context.itemModelResolver(); }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState[] icons = new ItemStackRenderState[TransferTrayEntity.SLOTS];
        int heights, hints, issue, tint;
        float turn, carriage, quota;
        float slide, dx, dy, dz, yaw;
        boolean near, jig, locating, coupled;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(TransferTrayEntity tray, State state, float partial,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(tray, state, partial, camera, overlay);
        var level = tray.getLevel();
        var pos = tray.getBlockPos();
        state.heights = state.hints = 0;
        state.jig = state.locating = state.coupled = false;
        state.slide = 0;
        if (level == null || pos.getY() > WorkshopCutaway.ceiling()) return;
        state.near = camera.distanceToSqr(pos.getX() + .5, pos.getY() + .25, pos.getZ() + .5) <= 22 * 22;
        state.turn = -tray.getBlockState().getValue(TransferTrayBlock.FACE).toYRot();
        var jig = tray instanceof JigTableEntity table ? table : null;
        var station = tray instanceof LocatorTableEntity body ? body : null;
        if (station != null) {
            state.locating = true;
            state.issue = station.issue();
            state.carriage = station.closure(level.getGameTime(), partial);
            state.tint = switch (station.phase()) {
                case CLAMP, SLIDE, DONE -> 0xFF8DE9C7;
                case EXTRA, UNSAFE, BACKWARDS, OUTLET -> 0xFFE98359;
                case POWER, PARTS -> 0xFFE9BE79;
                default -> 0xFF415567;
            };
        }
        if (jig != null) {
            state.coupled = jig.paired();
            // The finishing table owns this set from the moment of transfer.
            // Draw it travelling, never a second, decorative copy of these items.
            float age = level.getGameTime() - jig.transferred() + partial;
            if (age >= 0 && age < 7) {
                var front = tray.getBlockState().getValue(TransferTrayBlock.FACE);
                var right = front.getCounterClockWise();
                var origin = jig.origin();
                float t = age / 7;
                state.slide = 1 - t * t * (3 - 2 * t);
                state.dx = 16 * (origin.getStepX() * right.getStepX() + origin.getStepZ() * right.getStepZ());
                state.dy = 16 * origin.getStepY() - 2;
                state.dz = 16 * (origin.getStepX() * front.getStepX() + origin.getStepZ() * front.getStepZ());
                state.yaw = net.minecraft.util.Mth.wrapDegrees(-jig.heading().toYRot() - state.turn);
            }
            state.jig = true;
            state.issue = jig.issue();
            state.carriage = jig.carriage(level.getGameTime(), partial);
            state.quota = jig.dialGoal() == 0 ? -1 : (float) jig.dialFilled() / jig.dialGoal();
            state.tint = switch (jig.phase()) {
                case SENT, WORK, FILLED -> 0xFF83F4CA;
                case EXTRA, UNSAFE, BLOCKED -> 0xFFE98359;
                case POWER, PARTS -> 0xFFE9BE79;
                default -> 0xFF4B7378;
            };
        }
        for (int i = 0; i < state.icons.length; i++) {
            var sample = tray.mark(i);
            if (tray.height(i) == 0 || sample == Items.AIR) {
                if (station != null) sample = station.print(i);
                else if (jig != null) sample = jig.print(i);
                if (sample == Items.AIR) continue;
                state.hints |= 1 << i;
                if (state.locating || state.coupled) continue;
            }
            state.heights |= tray.height(i) << (2 * i);
            if (!state.near) continue;
            var icon = state.icons[i];
            if (icon == null) icon = state.icons[i] = new ItemStackRenderState();
            icon.clear();
            models.updateForTopItem(icon, new ItemStack(sample), ItemDisplayContext.FIXED, level, null, 0);
        }
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        int heights = state.heights, light = state.lightCoords;
        if (heights == 0 && !state.jig && !state.locating) return;
        int hints = state.hints;
        int issue = state.jig || state.locating ? state.issue : -1, tint = state.tint;
        poses.pushPose();
        poses.translate(.5F, state.jig ? .5F : state.locating ? .375F : 0F, .5F);
        poses.scale(.0625F, .0625F, .0625F);
        poses.rotateDegrees(Axis.YP, state.turn);
        if (state.locating) {
            float gap = 7.18F - .95F * state.carriage;
            boolean near = state.near;
            collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
                // Both stops move an equal distance and centre the loaded die.
                for (int side = -1; side <= 1; side += 2) {
                    float x = side * gap;
                    LiquidMesh.volume(m, out, light, x - .63F, 3.91F, -5.83F, x + .63F, 4.97F, 5.83F,
                            0xFFCD8553, 0xFF955035, 0xFF452A2E);
                    if (near) for (int i = -1; i <= 1; ++i) {
                        float z = i * 4;
                        LiquidMesh.volume(m, out, light, x - .76F, 4.93F, z - .98F,
                                x + .76F, 5.59F, z + .98F, 0xFFF3B975, 0xFFBB6840, 0xFF784337);
                        LiquidMesh.volume(m, out, light, x - .28F, 5.57F, z - .27F,
                                x + .28F, 5.7F, z + .27F, 0xFF54697A, 0xFF41566A, 0xFF1B2434);
                    }
                }
                LiquidMesh.volume(m, out, light, -2.9F, 3.98F, 6.73F, 2.9F, 4.18F, 7.38F,
                        tint, tint, 0xFF203040);
            });
        }
        if (state.jig) {
            float travel = state.carriage * 13.6F - 6.8F, quota = state.quota;
            boolean near = state.near;
            collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
                // Crosshead rides on the two steel edges. It only advances
                // as real work is paid, and recoils on a completed batch.
                LiquidMesh.volume(m, out, light, -7.7F, 6.97F, travel - .54F, 7.7F, 7.93F, travel + .54F,
                        0xFFB5C1BC, 0xFF526B7A, 0xFF1A303D);
                for (int side = -1; side <= 1; side += 2) {
                    float x = side * 7.02F;
                    LiquidMesh.volume(m, out, light, x - .8F, 3.95F, travel - 1.07F,
                            x + .8F, 8.28F, travel + 1.07F, 0xFFDE995C, 0xFFAD603C, 0xFF502F30);
                    if (near) LiquidMesh.volume(m, out, light, x - .5F, 8.25F, travel - .42F,
                            x + .5F, 8.52F, travel + .42F, tint, tint, 0xFF303F4F);
                }
                if (quota >= 0) {
                    LiquidMesh.volume(m, out, light, -4.92F, 1.13F, 7.96F, 4.92F, 2F, 8.03F,
                            0xFF3C505C, 0xFF162431, 0xFF12202D);
                    if (quota > 0) {
                        int ink = quota == 1 ? 0xFF7DE5C7 : 0xFFEDBA6D;
                        LiquidMesh.volume(m, out, light, -4.72F, 1.31F, 8.02F, -4.72F + 9.44F * quota, 1.84F, 8.09F,
                                ink, ink, 0xFF433935);
                    }
                }
                LiquidMesh.volume(m, out, light, -2.42F, 3.99F, 7.06F, 2.42F, 4.22F, 7.72F,
                        tint, tint, 0xFF354558);
            });
        }
        if (state.slide > 0) {
            float s = state.slide;
            poses.translate(s * state.dx, s * state.dy + 6 * s * (1 - s), s * state.dz);
            poses.rotateDegrees(Axis.YP, s * state.yaw);
        }
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            for (int i = 0; i < TransferTrayEntity.SLOTS; i++) {
                int pile = (heights >> (2 * i)) & 3;
                float x = (i % 3 - 1) * 4, z = (i / 3 - 1) * 4;
                if (pile == 0) {
                    if ((hints & (1 << i)) != 0) {
                        int ink = issue == i ? tint : 0xFF7E9994;
                        LiquidMesh.volume(m, out, light, x - .93F, 4.01F, z + 1.33F,
                                x + .93F, 4.21F, z + 1.61F, ink, ink, 0xFF2C3640);
                    }
                    continue;
                }
                float h = 3.32F + pile * .58F;
                LiquidMesh.volume(m, out, light, x - 1.76F, 3F, z - 1.76F, x + 1.76F, h, z + 1.76F,
                        0xFF364C5B, 0xFF254052, 0xFF132A37);
                int lip = issue == i ? tint : pile == 3 ? 0xFFEBA866 : pile == 2 ? 0xFF68CDB4 : 0xFF578A89;
                LiquidMesh.volume(m, out, light, x - 1.76F, h - .5F, z + 1.62F, x + 1.76F, h + .04F, z + 1.81F,
                        lip, lip, 0xFF182C36);
            }
        });
        if (state.near) for (int i = 0; i < state.icons.length; i++) {
            int pile = (heights >> (2 * i)) & 3;
            boolean printed = (hints & (1 << i)) != 0;
            if (pile == 0 && (!printed || state.locating || state.coupled) || state.icons[i] == null || state.icons[i].isEmpty()) continue;
            poses.pushPose();
            poses.translate((i % 3 - 1) * 4F, 4.18F + pile * .58F, (i / 3 - 1) * 4F);
            poses.rotateDegrees(Axis.XP, -90);
            if (printed) poses.scale(.54F, .54F, .08F);
            // Thin shafts, bent pipe fittings and flat tags have very
            // different FIXED transforms. Centre the baked silhouette, not
            // the block's invisible 16 px cube, inside a single pocket.
            var box = state.icons[i].getModelBoundingBox();
            double width = Math.max(box.getXsize(), box.getYsize());
            if (Double.isFinite(width) && width > .001 && Double.isFinite(box.getZsize())) {
                float xy = (float) Math.min(8D, 3.28D / width);
                float depth = (float) Math.min(3.4D, 1.44D / Math.max(.001D, box.getZsize()));
                poses.scale(xy, xy, depth);
                poses.translate((float) (-(box.minX + box.maxX) / 2), (float) (-(box.minY + box.maxY) / 2),
                        (float) (-(box.minZ + box.maxZ) / 2));
            } else poses.scale(3.6F, 3.6F, 2.1F);
            state.icons[i].submit(poses, collector, light, OverlayTexture.NO_OVERLAY, 0);
            poses.popPose();
        }
        poses.popPose();
    }
}
