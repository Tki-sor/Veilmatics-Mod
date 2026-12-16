package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.FluidPipeBlock;
import io.github.tki_sor.veilmatics.server.PenstockBlock;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.WeirBlock;
import io.github.tki_sor.veilmatics.server.HeadRunnerBlock;
import io.github.tki_sor.veilmatics.server.SaddlePipeBlock;
import io.github.tki_sor.veilmatics.server.ShuttleValveBlock;
import io.github.tki_sor.veilmatics.server.ProcessBuffer;
import io.github.tki_sor.veilmatics.server.IntakeCheck;
import io.github.tki_sor.veilmatics.server.MachinePorts.Role;
import io.github.tki_sor.veilmatics.server.RiverPumpBlock;
import io.github.tki_sor.veilmatics.server.RelayPumpBlock;
import io.github.tki_sor.veilmatics.server.WaterSweep;
import io.github.tki_sor.veilmatics.simulation.CircuitTrace;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.FlowReadings;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import io.github.tki_sor.veilmatics.simulation.ProcessWater;
import io.github.tki_sor.veilmatics.simulation.TransferPath;
import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.PipeBlock;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHudEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

/// A held probe reveals deliveries that actually crossed the glass. The dim ticks are a history;
/// the bright meniscus crosses a segment exactly once per received delivery, never while idle.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class WaterLineOverlay {
    private static final int WATER = ProcessArt.WATER;
    private static final int HOT = WorkshopTrim.COPPER, DELIVERED = 0xFF7FD7BD;
    private static final Direction[] SIDES = Direction.values();
    private static final LinkedHashMap<Joint, Reading> history = new LinkedHashMap<>(64, .75f, true);
    private static final Reading[] visible = new Reading[CircuitTrace.LIMIT];
    private static final TransferPath path = new TransferPath();
    private static final FlowReadings.Coverage coverage = new FlowReadings.Coverage();
    private static final FlowReadings.Section waterMeter = new FlowReadings.Section();
    private static final FlowReadings.Section hotMeter = new FlowReadings.Section();
    // A saddle is two cross-sections, including when both carry the same liquid.
    private static final FlowReadings.Section lowWater = new FlowReadings.Section();
    private static final FlowReadings.Section lowHot = new FlowReadings.Section();
    private static final String NOMINAL = EngineeringUnits.flow(ProcessWater.PUMP_MB * 20.0 / ProcessWater.PUMP_TICKS);
    private static WeakReference<ClientLevel> seen = new WeakReference<>(null);
    private static long since, slot;
    private static final ProbeProjection nodes = new ProbeProjection(.64, PowerLineOverlay::sight);
    private static int count;
    private static boolean dirty;
    private static @Nullable TankDial lastTank;
    private WaterLineOverlay() {}

    private record Joint(BlockPos from, int face, boolean hot) {
        boolean local() { return face >= SIDES.length; }
    }

    private static final class Reading {
        final Joint joint;
        final BlockPos to;
        final FlowReadings.Window window = new FlowReadings.Window();
        int route;
        boolean detached;
        long at;
        Reading(Joint joint) {
            this.joint = joint;
            to = joint.local() ? joint.from : joint.from.relative(SIDES[joint.face]);
        }

        int route(ClientLevel level) {
            if (detached || joint.local()) return -1;
            var side = SIDES[joint.face];
            int start = socket(level, joint.from, side);
            if (start == 0) return -1;
            int end = socket(level, to, side.getOpposite());
            if (end == 0) return -1;
            long a = joint.from.asLong(), b = to.asLong();
            if (start < 0) a = CircuitTrace.lowerLane(a);
            if (end < 0) b = CircuitTrace.lowerLane(b);
            return path.spans(a,b) ? -1 : path.add(a,b);
        }
    }

    /// 0 = detached; -1 is a second HUD vertex at the same physical location.
    private static int socket(ClientLevel level, BlockPos pos, Direction face) {
        var state = PowerCableBlock.loaded(level, pos);
        if (state == null) return 0;
        if (state.getBlock() instanceof SaddlePipeBlock) {
            if (!FluidPipeBlock.coupled(state, face)) return 0;
            return SaddlePipeBlock.passage(face) == SaddlePipeBlock.upper(state) ? 1 : -1;
        }
        if (state.getBlock() instanceof PenstockBlock && PenstockBlock.closed(state)) return 0;
        if (state.getBlock() instanceof FluidPipeBlock || state.getBlock() instanceof PenstockBlock)
            return state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(face)) ? 1 : 0;
        if (state.getBlock() instanceof ShuttleValveBlock) return ShuttleValveBlock.passes(state, face) ? 1 : 0;
        return state.getBlock() instanceof ProcessBuffer.Host || state.getBlock() instanceof RiverPumpBlock
                || state.getBlock() instanceof HeadRunnerBlock || state.getBlock() instanceof WeirBlock
                || state.getBlock() instanceof RelayPumpBlock ? 1 : 0;
    }

    private static @Nullable BlockPos inspected;
    private static IntakeCheck.@Nullable Break interruption;
    private static long inspectedAt;

    private static void clear(ClientLevel level) {
        inspected = null;
        lastTank = null;
        lastCrossing = null;
        interruption = null;
        history.clear();
        coverage.clear();
        for (int i = 0; i < count; i++) visible[i] = null;
        count = 0;
        path.clear();
        seen = new WeakReference<>(level);
        since = level == null ? 0 : level.getGameTime();
        slot = -1;
        nodes.invalidate();
    }

    @SubscribeEvent public static void register(RegisterClientPayloadHandlersEvent event) {
        event.register(WaterSweep.TYPE, (sweep, context) -> {
            if (!(context.player().level() instanceof ClientLevel level)
                    || !context.player().isHolding(ContentRegistry.POWER_PROBE.get())) return;
            if (seen.get() != level) clear(level);
            long now = level.getGameTime();
            if (sweep.tick() < now - ProcessWater.PUMP_TICKS || sweep.tick() > now + ProcessWater.PUMP_TICKS) return;
            var origin = sweep.centre();
            long interval = sweep.tick() / PowerWindow.TICKS;
            if (!coverage.receipt(interval, origin.getX(), origin.getY(), origin.getZ(), sweep.tracked())) return;
            for (long sample : sweep.samples()) {
                int address = FlowReadings.route(sample);
                BlockPos start = sweep.centre().offset(CircuitTrace.dx(address), CircuitTrace.dy(address),
                        CircuitTrace.dz(address));
                var joint = new Joint(start, CircuitTrace.direction(address), FlowReadings.hot(address));
                var reading = history.computeIfAbsent(joint, Reading::new);
                if (history.size() > CircuitTrace.LIMIT) {
                    var dropped = history.pollFirstEntry();
                    if (dropped != null) {
                        var point = dropped.getKey().from;
                        coverage.lost(dropped.getValue().window, point.getX(), point.getZ());
                    }
                }
                reading.window.record(interval, FlowReadings.amount(sample));
                reading.at = now;
                reading.detached = joint.local();
            }
            dirty = true;
        });
    }

    private static void rebuild(ClientLevel level, long current) {
        int old = count;
        count = 0;
        path.clear();
        // Most recently delivered first. Preserve the opposite stroke in the
        // four-second meter, but never leave two moving heads on a single join.
        for (var it = history.reversed().values().iterator(); it.hasNext();) {
            var reading = it.next();
            if (reading.window.read(current) == 0) {
                it.remove();
                continue;
            }
            // A dismantled edge still delivered liquid in this window. Keep that
            // amount at its terminals, but never draw the line through a missing pipe.
            reading.route = reading.route(level);
            if (reading.route < 0) reading.detached = true;
            visible[count++] = reading;
        }
        for (int i = count; i < old; i++) visible[i] = null;
        dirty = false;
        slot = current;
        nodes.invalidate();
    }

    /// Recheck a visible joint next frame, rather than keeping a dotted span
    /// across a cut until the next network sample. Do not forget delivered mB.
    public static void topologyChanged(ClientLevel level, BlockPos pos) {
        if (level != seen.get()) return;
        inspected = null;
        if (!dirty && count != 0 && (path.vertex(pos.asLong()) >= 0
                || path.vertex(CircuitTrace.lowerLane(pos.asLong())) >= 0)) dirty = true;
    }

    static void streamed(ClientLevel level, boolean leaving) {
        if (level != seen.get()) return;
        inspected = null;
        if (leaving && count != 0) dirty = true;
    }

    /// F1 suppresses HUD events. Clear the probe immediately on release even while filming.
    @SubscribeEvent public static void detach(ClientTickEvent.Post event) {
        if (seen.get() == null && history.isEmpty()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || seen.get() != mc.level || mc.player == null
                || !mc.player.isHolding(ContentRegistry.POWER_PROBE.get())) clear(null);
    }

    @SubscribeEvent public static void draw(RenderHudEvent.Post event) {
        var mc = Minecraft.getInstance();
        var world = mc.level;
        if (world == null || mc.player == null || !mc.player.isHolding(ContentRegistry.POWER_PROBE.get())) {
            if (seen.get() != null || !history.isEmpty()) clear(null);
            return;
        }
        if (seen.get() != world || world.getGameTime() < since) clear(world);
        var g = event.getGuiGraphics();
        var view = PlantProjection.current(g);
        if (view == null) return;
        long now = world.getGameTime();
        long current = coverage.slot(now / PowerWindow.TICKS);
        if (dirty || slot != current) rebuild(world, current);
        var target = PowerLineOverlay.target(mc);
        var state = target == null ? null : PowerCableBlock.loaded(world, target);
        int over = state != null && state.getBlock() instanceof SaddlePipeBlock ? SaddlePipeBlock.upper(state) : 0;
        boolean focused = target != null && (over == 0 ? path.select(target.asLong())
                : path.selectBoth(target.asLong(), CircuitTrace.lowerLane(target.asLong())));
        int height = WorkshopCutaway.ceiling();
        nodes.begin(view, height, now, path.vertices());
        boolean far = CameraController.distance() > 21;
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        waterMeter.begin(current);
        hotMeter.begin(current);
        if (over != 0) {
            lowWater.begin(current);
            lowHot.begin(current);
        }
        for (int i = 0; i < count; i++) {
            var edge = visible[i];
            var joint = edge.joint;
            // Count committed flow before view clipping: a buried supply or an off-screen
            // neighbour still delivered to the selected machine. Only their lines are hidden.
            if (target != null) {
                boolean exits = joint.from.equals(target);
                if (exits || edge.to.equals(target)) {
                    boolean lower = over != 0 && (over & (1 << joint.face)) == 0;
                    var meter = lower ? (joint.hot ? lowHot : lowWater) : (joint.hot ? hotMeter : waterMeter);
                    meter.include(edge.window, !exits || joint.face == FlowReadings.TAP_IN);
                }
            }
            if (edge.route < 0 || Math.max(joint.from.getY(), edge.to.getY()) > height) continue;
            int step = focused ? path.step(edge.route) : 0;
            if (focused && step == 0) continue;
            int source = path.source(edge.route), sink = path.sink(edge.route);
            var a = nodes.screen(view, source, joint.from);
            var b = nodes.screen(view, sink, edge.to);
            if (a == null || b == null || !nodes.visible(world, source, joint.from)
                    || !nodes.visible(world, sink, edge.to)) continue;
            float elapsed = (now - edge.at + partial) / PowerWindow.TICKS;
            mark(g, a, b, step, elapsed, joint.hot, far);
        }
        if (target == null || target.getY() > height || state == null) return;
        int vertex = path.vertex(target.asLong());
        if (over != 0 && vertex < 0) vertex = path.vertex(CircuitTrace.lowerLane(target.asLong()));
        var point = vertex < 0 ? project(view, target) : nodes.screen(view, vertex, target);
        if (point == null) return;
        boolean inSight = vertex < 0 ? PowerLineOverlay.sight(world, view.eye(), target)
                : nodes.visible(world, vertex, target);
        if (!inSight) return;
        boolean full = coverage.complete(current, target.getX(), target.getY(), target.getZ());
        int water = waterMeter.volume();
        int lava = hotMeter.volume();
        if (over != 0) {
            inspected = null;
            traceBoth(g, point, over, water, lava, full);
            return;
        }
        if (!(state.getBlock() instanceof FluidPipeBlock || state.getBlock() instanceof ShuttleValveBlock
                || state.getBlock() instanceof HeadRunnerBlock || state.getBlock() instanceof WeirBlock
                || state.getBlock() instanceof PenstockBlock
                || state.getBlock() instanceof RiverPumpBlock
                || state.getBlock() instanceof RelayPumpBlock || state.getBlock() instanceof ProcessBuffer.Host)) return;
        boolean bath = state.is(ContentRegistry.ELECTROLYSIS_CELL.get());
        if ((bath || state.is(ContentRegistry.STEAM_GENERATOR.get()))
                && world.getBlockEntity(target) instanceof ProcessBuffer tank && tank.mode() == ProcessBuffer.DRY) {
            // A stalled intake has no new flow sample. Locate its visible break instead of
            // replaying an old delivery. Boiler cooling uses another socket, not this inlet.
            int minimum = bath ? ProcessWater.ELECTROLYSIS_MB : ProcessWater.STEAM_MB;
            if (tank.waterMb() < minimum && (bath || tank.faultPort() == Role.WATER)) {
                diagnose(g, world, view, target, point, tank.waterMb(), minimum, now);
                return;
            }
        }
        inspected = null;
        if (state.is(ContentRegistry.SURGE_TANK.get())) {
            if (water != 0 || full) tank(g, point, waterMeter.received(), waterMeter.released(), full);
        } else if (water != 0) {
            label(g, point, water, false, full, state.getBlock() instanceof RiverPumpBlock);
        }
        if (lava != 0) label(g, point, lava, true, full, false);
        if (water == 0 && lava == 0 && state.getBlock() instanceof FluidPipeBlock) {
            boolean wet = StandingColumn.charged(world, now, target);
            String key = !full ? "listen" : wet ? "head" : "quiet";
            FactoryLabels.submit(g, point.x(), point.y(), wet ? WATER : 0xffadc5ca,
                    Component.translatable("factory.veilmatics.flow." + key), 23);
        }
    }

    private static void diagnose(GuiGraphicsExtractor g, ClientLevel level, PlantProjection view, BlockPos target,
                                 PlantProjection.Point machine, int amount, int minimum, long now) {
        if (!target.equals(inspected) || now < inspectedAt || now - inspectedAt >= 5) {
            inspected = target.immutable();
            inspectedAt = now;
            interruption = IntakeCheck.inspect(level, target);
        }
        int alert = WorkshopTrim.ALERT;
        FactoryLabels.submit(g, machine.x(), machine.y(), alert, Component.translatable(
                "factory.veilmatics.flow.short", EngineeringUnits.volume(amount),
                EngineeringUnits.volume(minimum)), 34);
        var fault = interruption;
        if (fault == null || fault.at().getY() > WorkshopCutaway.ceiling()) return;
        var fitting = PowerCableBlock.loaded(level, fault.at());
        if (fitting == null) return;
        var p = project(view, fault.at());
        boolean clear = p != null && PowerLineOverlay.sight(level, view.eye(), fault.at());
        if (clear) {
            int x = p.x(), y = p.y();
            for (int i = -1; i <= 1; i += 2) {
                FactoryLabels.trace(g, x + 5*i - 1, y - 4, x + 5*i + 1, y + 5, alert);
                FactoryLabels.trace(g, x + 4*i - 1, y - 4, x + 4*i + 2, y - 3, alert);
                FactoryLabels.trace(g, x + 4*i - 1, y + 4, x + 4*i + 2, y + 5, alert);
            }
        } else {
            // The socket can be underneath an opaque feed belt or a floor. Point at the machine
            // itself, naming the correct service level rather than drawing through the ceiling.
            p = machine;
        }
        boolean selector = fitting.getBlock() instanceof ShuttleValveBlock;
        FactoryLabels.submit(g, p.x(), p.y(), alert, Component.translatable(
                "factory.veilmatics.flow." + (selector ? "valve" : fault.capped() ? "cap" : "gap"), fault.at().getY()), 33);
    }

    private static PlantProjection.Point project(PlantProjection view, BlockPos pos) {
        return view.project(pos.getX() + .5, pos.getY() + .64, pos.getZ() + .5);
    }

    private record TankDial(int in, int out, boolean full, Component caption) {}

    /// Only pipe receipts. Hand fills and the cooling reserve belong to the tank menu.
    /// Keep a single line, with one common unit, even when flow reverses several times.
    private static void tank(GuiGraphicsExtractor g, PlantProjection.Point p, int in, int out, boolean full) {
        var dial = lastTank;
        if (dial == null || dial.in != in || dial.out != out || dial.full != full) {
            double seconds = full ? ProcessWater.PUMP_TICKS / (double) Electrical.TICKS_PER_SECOND : 1;
            var caption = Component.translatable("factory.veilmatics.flow." + (full ? "tank_rate" : "tank_sample"),
                    !full && in == 0 ? "–" : EngineeringUnits.number(in / seconds),
                    !full && out == 0 ? "–" : EngineeringUnits.number(out / seconds));
            dial = new TankDial(in, out, full, caption);
            lastTank = dial;
        }
        FactoryLabels.submit(g, p.x(), p.y(), WATER, dial.caption, 24);
    }

    private record Crossing(int over, int highWater, int highLava, int lowWater, int lowLava, boolean full,
                            Component caption) {}
    private static @Nullable Crossing lastCrossing;

    private static Component pair(int water, int lava, boolean full) {
        if (water == 0 && lava == 0) return Component.literal(full ? "0" : "–");
        double seconds = full ? ProcessWater.PUMP_TICKS / (double) Electrical.TICKS_PER_SECOND : 1;
        var pair = Component.empty();
        if (water != 0) pair.append(Component.literal(EngineeringUnits.number(water/seconds)).withColor(WATER & 0xffffff));
        if (water != 0 && lava != 0) pair.append("/");
        if (lava != 0) pair.append(Component.literal(EngineeringUnits.number(lava/seconds)).withColor(HOT & 0xffffff));
        return pair;
    }

    private static void traceBoth(GuiGraphicsExtractor g, PlantProjection.Point p, int over, int water, int lava,
                                  boolean full) {
        int cold = lowWater.volume(), hot = lowHot.volume();
        var dial = lastCrossing;
        if (dial == null || dial.over != over || dial.highWater != water || dial.highLava != lava
                || dial.lowWater != cold || dial.lowLava != hot || dial.full != full) {
            var x = Component.translatable("status.veilmatics.wire_bridge.x");
            var z = Component.translatable("status.veilmatics.wire_bridge.z");
            boolean east = over == SaddlePipeBlock.X;
            var caption = Component.translatable("factory.veilmatics.flow." + (full ? "saddle_rate" : "saddle_sample"),
                    east ? x : z, pair(water, lava, full), east ? z : x, pair(cold, hot, full));
            dial = new Crossing(over, water, lava, cold, hot, full, caption);
            lastCrossing = dial;
        }
        FactoryLabels.submit(g, p.x(), p.y(), WorkshopTrim.PAPER, dial.caption, 24);
    }

    private static void label(GuiGraphicsExtractor g, PlantProjection.Point p, int amount, boolean hot, boolean full, boolean pump) {
        String medium = hot ? "block.minecraft.lava" : "block.minecraft.water";
        String unit = full ? EngineeringUnits.flow(amount * 20.0 / ProcessWater.PUMP_TICKS)
                : EngineeringUnits.volume(amount);
        var text = full && pump ? Component.translatable("factory.veilmatics.flow.pump", unit, NOMINAL)
                : Component.translatable("factory.veilmatics.flow." + (full ? "rate" : "sample"),
                        Component.translatable(medium), unit);
        if (!full) FactoryLabels.submit(g, p.x(), p.y(), hot ? HOT : WATER, text, 24);
        else FactoryLabels.submitMeter(g, p.x(), p.y(), hot ? HOT : WATER, text, 24,
                (hot ? hotMeter : waterMeter).strip());
    }

    private static void mark(GuiGraphicsExtractor g, PlantProjection.Point a, PlantProjection.Point b,
                             int step, float progress, boolean hot, boolean far) {
        int dx = b.x() - a.x(), dy = b.y() - a.y();
        int length = Math.max(Math.abs(dx), Math.abs(dy));
        if (length == 0) return;
        // Sparse dashes remain visible when the current pulse is over, without simulating motion.
        int ink = hot ? HOT : step > 0 ? DELIVERED : WATER;
        int width = step != 0 && !far ? 2 : 1;
        int tint = (ink & 0xffffff) | (step == 0 ? 0x80000000 : 0xd0000000);
        int dashes = Math.min(7, Math.ceilDiv(length, far ? 5 : 4));
        for (int i = 0; i < dashes; i++) {
            int x = a.x() + i * dx / dashes, y = a.y() + i * dy / dashes;
            FactoryLabels.trace(g, x, y, x + width, y + width, tint);
        }
        if (progress < 0 || progress >= 1) return;
        int x = a.x() + Math.round(dx * progress), y = a.y() + Math.round(dy * progress);
        int radius = far ? 1 : 2;
        FactoryLabels.trace(g, x-radius, y-radius, x+radius+1, y+radius+1, hot ? 0xFF82452B : 0xFF225160);
        FactoryLabels.trace(g, x-1, y-1, x+1, y+1, hot ? 0xFFFFDEA1 : 0xFFBDE7E1);
    }
}
