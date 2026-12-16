package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.BandingBlock;
import io.github.tki_sor.veilmatics.server.BandingEntity;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import io.github.tki_sor.veilmatics.simulation.BandingCycle;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/// The jaw travels only after a paid stroke. The arm can remain shut for
/// a disconnected second stroke: no client clock drives the machine itself.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class BandingRenderer implements BlockEntityRenderer<BandingEntity, BandingRenderer.State> {
    static final float DECK = 5.59F;
    private static final float SAFE = 9.64F, CONTACT = .6F;
    private final DeckIcons icons;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.BANDING_DRIVE.getId(),
                () -> (BlockEntityRendererProvider<BandingEntity, State>) BandingRenderer::new);
    }

    private BandingRenderer(BlockEntityRendererProvider.Context context) { icons = new DeckIcons(context.itemModelResolver()); }

    public static final class State extends BlockEntityRenderState {
        @Nullable ItemStackRenderState pile, label;
        Direction facing;
        RunLight.Lens motor, outlet;
        SolidView eye = SolidView.RELATIVE;
        float close, squeeze, position, fill, crimp;
        boolean detail, visible, wrapped, upright, blocked;
    }

    @Override public State createRenderState() { return new State(); }

    private static float ease(float t) {
        t = Math.clamp(t, 0F, 1F);
        return t * t * (3 - 2 * t);
    }

    static float span(boolean wrapped) { return wrapped ? 5.68F : 5.4F; }
    static float height(boolean wrapped) { return wrapped ? 3.46F : 1.1F; }

    /// A late pickup starts at the stop, not back under the clamp.
    static float seat(BandingEntity machine) {
        return machine.lastStroke() < 0 ? 3.25F : stop((machine.handedAt() - machine.lastStroke()) / (float) BandingCycle.TICKS);
    }

    private static float stop(float age) { return 8 - 4.75F * ease(age); }

    @Override public void extractRenderState(BandingEntity machine, State state, float partial,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(machine, state, partial, camera, overlay);
        var level = machine.getLevel();
        var pos = machine.getBlockPos();
        state.visible = level != null && pos.getY() <= WorkshopCutaway.ceiling();
        if (!state.visible) return;
        state.facing = machine.getBlockState().getValue(BandingBlock.FACING);
        state.eye = SolidView.facing(camera.x() - pos.getX() - .5, camera.y() - pos.getY() - .5,
                camera.z() - pos.getZ() - .5, state.facing.getStepX(), state.facing.getStepZ());
        double distance = camera.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5);
        state.detail = distance < 22 * 22;
        long now = level.getGameTime();
        MotorWorks.water(machine, machine.waterSide(), machine.lastStroke(), BandingCycle.TICKS, camera);
        float ticks = machine.lastStroke() == Long.MIN_VALUE ? BandingCycle.TICKS : now - machine.lastStroke() + partial;
        float age = Math.clamp(ticks / BandingCycle.TICKS, 0F, 1F);
        // Seat, crimp, and leave just enough space for the official item
        // swap. Without the next payment the stop holds, never cycles.
        state.close = machine.clamped() ? ease((age - .12F) / (CONTACT - .12F)) : 1 - ease(age / .74F);
        state.squeeze = machine.clamped() ? state.close * (1 - ease((age - .74F) / .26F)) : 0;
        float outgoing = (now - machine.handedAt() + partial) / BandingCycle.TICKS;
        boolean departing = outgoing >= 0 && outgoing < 1 && machine.departure().pallet() != Items.AIR;
        var bed = departing ? machine.departure() : machine.displayed();
        state.wrapped = bed.wrapped();
        if (departing) {
            float origin = seat(machine);
            state.position = origin - (origin + 2.9F) * ease((outgoing - .10F) / .90F);
        } else state.position = machine.result() ? stop(age) : machine.clamped() ? 8 + 2 * (1 - ease(age / .40F)) : 10;
        state.fill = departing ? 0 : state.wrapped || machine.result() ? 1
                : Math.min(1, (float) machine.quantity() / machine.lot());
        float crimp = ticks - CONTACT * BandingCycle.TICKS;
        state.crimp = machine.clamped() && distance < 13 * 13 && crimp >= 0
                && crimp < WorkDust.WINDOW && WorkDust.enabled() ? crimp : -1;
        var mode = switch (machine.signal()) {
            case PAUSED, UNPOWERED -> RunLight.OFF;
            default -> ticks >= 0 && age < 1 ? RunLight.WORK : RunLight.IDLE;
        };
        state.motor = mode.still();
        state.blocked = machine.signal() == BandingEntity.State.BLOCKED;
        state.outlet = switch (machine.signal()) {
            case BLOCKED -> RunLight.BLOCKED.at(now, partial, pos);
            case READY -> RunLight.FULL.still();
            default -> state.motor;
        };
        Item material = bed.material();
        state.pile = bed.pallet() == Items.AIR ? null : icons.bed(bed, level);
        state.upright = state.pile != null && CarriedPart.upright(bed.pallet(), state.pile.getModelBoundingBox());
        Item sample = material == Items.AIR ? machine.sample() : material;
        state.label = sample != Items.AIR && state.detail ? icons.icon(sample, level) : null;
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.visible) return;
        poses.pushPose();
        poses.translate(.5F, 0, .5F);
        poses.rotateDegrees(Axis.YP, 180 - state.facing.toYRot());
        float crimp = state.crimp;
        poses.scale(.0625F, .0625F, .0625F);
        poses.translate(-8, 0, -8);
        int light = state.lightCoords;
        float surface = SAFE - .43F;
        if (state.pile != null) {
            poses.pushPose();
            poses.translate(8, DECK, state.position);
            poses.rotateDegrees(Axis.YP, 180);
            surface = DECK + CarriedPart.bed(state.pile, poses, collector, light, span(state.wrapped),
                    height(state.wrapped), state.upright);
            poses.popPose();
        }
        float y = 11.6F - state.close * (11.6F - SAFE) - state.squeeze * (SAFE - .43F - surface);
        float contact = surface + .09F;
        float filled = state.fill;
        var lamp = state.motor;
        var tray = state.outlet;
        var eye = state.eye;
        boolean close = state.detail, blocked = state.blocked;
        collector.submitCustomGeometry(poses, RenderTypes.entitySolid(LiquidMesh.SPRITE), (m, out) -> {
            LiquidMesh.solid(eye, m, out, light, 6.78F, y + .7F, 7.24F, 9.22F, 12.72F, 8.76F,
                    0xFFE1EDF5, 0xFF899EAA, 0xFF3F4C55);
            LiquidMesh.solid(eye, m, out, light, 3.77F, y, 6.35F, 12.23F, y + .88F, 9.65F,
                    0xFFFCC179, 0xFFCA743F, 0xFF5D3228);
            LiquidMesh.solid(eye, m, out, light, 3.9F, y - .4F, 6.88F, 12.1F, y, 9.12F,
                    0xFF536176, 0xFF314654, 0xFF111922);
            LiquidMesh.solid(eye, m, out, lamp.light(light), 6.32F, 14.76F, 5.22F, 9.68F, 15.85F, 10.78F,
                    lamp.top(), lamp.side(), lamp.shade());
            if (eye.y() > 16.02F) {
                var crown = blocked ? tray : lamp;
                LiquidMesh.cap(m, out, crown.light(light), 6.97F, 16.02F, 7.15F, 8.72F, 8.84F, crown.top());
            }
            if (crimp >= 0)
                WorkDust.CRIMP.drawPixels(m, out, light, 5.92F, contact, 6.76F, Direction.NORTH, crimp);
            if (filled > 0) {
                // The receiving crate can cover the entire front face. Raise
                // the two rail catches only after an actual refusal.
                for (int x = 2; x <= 14; x += 12) {
                    if (blocked)
                        LiquidMesh.solid(eye, m, out, tray.light(light), x - .64F, 5.94F, .6F,
                                x + .64F, 6.89F, 3.62F, tray.top(), tray.side(), tray.shade());
                    else if (eye.y() > 5.98)
                        LiquidMesh.cap(m, out, tray.light(light), x - .6F, 5.98F, 3.62F - 3.02F * filled,
                                x + .6F, 3.62F, tray.top());
                }
                if (close) LiquidMesh.solid(eye, m, out, tray.light(light), 3.2F, 1.3F, -.04F,
                        3.2F + 9.6F * filled, 1.91F, .12F, tray.top(), tray.side(), tray.shade());
            }
        });
        if (state.label != null) {
            poses.pushPose();
            poses.translate(1.8F, 10.2F, 3.68F);
            poses.rotateDegrees(Axis.YP, 180);
            poses.scale(2.55F, 2.55F, .23F);
            state.label.submit(poses, collector, light, OverlayTexture.NO_OVERLAY, 0);
            poses.popPose();
        }
        poses.popPose();
    }
}
