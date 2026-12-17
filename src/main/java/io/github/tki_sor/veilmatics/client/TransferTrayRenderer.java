package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.JigTableEntity;
import io.github.tki_sor.veilmatics.server.LocatorTableEntity;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.TransferTrayBlock;
import io.github.tki_sor.veilmatics.server.TransferTrayEntity;
import io.github.tki_sor.veilmatics.server.WorksCrateBlock;
import io.github.tki_sor.veilmatics.simulation.FittingMotion;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// A deck is quiet when empty. The material nameplate rides on a deeper stack as the real cell fills.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class TransferTrayRenderer implements BlockEntityRenderer<TransferTrayEntity, TransferTrayRenderer.State> {
    private final DeckIcons deck;

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.JIG_SHUTTLE.getId(),
                () -> (BlockEntityRendererProvider<TransferTrayEntity, State>) TransferTrayRenderer::new);
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.LOCATOR_SLIDE.getId(),
                () -> (BlockEntityRendererProvider<TransferTrayEntity, State>) TransferTrayRenderer::new);
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, ContentRegistry.TRAY_CELLS.getId(),
                () -> (BlockEntityRendererProvider<TransferTrayEntity, State>) TransferTrayRenderer::new);
    }

    private TransferTrayRenderer(BlockEntityRendererProvider.Context context) { deck = new DeckIcons(context.itemModelResolver()); }

    public static final class State extends BlockEntityRenderState {
        final ItemStackRenderState[] icons = new ItemStackRenderState[TransferTrayEntity.SLOTS];
        int heights, hints, issue, punchSlot;
        final long[] paths = new long[TransferTrayEntity.SLOTS];
        int carriers;
        float arrival;
        SolidView railEye;
        RunLight.Lens drive, outlet;
        long trayStrokes;
        float turn, carriage, quota, pickup;
        float dx, dy, dz, yaw;
        boolean near, jig, locating, docking, preview;
        SolidView eye = SolidView.RELATIVE;
        FittingMotion.Pose head;
        FittingMotion.Lip lip;
        ItemStackRenderState finished;
        float cargoAge, fleckAge, open, takeoff;
        boolean blocked, upright;
    }

    @Override public State createRenderState() { return new State(); }

    @Override public AABB getRenderBoundingBox(TransferTrayEntity tray) {
        var box = new AABB(tray.getBlockPos());
        if (!(tray instanceof LocatorTableEntity bed)) return box;
        return bed.getLevel() != null && bed.crossing(bed.getLevel().getGameTime())
                ? box.inflate(8, 9, 8) : box.expandTowards(0, .55, 0);
    }

    @Override public void extractRenderState(TransferTrayEntity tray, State state, float partial,
                                             Vec3 camera, ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(tray, state, partial, camera, overlay);
        var level = tray.getLevel();
        var pos = tray.getBlockPos();
        state.heights = state.hints = 0;
        state.trayStrokes = 0;
        state.pickup = -1;
        state.carriers = 0;
        state.arrival = 0;
        state.jig = state.locating = state.docking = false;
        state.lip = null;
        state.finished = null;
        state.open = state.takeoff = 0;
        state.blocked = false;
        if (level == null || pos.getY() > WorkshopCutaway.ceiling()) return;
        state.near = camera.distanceToSqr(pos.getX() + .5, pos.getY() + .25, pos.getZ() + .5) <= 22 * 22;
        var jig = tray instanceof JigTableEntity table ? table : null;
        var station = tray instanceof LocatorTableEntity body ? body : null;
        if (jig == null && station == null && !tray.occupied()) return;
        var normal = tray.getBlockState().getValue(TransferTrayBlock.FACE);
        state.turn = -normal.toYRot();
        var across = normal.getCounterClockWise();
        double relX = 16 * (camera.x - pos.getX() - .5);
        double relZ = 16 * (camera.z - pos.getZ() - .5);
        state.eye = new SolidView(relX * across.getStepX() + relZ * across.getStepZ(),
                16 * (camera.y - pos.getY()) - (jig != null ? 8 : station != null ? 6 : 0),
                relX * normal.getStepX() + relZ * normal.getStepZ());
        long now = level.getGameTime();
        if (station != null) {
            state.locating = true;
            state.issue = station.issue();
            state.carriage = station.closure(now, partial);
            long elapsed = now - station.pickedAt();
            if ((elapsed >= 0 && elapsed < JigTableEntity.STEP || station.crossing(now))
                    && pos.getY() < WorkshopCutaway.ceiling()) {
                var bridge = PowerCableBlock.loaded(level, pos.above());
                if (bridge != null && bridge.is(ContentRegistry.ASSEMBLY_GANTRY.get())) {
                    if (elapsed >= 0) state.pickup = elapsed + partial;
                    else {
                        state.arrival = -elapsed - partial;
                        state.railEye = new SolidView(relX, state.eye.y(), relZ);
                    }
                }
            }
            state.drive = switch (station.phase()) {
                case CLAMP, HOLD -> station.receivedJ(now) > 0 ? RunLight.WORK.still() : RunLight.IDLE.still();
                case SLIDE -> fresh(now - station.handedAt()) ? RunLight.WORK.still() : RunLight.IDLE.still();
                case POWER, PAUSE, APART, NO_DIE -> RunLight.OFF.still();
                case DONE, OUTLET, UNSAFE, BACKWARDS -> RunLight.FULL.still();
                case PARTS, EXTRA -> RunLight.IDLE.still();
            };
        }
        if (jig != null) {
            state.jig = true;
            state.issue = jig.issue();
            float age = now - jig.transferred() + partial;
            float stamped = now - jig.stamp() + partial;
            state.cargoAge = stamped;
            // The new set belongs to the finishing table from the instant of transfer.
            if (age >= 0 && age < 7) {
                var origin = jig.origin();
                var dock = FittingMotion.dock(age, origin.getStepY());
                state.docking = true;
                state.dx = 16 * along(origin, across) * dock.remaining();
                state.dy = dock.height();
                state.dz = 16 * along(origin, normal) * dock.remaining();
                state.yaw = Mth.wrapDegrees(-jig.heading().toYRot() - state.turn) * dock.remaining();
            }
            var exit = jig.outfeed();
            if (exit != null) {
                state.lip = FittingMotion.lip(along(exit, across), exit.getStepY(), along(exit, normal));
                state.blocked = jig.outletBlocked();
                float sent = now - jig.dispatchedAt() + partial;
                boolean leaving = fresh(sent);
                boolean loaded = jig.slide() > 0 && jig.product() != Items.AIR;
                state.outlet = state.blocked ? RunLight.BLOCKED.at(now, partial, pos)
                        : leaving ? RunLight.WORK.still() : loaded ? RunLight.FULL.still() : RunLight.OFF.still();
                if (leaving) state.open = FittingMotion.Lip.open(sent);
                if (state.near && jig.product() != Items.AIR && (loaded || leaving))
                    output(state, jig, level, exit, loaded, sent);
            }
            int stencil = 0;
            for (int slot = 0; slot < TransferTrayEntity.SLOTS; ++slot) {
                if (jig.print(slot) != Items.AIR) stencil |= 1 << slot;
            }
            state.punchSlot = 31 - Integer.numberOfLeadingZeros(stencil);
            state.head = FittingMotion.sample(stencil, jig.carriage(now, partial),
                    (float) jig.charge() / JigTableEntity.WORK_J, stamped / JigTableEntity.STEP, age / JigTableEntity.STEP);
            state.fleckAge = state.near && state.punchSlot >= 0 && stamped >= 0 && stamped < WorkDust.WINDOW
                    && WorkDust.enabled() ? stamped : -1;
            state.quota = jig.dialGoal() == 0 ? -1 : (float) jig.dialFilled() / jig.dialGoal();
            state.drive = switch (jig.phase()) {
                case WORK -> jig.receivedJ(now) > 0 || fresh(age) ? RunLight.WORK.still() : RunLight.IDLE.still();
                case SENT -> fresh(stamped) ? RunLight.WORK.still() : RunLight.IDLE.still();
                case FILLED, UNSAFE -> RunLight.FULL.still();
                case STOP, POWER, BLANK -> RunLight.OFF.still();
                case EXTRA, PARTS, BLOCKED, DEFERRED -> RunLight.IDLE.still();
            };
        }
        if (state.near && jig == null && station == null && tray.settling(now)) {
            state.trayStrokes = TraySprings.snapshot(tray, now, partial);
        }
        for (int i = 0; i < state.icons.length; i++) {
            var sample = tray.mark(i);
            int pile = tray.height(i);
            if (pile == 0 || sample == Items.AIR) {
                if (station != null && station.print(i) != Items.AIR || jig != null && jig.print(i) != Items.AIR)
                    state.hints |= 1 << i;
                continue;
            }
            if (state.near) state.icons[i] = deck.icon(sample, level);
            if (state.arrival > 0 && station != null && station.path(i) != 0) {
                state.carriers |= 1 << i;
                state.paths[i] = station.path(i);
            } else state.heights |= pile << (2 * i);
        }
    }

    /// The open receiver owns the leading piece. A second one may follow
    /// from the same stamping, never on top of it. Only a closed store
    /// needs us to finish drawing the delivery across the seam.
    private void output(State state, JigTableEntity jig, Level level, Direction exit, boolean loaded, float sent) {
        boolean newBatch = jig.dispatchedAt() == jig.stamp();
        if (loaded) {
            if (sent >= 0 && sent < 2.6F) return;
            if (newBatch) state.cargoAge -= 2.6F;
        } else {
            if (!FittingMotion.Lip.visible(sent, newBatch)) return;
            var target = jig.getBlockPos().relative(exit);
            if (!ChunkView.loaded(level, target) || !WorksCrateBlock.accepts(level.getBlockState(target))) return;
            state.takeoff = FittingMotion.Lip.intoStore(sent, newBatch);
        }
        state.finished = deck.icon(jig.product(), level);
        if (state.finished != null)
            state.upright = CarriedPart.upright(jig.product(), state.finished.getModelBoundingBox());
    }

    private static boolean fresh(float ticks) {
        return ticks >= 0 && ticks < JigTableEntity.STEP;
    }

    static int along(Direction direction, Direction axis) {
        return direction.getStepX() * axis.getStepX() + direction.getStepZ() * axis.getStepZ();
    }

    @Override public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        draw(state, poses, collector);
    }

    static void draw(State state, PoseStack poses, SubmitNodeCollector collector) {
        boolean tray = !state.locating && !state.jig;
        int heights = state.heights, light = state.lightCoords;
        if (tray && heights == 0) return;
        poses.pushPose();
        poses.translate(.5F, state.jig ? .5F : state.locating ? .375F : 0F, .5F);
        poses.scale(.0625F, .0625F, .0625F);
        if (state.carriers != 0) KitShuttle.draw(state, poses, collector);
        poses.rotateDegrees(Axis.YP, state.turn);
        var eye = state.eye;
        boolean near = state.near;
        if (state.docking) {
            poses.pushPose();
            poses.translate(state.dx, state.dy, state.dz);
            poses.rotateDegrees(Axis.YP, state.yaw);
        }
        if (tray) {
            TraySprings.draw(poses, collector, light, eye, heights, state.trayStrokes, near);
        } else if (heights != 0 || near && state.hints != 0) {
            int hints = state.hints, issue = state.issue;
            var deckEye = state.docking ? slidingEye(state) : eye;
            collector.submitCustomGeometry(poses, RenderTypes.entitySolid(PressBridge.ATLAS), (m, out) ->
                    PressBridge.pockets(m, out, light, deckEye, heights, hints, issue, near));
        }
        float contact = PressBridge.seat(1);
        float pickup = state.pickup;
        if (near) for (int i = 0; i < state.icons.length; i++) {
            int pile = (heights >> (2 * i)) & 3;
            if (pile == 0 || state.icons[i] == null) continue;
            poses.pushPose();
            float seat = tray ? TraySprings.seat(pile, state.trayStrokes, i) : PressBridge.seat(pile);
            if (pickup >= 0) seat += PressBridge.stockLift(pickup);
            poses.translate((i % 3 - 1) * 4F, seat, (i / 3 - 1) * 4F);
            float height = CarriedPart.bed(state.icons[i], poses, collector, light,
                    tray ? 3.28F : 3.14F, tray ? 1.44F : 1.12F, false);
            if (state.jig && !state.docking && i == state.punchSlot) contact = seat + height;
            poses.popPose();
        }
        if (state.docking) poses.popPose();
        var drive = state.drive;
        if (state.locating) {
            float gap = 7.18F - .64F * state.carriage;
            collector.submitCustomGeometry(poses, RenderTypes.entitySolid(PressBridge.ATLAS), (m, out) -> {
                PressBridge.jaws(m, out, light, eye, gap, near, drive);
                if (pickup >= 0 && heights != 0)
                    PressBridge.comb(m, out, light, eye, pickup, heights, near);
            });
        } else if (state.jig) {
            var head = state.head;
            var lip = state.lip;
            var outlet = state.outlet;
            boolean blocked = state.blocked;
            float open = state.open;
            int slot = state.punchSlot;
            float surface = contact, quota = state.quota, fleck = state.fleckAge;
            collector.submitCustomGeometry(poses, RenderTypes.entitySolid(PressBridge.ATLAS), (m, out) -> {
                PressBridge.gantry(m, out, light, eye, head, near, drive, surface);
                if (lip != null) PressBridge.lip(m, out, light, eye, lip, near, blocked, open, outlet);
                if (quota >= 0) PressBridge.quota(m, out, light, eye, quota);
                if (fleck >= 0) WorkDust.CRIMP.drawPixels(m, out, light, (slot % 3 - 1) * 4, surface + .12F,
                        (slot / 3 - 1) * 4, slot >= 6 ? Direction.NORTH : Direction.SOUTH, fleck);
            });
            // A refused preflight raises the latch but does not manufacture a piece.
            if (lip != null && state.finished != null && (slot != 4 || state.cargoAge >= 1.7F)) {
                poses.pushPose();
                float age = state.cargoAge, reach = state.takeoff;
                poses.translate(lip.cargoX(age) + lip.dx() * reach, lip.cargoY(age) + lip.dy() * reach,
                        lip.cargoZ(age) + lip.dz() * reach);
                CarriedPart.bed(state.finished, poses, collector, light, FittingMotion.Lip.WIDTH,
                        lip.dy() > 0 ? .36F : FittingMotion.Lip.HEIGHT, state.upright);
                poses.popPose();
            }
        }
        poses.popPose();
    }

    private static SolidView slidingEye(State state) {
        double x = state.eye.x() - state.dx, z = state.eye.z() - state.dz;
        double r = Math.toRadians(state.yaw), cos = Math.cos(r), sin = Math.sin(r);
        return new SolidView(x * cos - z * sin, state.eye.y() - state.dy, z * cos + x * sin);
    }
}
