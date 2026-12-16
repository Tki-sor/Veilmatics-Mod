package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.JigTableEntity;
import io.github.tki_sor.veilmatics.server.LocatorTableEntity;
import io.github.tki_sor.veilmatics.server.TransferTrayBlock;
import io.github.tki_sor.veilmatics.server.TransferTrayEntity;
import io.github.tki_sor.veilmatics.simulation.FittingMotion;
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
        SolidView eye = SolidView.RELATIVE;
        FittingMotion.Pose head;
        FittingMotion.Lip lip;
        ItemStackRenderState finished;
        float cargoAge;
        boolean blocked, loaded;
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
        state.lip = null;
        state.blocked = state.loaded = false;
        if (level == null || pos.getY() > WorkshopCutaway.ceiling()) return;
        state.near = camera.distanceToSqr(pos.getX() + .5, pos.getY() + .25, pos.getZ() + .5) <= 22 * 22;
        state.turn = -tray.getBlockState().getValue(TransferTrayBlock.FACE).toYRot();
        var jig = tray instanceof JigTableEntity table ? table : null;
        var station = tray instanceof LocatorTableEntity body ? body : null;
        if (jig != null || station != null) {
            var normal = tray.getBlockState().getValue(TransferTrayBlock.FACE);
            var right = normal.getCounterClockWise();
            double x = 16 * (camera.x - pos.getX() - .5);
            double z = 16 * (camera.z - pos.getZ() - .5);
            state.eye = new SolidView(x * right.getStepX() + z * right.getStepZ(),
                    16 * (camera.y - pos.getY()) - (jig == null ? 6 : 8),
                    x * normal.getStepX() + z * normal.getStepZ());
        }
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
            var exit = jig.outfeed();
            if (exit != null) {
                var front = tray.getBlockState().getValue(TransferTrayBlock.FACE);
                var right = front.getCounterClockWise();
                int x = exit.getStepX() * right.getStepX() + exit.getStepZ() * right.getStepZ();
                int z = exit.getStepX() * front.getStepX() + exit.getStepZ() * front.getStepZ();
                state.lip = FittingMotion.lip(x, exit.getStepY(), z);
                state.blocked = jig.phase() == JigTableEntity.Phase.BLOCKED;
                state.loaded = jig.slide() > 0 && jig.product() != Items.AIR;
                if (state.loaded && state.near) {
                    state.cargoAge = level.getGameTime() - jig.stamp() + partial;
                    if (state.finished == null) state.finished = new ItemStackRenderState();
                    state.finished.clear();
                    models.updateForTopItem(state.finished, new ItemStack(jig.product()), ItemDisplayContext.FIXED,
                            level, null, 0);
                }
            }
            state.jig = true;
            state.issue = jig.issue();
            int stencil = 0;
            for (int slot = 0; slot < TransferTrayEntity.SLOTS; ++slot) {
                if (jig.print(slot) != Items.AIR) stencil |= 1 << slot;
            }
            state.head = FittingMotion.sample(stencil, jig.carriage(level.getGameTime(), partial),
                    (float) jig.charge() / JigTableEntity.WORK_J,
                    (level.getGameTime() - jig.stamp() + partial) / JigTableEntity.STEP, age / JigTableEntity.STEP);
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
        if (state.locating || state.jig) {
            var eye = state.eye;
            boolean near = state.near;
            if (state.locating) {
                float gap = 7.18F - .95F * state.carriage;
                collector.submitCustomGeometry(poses, RenderTypes.entitySolid(PressBridge.ATLAS), (m, out) ->
                        PressBridge.jaws(m, out, light, eye, gap, near, tint));
            } else {
                var spindle = state.head;
                var lip = state.lip;
                boolean loaded = state.loaded, blocked = state.blocked;
                collector.submitCustomGeometry(poses, RenderTypes.entitySolid(PressBridge.ATLAS), (m, out) -> {
                    PressBridge.gantry(m, out, light, eye, spindle, near, tint);
                    if (lip != null) PressBridge.lip(m, out, light, eye, lip, near, blocked, loaded);
                });
                // No decorative result on a successful direct handoff. A
                // second piece appears only while still owned by this slide.
                if (near && loaded && lip != null && !state.finished.isEmpty()) {
                    poses.pushPose();
                    float age = state.cargoAge;
                    poses.translate(lip.cargoX(age), lip.cargoY(age), lip.cargoZ(age));
                    poses.rotateDegrees(Axis.XP, -90);
                    stamp(state.finished, poses, collector, light, 2.34F, 1.15F);
                    poses.popPose();
                }
            }
        }
        if (state.jig) {
            float quota = state.quota;
            collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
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
            stamp(state.icons[i], poses, collector, light, 3.28F, 1.44F);
            poses.popPose();
        }
        poses.popPose();
    }

    private static void stamp(ItemStackRenderState icon, PoseStack poses, SubmitNodeCollector collector, int light,
                              float size, float height) {
        // Thin shafts, bent pipe fittings and flat tags have very
        // different FIXED transforms. Centre the baked silhouette, not
        // the block's invisible 16 px cube, inside a single pocket.
        var box = icon.getModelBoundingBox();
        double width = Math.max(box.getXsize(), box.getYsize());
        if (Double.isFinite(width) && width > .001 && Double.isFinite(box.getZsize())) {
            float xy = (float) Math.min(8D, size / width);
            float depth = (float) Math.min(3.4D, height / Math.max(.001D, box.getZsize()));
            poses.scale(xy, xy, depth);
            poses.translate((float) (-(box.minX + box.maxX) / 2), (float) (-(box.minY + box.maxY) / 2),
                    (float) (-(box.minZ + box.maxZ) / 2));
        } else poses.scale(size, size, height);
        icon.submit(poses, collector, light, OverlayTexture.NO_OVERLAY, 0);
    }
}
