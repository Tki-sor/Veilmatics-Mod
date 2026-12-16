package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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

/// Press the clasp on the same beat as the committed transfer. No decorative cargo in an idle lane.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class CaseRollerRenderer implements BlockEntityRenderer<CaseRollerEntity, CaseRollerRenderer.State> {
    private final DeckIcons icons;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.ROLLER_DRUM.getId(),
                () -> (BlockEntityRendererProvider<CaseRollerEntity, State>) CaseRollerRenderer::new);
    }

    private CaseRollerRenderer(BlockEntityRendererProvider.Context context) { icons = new DeckIcons(context.itemModelResolver()); }

    public static final class State extends BlockEntityRenderState {
        @Nullable ItemStackRenderState parcel;
        Direction front, source, outlet, loose;
        @Nullable Direction stopped;
        RunLight.Lens lamp;
        SolidView eye = SolidView.RELATIVE;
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
        state.stopped = table.stoppedAt();
        double dx = camera.x() - pos.getX() - .5, dz = camera.z() - pos.getZ() - .5;
        int fx = state.front.getStepX(), fz = state.front.getStepZ();
        state.eye = new SolidView(16 * (dz * fx - dx * fz), 16 * (camera.y() - pos.getY()),
                -16 * (dx * fx + dz * fz));
        state.job = table.job();
        state.progress = table.output();
        state.detail = camera.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) < 22 * 22;
        state.source = table.origin();
        state.outlet = table.outlet();
        state.loose = table.loosePort();
        long now = level.getGameTime();
        state.time = table.phase() != CaseRollerEntity.Phase.SENT || table.movedAt() == Long.MIN_VALUE ? 1 :
                Math.clamp((now - table.movedAt() + partial) / CaseRollerEntity.INTERVAL, 0F, 1F);
        var motor = switch (table.phase()) {
            case SENT -> state.time < 1 ? RunLight.WORK : RunLight.IDLE;
            case RUN -> RunLight.WORK; // real payment on the charge gauge, no case until transfer
            case POWER, PAUSED -> RunLight.OFF;
            case RETURN, JAM -> RunLight.BLOCKED;
            default -> RunLight.IDLE;
        };
        state.lamp = motor.at(now, partial, pos);
        state.parcel = state.detail && state.time < 1 && table.sample() != Items.AIR
                ? icons.icon(table.sample(), level) : null;
    }

    /// The open case leaves .17 px at centre, .05 px on a lateral stroke.
    private static float run(Direction front, Direction side, boolean loose) {
        if (side.getAxis().isVertical()) return loose ? .13F : side == Direction.UP ? 1.04F : .02F;
        if (side.getAxis() == front.getAxis()) return loose ? 5.8F : 4.94F;
        return loose ? 2.04F : .12F;
    }

    /// Inbound and outbound strokes never overlap. Express the one live leg
    /// in the cradle's coordinates so the jaw and case share a single pass.
    private static void cradle(PoseStack.Pose m, VertexConsumer out, SolidView eye, int light,
                               Direction front, Direction side, float t, boolean opening, boolean skip) {
        float along = skip ? 1 - ease(2 * t) + ease(2 * t - 1) : 1 - ease(t / .27F) + ease((t - .71F) / .29F);
        float d = run(front, side, false) * along;
        float cx = side == front.getClockWise() ? d : side == front.getCounterClockWise() ? -d : 0;
        float cy = side.getStepY() * d;
        float cz = side == front ? -d : side == front.getOpposite() ? d : 0;
        float lid = skip ? 0 : opening ? ease((t - .55F) / .16F) : 1 - ease((t - .29F) / .15F);
        LiquidMesh.solid(eye, m, out, light, cx - 3.57F, cy + 6.04F, cz - 2.43F,
                cx + 3.57F, cy + 7.83F, cz + 2.43F, 0xFF142337, 0xFF253A51, 0xFF152332);
        for (int sign = -1; sign <= 1; sign += 2) {
            float x = cx + (1.71F + lid * 1.32F) * sign, w = 1.7F - .9F * lid;
            LiquidMesh.solid(eye, m, out, light, x - w, cy + 7.83F, cz - 2.34F,
                    x + w, cy + 8.37F, cz + 2.34F, 0xFF658197, 0xFF3B536B, 0xFF223344);
            LiquidMesh.solid(eye, m, out, light, x - .37F, cy + 7.1F, cz - 2.49F,
                    x + .37F, cy + 8.45F, cz + 2.5F, 0xFFFFD389, 0xFFC77442, 0xFF834128);
        }
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.visible) return;
        int light = state.lightCoords;
        float t = state.time;
        boolean opening = state.job == CaseRollerEntity.Job.OPEN;
        boolean skip = state.job == CaseRollerEntity.Job.RETURN;
        var lens = state.lamp;
        var eye = state.eye;
        var stopped = state.stopped;
        var front = state.front;
        var side = t < .5F || opening ? state.source : state.outlet;
        var motor = stopped == null ? lens : RunLight.IDLE.still();
        float yaw = 180 - state.front.toYRot();
        float slide = skip ? 0 : ease((t - .30F) / .18F) - ease((t - .55F) / .16F);
        float y = 9.94F - 1.25F * slide;
        float fill = state.progress * .4F;

        poses.pushPose();
        poses.translate(.5F, 0, .5F);
        poses.scale(.0625F, .0625F, .0625F);
        poses.pushPose();
        poses.rotateDegrees(Axis.YP, yaw);
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            LiquidMesh.solid(eye, m, out, light, -3.43F, y, -1.78F, 3.43F, 11.02F, 1.78F,
                    0xFF936447, 0xFF925437, 0xFF452D2F);
            LiquidMesh.solid(eye, m, out, light, -3.65F, y - .21F, -2, 3.65F, y + .38F, 2,
                    0xFFFFDE9E, 0xFFE69050, 0xFF82442E);
            LiquidMesh.solid(eye, m, out, light, -3.36F, 16, -.8F, 3.36F, 16.19F, .85F,
                    0xFF172434, 0xFF12303D, 0xFF121C27);
            if (fill > 0) LiquidMesh.solid(eye, m, out, motor.light(light), -3, 16.19F, -.46F,
                    -3 + fill, 16.38F, .49F, motor.top(), motor.side(), motor.shade());
            LiquidMesh.solid(eye, m, out, motor.light(light), 4.18F, 16, -.82F, 5.8F, 16.42F, .79F,
                    motor.top(), motor.side(), motor.shade());
            if (t < 1) cradle(m, out, eye, light, front, side, t, opening, skip);
            if (stopped == Direction.UP) {
                if (eye.y() > 16.04)
                    LiquidMesh.cap(m, out, lens.light(light), -2.55F, 16.04F, 1.04F, 2.55F, 1.85F, lens.top());
            } else if (stopped == Direction.DOWN) {
                if (eye.y() > 6.04) {
                    LiquidMesh.cap(m, out, lens.light(light), -2, 6.04F, -6.93F, 2, -6.07F, lens.top());
                    LiquidMesh.cap(m, out, lens.light(light), -2, 6.04F, 5.07F, 2, 5.93F, lens.top());
                }
            } else if (stopped != null && eye.y() > 8.03) {
                // Light just the two stops on the refused edge. Unloading
                // can stall on the loose-goods side, not the case return.
                int dx = stopped == front.getClockWise() ? 1 : stopped == front.getCounterClockWise() ? -1 : 0;
                int dz = stopped == front ? -1 : stopped == front.getOpposite() ? 1 : 0;
                for (int sign = -1; sign <= 1; sign += 2) {
                    float x = (dx + sign * dz) * 6.5F, z = (dz - sign * dx) * 6.5F;
                    LiquidMesh.cap(m, out, lens.light(light), x-.82F, 8.03F, z-.82F, x+.82F, z+.82F, lens.top());
                }
            }
        });
        poses.popPose();

        if (state.parcel != null && (opening ? t > .70F : t < .30F)) {
            float travel = opening ? ease((t - .70F) / .30F) : 1 - ease(t / .27F);
            float leg = travel * run(front, state.loose, true);
            poses.translate(state.loose.getStepX() * leg, state.loose.getStepY() * leg, state.loose.getStepZ() * leg);
            poses.translate(0, 8.28F + .86F * travel, 0);
            poses.rotateDegrees(Axis.YP, yaw);
            CarriedPart.hold(state.parcel, poses, collector, light, 3.55F, .75F, 0);
        }
        poses.popPose();
    }
}
