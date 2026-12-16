package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.DispatchTableBlock;
import io.github.tki_sor.veilmatics.server.DispatchTableEntity;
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
import net.minecraft.util.Mth;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// A stamped docket, a directional discharge jaw and one arc per committed pick.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class DispatchRenderer implements BlockEntityRenderer<DispatchTableEntity, DispatchRenderer.State> {
    private final DeckIcons icons;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.DISPATCH_ARM.getId(),
                () -> (BlockEntityRendererProvider<DispatchTableEntity, State>) DispatchRenderer::new);
    }

    private DispatchRenderer(BlockEntityRendererProvider.Context context) { icons = new DeckIcons(context.itemModelResolver()); }

    public static final class State extends BlockEntityRenderState {
        @Nullable ItemStackRenderState parcel;
        Direction exit;
        DispatchTableEntity.Phase phase;
        float angle, reach, lift;
        int progress;
        RunLight.Lens lens = RunLight.IDLE.still(), mouth = RunLight.IDLE.still();
        SolidView crank = SolidView.RELATIVE;
        boolean visible, detail, upright;
    }

    private static float yaw(Direction face) {
        return face.getAxis().isHorizontal() ? 180 - face.toYRot() : face == Direction.UP ? 90 : -90;
    }

    private static float smooth(float value) {
        value = Math.clamp(value, 0F, 1F);
        return value * value * (3 - 2 * value);
    }

    @Override public State createRenderState() { return new State(); }

    @Override public void extractRenderState(DispatchTableEntity table, State state, float partial,
                                              Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(table, state, partial, camera, overlay);
        var level = table.getLevel();
        var pos = table.getBlockPos();
        state.visible = level != null && pos.getY() <= WorkshopCutaway.ceiling();
        if (!state.visible) return;
        MotorWorks.water(table, table.waterSide(), table.movedAt(), DispatchTableEntity.INTERVAL, camera);
        state.exit = table.getBlockState().getValue(DispatchTableBlock.FACING);
        state.phase = table.phase();
        state.progress = table.output();
        double dx = camera.x - pos.getX() - .5, dy = camera.y - pos.getY() - .5, dz = camera.z - pos.getZ() - .5;
        double range = dx * dx + dy * dy + dz * dz;
        state.detail = range < 18 * 18;
        state.parcel = null;

        long now = level.getGameTime(), at = table.movedAt();
        boolean paid = (state.phase == DispatchTableEntity.Phase.WORK || state.phase == DispatchTableEntity.Phase.READY)
                && table.thrown() != Items.AIR && at != Long.MIN_VALUE && at <= now;
        float t = paid ? Math.min(1, (now - at + partial) / DispatchTableEntity.INTERVAL) : 1;
        state.lens = switch (state.phase) {
            case POWER, PAUSED -> RunLight.OFF.still();
            default -> (t < 1 ? RunLight.WORK : RunLight.IDLE).still();
        };
        // The pen marks order completion; only a rejected output flashes the lip.
        state.mouth = state.phase == DispatchTableEntity.Phase.FULL
                ? RunLight.BLOCKED.at(now, partial, pos) : state.lens;
        float sweep = 1 - smooth(t / .24F) + smooth((t - .3F) / .46F);
        float start = yaw(table.source());
        float turn = Mth.wrapDegrees(yaw(state.exit) - start);
        state.angle = start + turn * sweep;
        // A vertical handoff seats in the lift pocket beside the spindle.
        float delivery = state.exit.getAxis().isHorizontal() ? 5.91F : 4.92F;
        float pickup = table.source().getAxis().isHorizontal() ? 5.85F : 4.92F;
        float park = switch (state.phase) {
            case EMPTY, SHORT, OFFLINE, POWER, PAUSED -> 3.15F;
            default -> delivery;
        };
        state.reach = pickup + (delivery - pickup) * sweep + (park - delivery) * smooth((t - .75F) * 4);
        state.lift = smooth((t - .23F) / .16F) - smooth((t - .63F) / .16F);
        double angle = Math.toRadians(state.angle), c = Math.cos(angle), s = Math.sin(angle);
        state.crank = new SolidView(16 * (dx * c - dz * s), 16 * (dy + .5), 16 * (dz * c + dx * s));
        if (range < 30 * 30 && t >= .23F && t < .79F) {
            state.parcel = icons.icon(table.thrown(), level);
            state.upright = CarriedPart.upright(table.thrown(), state.parcel);
        }
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.visible) return;
        poses.pushPose();
        poses.translate(.5F, 0, .5F);
        poses.scale(.0625F, .0625F, .0625F);
        int light = state.lightCoords;
        boolean loaded = state.phase != DispatchTableEntity.Phase.EMPTY;
        boolean detail = state.detail;
        var lamp = state.lens;
        var lip = state.mouth;
        float scale = state.progress * 4F / 15;
        if (loaded) collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            LiquidMesh.volume(m, out, light, 1.62F, 9, 2.42F, 6.38F, 9.27F, 5.86F,
                    0xFFBDA881, 0xFF8D7858, 0xFF614932);
            if (!detail) return;
            LiquidMesh.cap(m, out, light, 2, 9.29F, 3.03F, 6, 3.57F, 0xFF35444B);
            if (scale > 0) LiquidMesh.cap(m, out, light, 2, 9.31F, 3.03F, 2 + scale, 3.57F, 0xFF437E76);
            if (state.progress == 15)
                LiquidMesh.cap(m, out, light, 5.1F, 9.29F, 4.64F, 6, 5.48F, 0xFF734737);
        });

        // The fixed bronze guides are baked. Keep the lamp on deck even
        // when the receiving crate is below the floor.
        poses.pushPose();
        poses.rotateDegrees(Axis.YP, yaw(state.exit));
        boolean lift = state.exit.getAxis().isVertical();
        float top = state.phase == DispatchTableEntity.Phase.FULL ? 9.27F : 8.38F;
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            LiquidMesh.volume(m, out, lip.light(light), -1.93F, lift ? 8.22F : 6.42F, lift ? -5.97F : -7.94F,
                    1.93F, top, lift ? -4.41F : -7.02F, lip.top(), lip.side(), lip.shade());
        });
        poses.popPose();

        poses.rotateDegrees(Axis.YP, state.angle);
        var eye = state.crank;
        float arm = state.reach;
        float y = 10.22F + state.lift * 1.46F;
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            LiquidMesh.solid(eye, m, out, light, -1.72F, 10, -1.72F, 1.72F, y + 2.36F, 1.72F, 0xFF687F88, 0xFF314452, 0xFF142336);
            LiquidMesh.solid(eye, m, out, lamp.light(light), -1.22F, y + 2.36F, -1.22F, 1.22F, y + 2.8F, 1.22F,
                    lamp.top(), lamp.side(), lamp.shade());
            LiquidMesh.solid(eye, m, out, light, -2.28F, y, -arm - 1.11F, 2.28F, y + .54F, -arm + 1.06F,
                    0xFFD99A5D, 0xFF875245, 0xFF40272A);
            for (int s = -1; s <= 1; s += 2) {
                float x = s * 1.96F;
                LiquidMesh.solid(eye, m, out, light, x - .34F, y + .2F, -arm - 1.24F, x + .34F, y + 1.36F, .95F,
                        0xFFDB9558, 0xFFAE5739, 0xFF6D4038);
                if (detail) LiquidMesh.solid(eye, m, out, light, x - .37F, y + 1.36F, -arm - .48F, x + .37F, y + 2.04F,
                        -arm + .64F, 0xFF93A6A7, 0xFF445A67, 0xFF263742);
            }
        });
        if (state.parcel != null) {
            poses.translate(0, y + .57F, -arm);
            CarriedPart.bed(state.parcel, poses, collector, light, 3.14F, 1.12F, state.upright);
        }
        poses.popPose();
    }
}
