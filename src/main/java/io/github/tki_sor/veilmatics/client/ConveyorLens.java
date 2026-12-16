package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ConveyorRoute;
import io.github.tki_sor.veilmatics.server.LotGateBlock;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.server.PairingDrumBlock;
import io.github.tki_sor.veilmatics.server.PickerArmEntity;
import io.github.tki_sor.veilmatics.server.RollStandBlock;
import io.github.tki_sor.veilmatics.server.SpurArmBlock;
import io.github.tki_sor.veilmatics.server.SpurArmEntity;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.TransportBlockEntity;
import io.github.tki_sor.veilmatics.simulation.ConveyorMotion;
import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHudEvent;
import org.jspecify.annotations.Nullable;

/// Hand lens for a single selected logistics line. Connections come from public block
/// geometry and already acknowledged ports; the tracking client has all timings it needs.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class ConveyorLens {
    private static final double STRIDE = .44;
    private static final int VIOLET = 0xFFC7B2FF;
    private static final int LOADED = 0xFFFFF1D7;
    private static final int STOP = 0xFFFF896A;
    private static final int SHELL = 0xEB211B32;
    private static final int[] delayed = new int[MachinePorts.Role.values().length];
    private static final boolean[] visible = new boolean[ConveyorRoute.LIMIT];
    private static final boolean[] waiting = new boolean[ConveyorRoute.LIMIT];
    private static long contactTick;
    private static List<ConveyorRoute.Step> route = List.of();
    private static WeakReference<ClientLevel> owner = new WeakReference<>(null);
    private static @Nullable BlockPos anchor;
    private static @Nullable MachinePorts wiring;
    private static long scanned;
    private static int ceiling;
    private static Vec3 eye = Vec3.ZERO;

    private ConveyorLens() {}

    /// The HUD event can stop before the next survey (F1, inventory, logout).
    /// A short interruption must not revive the previous branch for up to four ticks.
    static void release() {
        if (anchor == null) return;
        owner.clear();
        anchor = null;
        wiring = null;
        route = List.of();
        eye = Vec3.ZERO;
    }

    @SubscribeEvent
    public static void draw(RenderHudEvent.Post event) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || mc.player == null || !mc.player.isHolding(ContentRegistry.POWER_PROBE.get())) return;
        var g = event.getGuiGraphics();
        var view = PlantProjection.current(g);
        if (view == null) return;
        var chosen = PowerLineOverlay.target(mc);
        if (chosen == null || chosen.getY() > WorkshopCutaway.ceiling() || !ChunkView.loaded(level, chosen)) {
            release();
            return;
        }
        var selected = level.getBlockState(chosen);
        boolean physical = selected.getBlock() instanceof TransportBlock || ConveyorRoute.dock(selected)
                || ConveyorRoute.overhead(selected) || selected.is(ContentRegistry.DEMAND_FEEDER.get());
        var ports = physical ? null : FactoryPorts.wiring(chosen);
        if (!physical && ports == null) {
            release();
            return;
        }
        long now = level.getGameTime();
        boolean refresh = owner.get() != level || !chosen.equals(anchor) || !Objects.equals(wiring, ports)
                || now - scanned >= 4 || now < scanned;
        if (refresh) {
            if (owner.get() != level) owner = new WeakReference<>(level);
            scanned = now;
            anchor = chosen.immutable();
            wiring = ports;
            route = ConveyorRoute.survey(level, chosen, ports);
        }
        if (route.isEmpty()) return;
        if (refresh || eye.distanceToSqr(view.eye()) > .09 || ceiling != WorkshopCutaway.ceiling()) {
            eye = view.eye();
            ceiling = WorkshopCutaway.ceiling();
            for (int i = 0; i < route.size(); ++i) {
                var pos = route.get(i).pos();
                visible[i] = pos.getY() <= ceiling && PowerLineOverlay.sight(level, eye, pos);
            }
        }
        boolean sample = refresh || now != contactTick;
        contactTick = now;
        if (sample) Arrays.fill(waiting, false);
        int queued = 0, carried = 0, farthest = Integer.MIN_VALUE;
        Arrays.fill(delayed, 0);
        MachinePorts.Role stoppedLane = null;
        PlantProjection.Point marker = null, firstWait = null;
        BlockPos selectedBed = null, heldBed = null;
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        for (int i = 0; i < route.size(); ++i) {
            if (!visible[i]) continue;
            var step = route.get(i);
            var pos = step.pos();
            if (!ChunkView.loaded(level, pos)) continue;
            double x = pos.getX() + .5, z = pos.getZ() + .5;
            int rise = switch (step.rise()) { case UP -> 1; case DOWN -> -1; default -> 0; };
            double y = pos.getY() + (rise == 0 ? .63 : 1.13);
            var dot = view.project(x, y, z);
            if (dot == null) continue;
            var state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof TransportBlock) || TransportBlock.output(state) != step.exit()) continue;
            boolean loaded = state.getValue(TransportBlock.OCCUPIED);
            boolean wait = false;
            Direction entry = Direction.UP;
            float progress = .5F;
            if (loaded && level.getBlockEntity(pos) instanceof TransportBlockEntity node) {
                entry = node.entrySide();
                int travel = node.travelTicks();
                if (sample) waiting[i] = retained(level, step, node, now);
                wait = waiting[i] && node.waitingForOutput(now);
                progress = Math.clamp((now - node.receivedAt() + partial) / travel, 0F, 1F);
            }
            if (step.distance() == 0) {
                marker = dot;
                if (step.head() != null) selectedBed = pos;
            }
            if (loaded) ++carried;
            if (wait) {
                if (step.head() != null && step.head().getBlock() instanceof SpurArmBlock
                        && level.getBlockEntity(pos.above()) instanceof SpurArmEntity arm
                        && arm.heldLine(now) != null && arm.sideStopped() != arm.mainStopped()) {
                    var end = arm.sideStopped() ? step.head().getValue(SpurArmBlock.FACING) : step.exit();
                    var lip = view.project(x + .33 * end.getStepX(), y, z + .33 * end.getStepZ());
                    if (lip != null) dot = lip;
                }
                ++queued;
                if (step.lane() != null) ++delayed[step.lane().ordinal()];
                if (step.distance() > farthest) {
                    stoppedLane = step.lane();
                    firstWait = dot;
                    heldBed = step.head() != null ? pos : null;
                    farthest = step.distance();
                }
                tile(g, dot.x(), dot.y(), 1, SHELL);
                tile(g, dot.x(), dot.y(), 0, STOP);
            } else if (step.splitter() || step.head() != null) {
                /// A head keeps its parcel at centre until a real hand-off.
                tile(g, dot.x(), dot.y(), 2, SHELL);
                tile(g, dot.x(), dot.y(), 1, loaded ? LOADED : VIOLET);
            } else {
                var out = step.exit();
                double dx = out.getStepX(), dz = out.getStepZ();
                if (entry.getAxis().isHorizontal() && out.getAxis().isHorizontal() && entry.getAxis() != out.getAxis()) {
                    // The arrow rides a short piece of the receiving curve. Its
                    // tangent identifies which inlet actually won a merge.
                    float t = ConveyorMotion.turn(progress);
                    float a = ConveyorMotion.cornerOffset(t), b = ConveyorMotion.cornerOffset(1 - t);
                    x += STRIDE * (entry.getStepX() * a + dx * b);
                    z += STRIDE * (entry.getStepZ() * a + dz * b);
                    dx = dx * (1 - 2 * a) - entry.getStepX() * (1 - 2 * b);
                    dz = dz * (1 - 2 * a) - entry.getStepZ() * (1 - 2 * b);
                    dot = view.project(x, y, z);
                    if (dot == null) continue;
                    progress = .5F;
                }
                var ahead = view.project(x + dx * STRIDE, y + (rise + out.getStepY()) * STRIDE, z + dz * STRIDE);
                if (ahead != null) vane(g, dot, ahead, progress, loaded);
            }
        }
        if (selectedBed != null) expose(view, selectedBed);
        if (heldBed != null && !heldBed.equals(selectedBed)) expose(view, heldBed);
        if (firstWait != null) {
            stop(g, firstWait);
            Component reason;
            if (stoppedLane == null || ports == null) {
                reason = Component.translatable("meter.veilmatics.belt_wait", queued);
            } else {
                // Shared inputs can carry more than one recipe ingredient; reporting
                // the first matching item type would turn a guess into a diagnosis.
                Component name = switch (stoppedLane) {
                    case FEED, REAGENT -> Component.translatable("meter.veilmatics.belt_inlet");
                    default -> MachineRoleLabels.name(ports.type(), stoppedLane);
                };
                reason = Component.translatable("meter.veilmatics.belt_port_wait",
                        name, delayed[stoppedLane.ordinal()]);
            }
            FactoryLabels.submit(g, firstWait.x(), firstWait.y(), STOP, reason, 27);
        }
        if (marker != null && !BeltDial.submit(g, chosen, marker, VIOLET) && firstWait == null) {
            FactoryLabels.submit(g, marker.x(), marker.y(), VIOLET,
                    Component.translatable("meter.veilmatics.belt_load", carried), 20);
        }
    }

    private static void expose(PlantProjection view, BlockPos bed) {
        FactoryLabels.expose(view.footprint(bed, bed.getY() < ceiling ? bed.above() : bed));
    }

    /// A stopped carrier need not be a missed delivery. Let a pickup finish
    /// its round trip and a billet clear the mill before marking an outlet.
    static boolean retained(ClientLevel level, ConveyorRoute.Step step, TransportBlockEntity node, long now) {
        int travel = node.travelTicks();
        if (!node.waitingForOutput(now - Math.max(TransportBlock.INTERVAL, travel))) return false;
        var pos = step.pos();
        var block = node.getBlockState().getBlock();
        if (block instanceof TransportBlock.Lift) return node.liftBlocked();
        if (step.head() != null && step.head().getBlock() instanceof RollStandBlock)
            return level.getBlockEntity(pos.above()) instanceof RollStandBlock.Spindle spindle
                    && spindle.throat(now) == RollStandBlock.Spindle.Throat.HELD;
        if (step.splitter()) return ChunkView.loaded(level, pos, 2);
        var end = pos.relative(step.exit());
        if (!ChunkView.loaded(level, end)) return false;
        if (block instanceof LotGateBlock) return node.ticket().open();
        if (block instanceof PairingDrumBlock || step.exit() == Direction.DOWN)
            return ChunkView.loaded(level, pos, step.exit() == Direction.DOWN ? 2 : 1) && !level.hasNeighborSignal(pos);
        if (block instanceof TransportBlock.Belt && step.rise() != TransportBlock.Slope.UP
                && level.getBlockEntity(end) instanceof PickerArmEntity arm)
            return BeltContact.pickup(arm, now - node.receivedAt() - travel) == RunLight.BLOCKED;
        return true;
    }

    private static void stop(GuiGraphicsExtractor g, PlantProjection.Point p) {
        int x = p.x(), y = p.y();
        FactoryLabels.trace(g, x - 4, y - 3, x + 5, y + 4, SHELL);
        FactoryLabels.trace(g, x - 3, y - 2, x - 1, y + 3, STOP);
        FactoryLabels.trace(g, x + 1, y - 2, x + 3, y + 3, STOP);
    }

    private static void vane(GuiGraphicsExtractor g, PlantProjection.Point p, PlantProjection.Point q,
                             float progress, boolean loaded) {
        int dx = q.x() - p.x(), dy = q.y() - p.y();
        int span = Math.max(Math.abs(dx), Math.abs(dy));
        if (span < 2) return;
        int vx = Math.round(1.35F * dx / span), vy = Math.round(1.35F * dy / span);
        int x = p.x() + Math.round((progress - .5F) * dx);
        int y = p.y() + Math.round((progress - .5F) * dy);
        int ink = loaded ? LOADED : VIOLET;
        tile(g, x, y, loaded ? 2 : 1, SHELL);
        tile(g, x, y, loaded ? 1 : 0, ink);
        for (int side = -1; side <= 1; side += 2) {
            int a = x - vx + vy * side, b = y - vy - vx * side;
            tile(g, a, b, 0, ink);
            if (span >= 6) tile(g, a * 2 - x, b * 2 - y, 0, VIOLET);
        }
    }

    private static void tile(GuiGraphicsExtractor g, int x, int y, int r, int color) {
        FactoryLabels.trace(g, x - r, y - r, x + r + 1, y + r + 1, color);
    }
}
