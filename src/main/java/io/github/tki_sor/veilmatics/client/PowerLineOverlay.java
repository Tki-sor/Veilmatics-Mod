package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ElectricMotorBlock;
import io.github.tki_sor.veilmatics.server.FeederGovernorBlock;
import io.github.tki_sor.veilmatics.server.FlywheelStarterBlock;
import io.github.tki_sor.veilmatics.server.IndustrialAnalyzerBlock;
import io.github.tki_sor.veilmatics.simulation.FeederShare;
import io.github.tki_sor.veilmatics.simulation.FlywheelRule;
import io.github.tki_sor.veilmatics.server.ConduitHost;
import io.github.tki_sor.veilmatics.server.Conduits;
import io.github.tki_sor.veilmatics.server.DemandDial;
import io.github.tki_sor.veilmatics.server.DemandWatchBlock;
import io.github.tki_sor.veilmatics.server.LoomGeometry;
import io.github.tki_sor.veilmatics.server.LoomPart;
import io.github.tki_sor.veilmatics.server.MachinePorts;
import io.github.tki_sor.veilmatics.simulation.press.MotorTravel;
import io.github.tki_sor.veilmatics.server.PowerCableBlock;
import io.github.tki_sor.veilmatics.server.PowerPlant;
import io.github.tki_sor.veilmatics.server.PowerLead;
import io.github.tki_sor.veilmatics.server.WireBridgeBlock;
import io.github.tki_sor.veilmatics.server.PowerDisconnectBlock;
import io.github.tki_sor.veilmatics.server.PowerSweep;
import io.github.tki_sor.veilmatics.server.SupplyAudit;
import io.github.tki_sor.veilmatics.simulation.TransferPath;
import io.github.tki_sor.veilmatics.simulation.CircuitTrace;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHudEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

/// The inspection pen reveals delivered energy, not a guess based on connected cable geometry.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class PowerLineOverlay {
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final int AMBER = 0xFFFFB963;
    private static final int RED = 0xFFFF8866;

    private static WeakReference<ClientLevel> seen = new WeakReference<>(null);
    private static final Segment[] lines = new Segment[CircuitTrace.LIMIT];
    private static final Vec3[] anchors = new Vec3[2 * CircuitTrace.LIMIT];
    private static int count;
    private static final ColdLead cold = new ColdLead();
    private static final TransferPath route = new TransferPath();
    private static final CircuitTrace.Trend history = new CircuitTrace.Trend();
    private static long serial;
    private static long last;
    private static final ProbeProjection nodes = new ProbeProjection(.62, PowerLineOverlay::sight);
    private static final BlockPos.MutableBlockPos check = new BlockPos.MutableBlockPos();

    private PowerLineOverlay() {}

    /// Share the model's actual elbow, including the little transverse jog
    /// just before a seam. A probe is sampled twice a second. Do not ask the
    /// network or the block entity for the same geometry on every HUD frame.
    private record Bend(Vec3[] corners, double[] arrival) {
        private static @Nullable Bend make(ClientLevel level, BlockPos a, int out, @Nullable Vec3 start,
                                           BlockPos b, int in, @Nullable Vec3 end) {
            if (start == null && end == null) return null;
            var face = Direction.getNearest(b.getX() - a.getX(), b.getY() - a.getY(),
                    b.getZ() - a.getZ(), Direction.UP);
            if (start != null && end != null && sameLine(start, end, face.getAxis())) return null;
            var points = new ArrayList<Vec3>(4);
            if (start != null) collect(level, a, out, face, false, end == null, points);
            if (end != null) collect(level, b, in, face.getOpposite(), true, start == null, points);
            if (points.isEmpty()) return null;
            var cursor = world(a, start);
            var arrival = new double[points.size()];
            double length = 0;
            for (int i = 0; i < points.size(); ++i) {
                var next = points.get(i);
                arrival[i] = length += cursor.distanceTo(next);
                cursor = next;
            }
            length += cursor.distanceTo(world(b, end));
            if (length <= 0) return null;
            for (int i = 0; i < arrival.length; ++i) arrival[i] /= length;
            return new Bend(points.toArray(Vec3[]::new), arrival);
        }

        private static Vec3 world(BlockPos at, @Nullable Vec3 anchor) {
            if (anchor == null) return new Vec3(at.getX()+.5, at.getY()+.62, at.getZ()+.5);
            return anchor.add(at.getX(), at.getY(), at.getZ());
        }

        private static boolean sameLine(Vec3 a, Vec3 b, Direction.Axis axis) {
            return (axis == Direction.Axis.X || a.x == b.x)
                    && (axis == Direction.Axis.Y || a.y == b.y)
                    && (axis == Direction.Axis.Z || a.z == b.z);
        }

        private static void collect(ClientLevel level, BlockPos at, int id, Direction face,
                                    boolean backwards, boolean facePlate, ArrayList<Vec3> points) {
            if (!(level.getBlockEntity(at) instanceof ConduitHost host)) return;
            var pipe = host.conduits();
            var parts = pipe.parts();
            for (int i = 0; i < parts.size(); ++i) {
                if (parts.get(i).id() != id) continue;
                var legs = pipe.geometry().forms().get(i).legs();
                for (int j = 0; j < legs.size(); ++j) {
                    var leg = legs.get(backwards ? legs.size() - 1 - j : j);
                    if (leg.socket() != face || leg.last() && !facePlate) continue;
                    var p = leg.to();
                    points.add(new Vec3(at.getX() + p.x / 16, at.getY() + p.y / 16, at.getZ() + p.z / 16));
                }
                return;
            }
        }

        private void paint(GuiGraphicsExtractor g, PlantProjection view,
                           PlantProjection.Point a, PlantProjection.Point b, double phase,
                           int watts, boolean hot, boolean distant) {
            double left = 0;
            for (int i = 0; i <= corners.length; ++i) {
                var next = i == corners.length ? b : view.project(corners[i].x, corners[i].y, corners[i].z);
                if (next == null) return;
                double right = i == corners.length ? 1 : arrival[i];
                if (watts < 0) ColdLead.dashes(g, a, next);
                else {
                    // Only one moving marker per paid edge, even on a double elbow.
                    double local = phase >= left && phase < right ? (phase - left) / (right - left) : -1;
                    drawLine(g, a, next, local, watts, hot, distant);
                }
                a = next;
                left = right;
            }
        }
    }

    private static final class Segment {
        final BlockPos a, b;
        final int watts;
        final int link;
        final @Nullable BlockState from;
        @Nullable Bend bend;
        boolean visible, inspected;

        private static long address(@Nullable BlockState state, BlockPos pos, Direction side) {
            long key = pos.asLong();
            if (state == null) return CircuitTrace.boundaryPort(key, side.ordinal());
            return state.getBlock() instanceof WireBridgeBlock && WireBridgeBlock.lower(state, side)
                    ? CircuitTrace.lowerLane(key) : key;
        }

        Segment(ClientLevel level, BlockPos origin, int sample, long pair) {
            a = origin.offset(CircuitTrace.dx(sample), CircuitTrace.dy(sample), CircuitTrace.dz(sample));
            watts = CircuitTrace.watts(sample);
            if (CircuitTrace.deficient(sample)) {
                b = a;
                from = null;
                link = -1;
            } else {
                Direction direction = DIRECTIONS[CircuitTrace.direction(sample)];
                b = a.relative(direction);
                from = PowerCableBlock.loaded(level, a);
                var to = PowerCableBlock.loaded(level, b);
                int out = (int) (pair >>> 32), in = (int) pair;
                Vec3 start = anchor(level, a, out), end = anchor(level, b, in);
                if (out > 0 && start == null || in > 0 && end == null) {
                    // The selected part was removed during the metering window.
                    // Do not silently reconnect its receipt to the block centre.
                    link = -2;
                    return;
                }
                link = route.add(out == 0 ? address(from, a, direction) : CircuitTrace.channel(a.asLong(), out),
                        in == 0 ? address(to, b, direction.getOpposite()) : CircuitTrace.channel(b.asLong(), in), watts);
                anchors[route.source(link)] = start;
                anchors[route.sink(link)] = end;
                bend = Bend.make(level, a, out, start, b, in, end);
            }
        }
    }

    private static @Nullable Vec3 anchor(ClientLevel level, BlockPos pos, int channel) {
        if (channel <= 0) return null;
        var part = Conduits.find(level, pos, channel);
        return part != null && part.kind() == LoomPart.Kind.CABLE ? LoomGeometry.centre(part).scale(1.0 / 16) : null;
    }

    @SubscribeEvent
    public static void register(RegisterClientPayloadHandlersEvent event) {
        event.register(SupplyAudit.TYPE, (audit, context) -> {
            if (context.player().level() instanceof ClientLevel level
                    && context.player().isHolding(ContentRegistry.POWER_PROBE.get())) SupplyDial.open(level, audit);
        });
        event.register(PowerSweep.TYPE, (sweep, context) -> {
            if (!(context.player().level() instanceof ClientLevel level)
                    || !context.player().isHolding(ContentRegistry.POWER_PROBE.get())) return;
            if (level != seen.get() || sweep.samples().length == 0) history.clear();
            seen = new WeakReference<>(level);
            serial++;
            last = level.getGameTime();
            nodes.invalidate();
            int previous = count;
            count = 0;
            route.clear();
            for (int i = 0; i < sweep.samples().length; i++) {
                long pair = sweep.endpoints().length == 0 ? 0 : sweep.endpoints()[i];
                var edge = new Segment(level, sweep.origin(), sweep.samples()[i], pair);
                if (edge.link != -2) lines[count++] = edge;
            }
            if (previous > count) Arrays.fill(lines, count, previous, null);
        });
    }

    /// Closing the HUD can suppress drawing for an arbitrary number of ticks.
    /// Re-equipping the probe starts a new reading, not a flash of the last circuit.
    @SubscribeEvent
    public static void detach(ClientTickEvent.Post event) {
        if (SupplyDial.active()) SupplyDial.tick(Minecraft.getInstance());
        if (count == 0 && seen.get() == null) return;
        var mc = Minecraft.getInstance();
        if (mc.level != null && mc.level == seen.get() && mc.player != null
                && mc.player.isHolding(ContentRegistry.POWER_PROBE.get())) return;
        seen.clear();
        history.clear();
        Arrays.fill(lines, 0, count, null);
        count = 0;
        route.clear();
        nodes.invalidate();
    }

    @SubscribeEvent
    public static void draw(RenderHudEvent.Post event) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || mc.player == null || !mc.player.isHolding(ContentRegistry.POWER_PROBE.get())) return;
        long now = level.getGameTime();
        boolean active = count > 0 && level == seen.get() && now >= last && now - last <= PowerWindow.TICKS + 4;
        var cursor = target(mc);
        int ceiling = WorkshopCutaway.ceiling();
        var state = cursor != null && cursor.getY() <= ceiling ? PowerCableBlock.loaded(level, cursor) : null;
        int pinned = 0;
        if (state != null && state.getBlock() instanceof DemandWatchBlock
                && level.getBlockEntity(cursor) instanceof DemandDial dial && dial.contact() > 0) {
            if (dial.pickup() == null) return;
            cursor = cursor.below();
            state = PowerCableBlock.loaded(level, cursor);
            pinned = dial.contact();
        }
        var chosen = state == null ? null : cursor;
        boolean motor = state != null && state.getBlock() instanceof ElectricMotorBlock;
        boolean starter = state != null && state.getBlock() instanceof FlywheelStarterBlock;
        if (!active && !motor && !starter) return;
        var g = event.getGuiGraphics();
        var view = PlantProjection.current(g);
        if (view == null) return;
        int work = motor ? state.getValue(ElectricMotorBlock.WORK) : -1;
        if (!active) {
            idleClutch(g, view, level, chosen, state, work);
            return;
        }
        boolean refresh = nodes.begin(view, ceiling, now, route.vertices());
        int missing = 0;
        boolean bridge = state != null && state.getBlock() instanceof WireBridgeBlock;
        int selected = chosen == null ? 0 : pinned > 0 ? pinned : Math.max(0, LoomDraft.selected(chosen));
        long address = chosen == null ? 0 : CircuitTrace.channel(chosen.asLong(), selected);
        boolean focused = chosen != null && (bridge
                ? route.selectBoth(chosen.asLong(), CircuitTrace.lowerLane(chosen.asLong()))
                : route.select(address));
        if (selected > 0 && !focused) return;
        boolean selectedVisible = false;
        Segment saturated = null;
        int limitNode = -1;
        int bottleneckDistance = Integer.MAX_VALUE;
        boolean isolated = false;
        if (chosen != null && !focused) {
            for (int i = 0; i < count; i++) {
                if (lines[i].link < 0 && lines[i].a.equals(chosen)) {
                    Direction inlet = motor ? state.getValue(ElectricMotorBlock.FACING).getOpposite()
                            : starter ? state.getValue(FlywheelStarterBlock.FACING).getOpposite() : null;
                    isolated = cold.inspect(level, chosen, ceiling, now, inlet,
                            state.getBlock() instanceof IndustrialAnalyzerBlock);
                    break;
                }
            }
        }
        double distance = CameraController.distance();
        boolean distant = distance > 21;
        double beat = (now % 12 + mc.getDeltaTracker().getGameTimeDeltaPartialTick(false)) / 12;
        for (int i = 0; i < count; i++) {
            var edge = lines[i];
            if (edge.link < 0) {
                // Deficits have no route vertex. Invalidate even when this pass hides the
                // marker (off-screen, different floor, or an isolated branch in focus).
                if (refresh) edge.inspected = false;
                boolean outlet = edge.a.equals(chosen);
                // A lift may retry before the observation window closes.
                // One successful recharge supersedes that earlier refusal.
                if (outlet && motor && focused) continue;
                if (outlet) missing += edge.watts;
                else if (isolated) continue;
                if (edge.a.getY() > ceiling) continue;
                var point = point(view, edge.a);
                if (point == null) continue;
                if (!edge.inspected) {
                    edge.visible = sight(level, view.eye(), edge.a);
                    edge.inspected = true;
                }
                if (edge.visible) {
                    if (outlet) selectedVisible = true;
                    broken(g, point, outlet || !distant);
                }
                continue;
            }
            if (isolated || Math.max(edge.a.getY(), edge.b.getY()) > ceiling) continue;
            int step = focused ? route.step(edge.link) : 0;
            if (focused && step == 0) continue;
            int source = route.source(edge.link), sink = route.sink(edge.link);
            var a = nodes.screen(view, source, edge.a, anchors[source]);
            var b = nodes.screen(view, sink, edge.b, anchors[sink]);
            if (a == null || b == null || !nodes.visible(level, source, edge.a)
                    || !nodes.visible(level, sink, edge.b)) continue;
            if (step < 0 && -step < bottleneckDistance) {
                int capacity = rating(edge.from);
                if (capacity > 0 && route.sourceThroughput(edge.link) >= capacity) {
                    saturated = edge;
                    limitNode = source;
                    bottleneckDistance = -step;
                }
            }
            if (edge.bend == null) drawLine(g, a, b, beat, edge.watts, step != 0, distant);
            else edge.bend.paint(g, view, a, b, beat, edge.watts, step != 0, distant);
        }
        if (chosen == null || state == null) return;
        // Even with the next joint under a catwalk or just off-screen, the
        // visible terminal's meter must still include the charge it received.
        int vertex = route.vertex(address);
        if (vertex < 0 && bridge) vertex = route.vertex(CircuitTrace.lowerLane(address));
        if (vertex < 0 && !selectedVisible) {
            if (motor || starter) idleClutch(g, view, level, chosen, state, work);
            return;
        }
        var target = vertex < 0 ? point(view, chosen) : nodes.screen(view, vertex, chosen, anchors[vertex]);
        if (target == null || vertex >= 0 && !nodes.visible(level, vertex, chosen)) return;
        if (bridge) {
            int over = route.throughput(address), under = route.throughput(CircuitTrace.lowerLane(address));
            if (bridgeLabel == null || state != lastBridge || lastOver != over || lastUnder != under) {
                lastBridge = state;
                lastOver = over;
                lastUnder = under;
                bridgeLabel = WireBridgeBlock.reading(state, over, under);
            }
            FactoryLabels.submit(g, target.x(), target.y(), Math.max(over, under) >= Electrical.CABLE_W
                    ? RED : AMBER, bridgeLabel, 25);
            return;
        }
        int taken = route.received(address), sent = route.delivered(address);
        if (motor) {
            FactoryLabels.submit(g, target.x(), target.y(), missing > 0 ? RED : AMBER,
                    (taken > 0 ? Recharge.CHARGED : Recharge.WAITING).label(work), 25);
            if (isolated) cold.draw(g, level, view, target, refresh);
            return;
        }
        int watts = Math.max(taken, sent);
        int rated = rating(state);
        boolean warning = missing > 0 || rated > 0 && watts >= rated;
        int samples = history.read(address, serial, last, watts);
        var text = reading(taken, sent, missing, rated);
        if (distant) FactoryLabels.submit(g, target.x(), target.y(), warning ? RED : AMBER, text, 25);
        else FactoryLabels.submitMeter(g, target.x(), target.y(), warning ? RED : AMBER, text, 25, samples);
        if (isolated) cold.draw(g, level, view, target, refresh);
        if (missing > 0 && saturated != null) {
            var limit = nodes.screen(view, limitNode, saturated.a, anchors[limitNode]);
            if (limit != null) FactoryLabels.submit(g, limit.x(), limit.y(), RED, limitText(saturated.from), 22);
        }
    }

    /// The motor stores indexed mechanical travel, not a steady 8 kW load.
    /// Show joules only on a real charge or refusal. The public work counter
    /// stays readable between strokes, even on a quiet isolated line.
    private enum Recharge {
        RESERVE("reserve"), CHARGED("charged"), WAITING("waiting");

        private final Component[] labels = new Component[MotorTravel.STEPS];
        private final String key;

        Recharge(String status) {
            key = "meter.veilmatics.motor." + status;
        }

        Component label(int work) {
            if (labels[work] == null) labels[work] = Component.translatable(key,
                    work, MotorTravel.STEPS, EngineeringUnits.energy(Electrical.MOTOR_J));
            return labels[work];
        }
    }

    private static final Component[] RESERVE = new Component[FlywheelRule.READY + 1];

    private static void idleClutch(GuiGraphicsExtractor g, PlantProjection view, ClientLevel level, BlockPos selected,
                                   BlockState state, int work) {
        var point = point(view, selected);
        if (point == null || !sight(level, view.eye(), selected)) return;
        int detent = -1;
        if (work < 0) detent = state.getValue(FlywheelStarterBlock.STAGE);
        else if (work == 0) {
            Direction face = state.getValue(ElectricMotorBlock.FACING);
            var rear = selected.relative(face.getOpposite());
            var part = PowerCableBlock.loaded(level, rear);
            if (part != null && part.getBlock() instanceof FlywheelStarterBlock
                    && part.getValue(FlywheelStarterBlock.FACING) == face
                    && part.getValue(FlywheelStarterBlock.STAGE) > 0 && sight(level, view.eye(), rear))
                detent = part.getValue(FlywheelStarterBlock.STAGE);
        }
        if (detent < 0) {
            FactoryLabels.submit(g, point.x(), point.y(), 0xFFE7D7AF, Recharge.RESERVE.label(work), 25);
            return;
        }
        boolean full = detent == FlywheelRule.READY;
        if (RESERVE[detent] == null) {
            String key = full ? "full" : detent == 0 ? "idle" : "partial";
            RESERVE[detent] = Component.translatable("meter.veilmatics.flywheel." + key, detent - 1, detent);
        }
        FactoryLabels.submit(g, point.x(), point.y(), full ? 0xFF7BE5CC : AMBER, RESERVE[detent], 25);
    }

    /// A grey, stationary continuity test is deliberately distinct from moving,
    /// paid energy. Do it only for a selected, measured shortfall on a known socket.
    private static final class ColdLead {
        private final PowerLead lead = new PowerLead();
        private Vec3[] ends = new Vec3[0];
        private Bend[] bends = new Bend[0];
        private @Nullable BlockPos load;
        private @Nullable Direction socket;
        private long sampled, sweep;
        private int ceiling;
        private int length, visible;
        private boolean checkView;
        private Component caption = Component.empty();

        private boolean inspect(ClientLevel level, BlockPos selected, int top, long now,
                                @Nullable Direction inlet, boolean anyFace) {
            if (inlet == null && !anyFace) {
                var ports = FactoryPorts.wiring(selected);
                if (ports == null || ports.type() == null || !ports.type().roles().contains(MachinePorts.Role.POWER)) return false;
                inlet = ports.side(MachinePorts.Role.POWER);
            }
            if (!selected.equals(load) || inlet != socket || serial != sweep || ceiling != top
                    || now < sampled || now - sampled >= 4) {
                load = selected;
                ceiling = top;
                sweep = serial;
                sampled = now;
                socket = inlet;
                var end = inlet == null ? lead.traceAny(level, selected, top) : lead.trace(level, selected, inlet, top);
                length = lead.size();
                checkView = true;
                boolean fed = false;
                for (int i = 1; i < length; i++) {
                    long node = lead.point(i).asLong();
                    if (route.throughput(CircuitTrace.channel(node, lead.lowerLane(i) ? -1 : lead.channel(i))) == 0) continue;
                    length = i + 1;
                    fed = true;
                    break;
                }
                if (!fed && end == PowerLead.End.UNKNOWN) length = 0;
                else caption = Component.translatable("meter.veilmatics.lead."
                        + (fed ? "fed" : end.name().toLowerCase(java.util.Locale.ROOT)));
                if (ends.length < length) {
                    ends = new Vec3[length];
                    bends = new Bend[length];
                }
                for (int i = 1; i < length; ++i) {
                    int id = lead.channel(i);
                    ends[i] = anchor(level, lead.point(i), id);
                    bends[i] = Bend.make(level, lead.point(i - 1), lead.channel(i - 1), ends[i - 1],
                            lead.point(i), id, ends[i]);
                }
            }
            return length > 0;
        }

        private void draw(GuiGraphicsExtractor g, ClientLevel level, PlantProjection view,
                          PlantProjection.Point start, boolean refresh) {
            if (checkView || refresh) {
                checkView = false;
                visible = 1;
                while (visible < length && sight(level, view.eye(), lead.point(visible))) ++visible;
            }
            var cursor = start;
            for (int i = 1; i < visible; i++) {
                var pos = lead.point(i);
                var anchor = ends[i];
                var end = anchor == null ? point(view, pos)
                        : view.project(pos.getX() + anchor.x, pos.getY() + anchor.y, pos.getZ() + anchor.z);
                if (end == null) return;
                if (bends[i] == null) dashes(g, cursor, end);
                else bends[i].paint(g, view, cursor, end, 0, -1, false, false);
                cursor = end;
            }
            if (visible != length) return;
            if (length == 1 && socket != null && load != null) {
                var face = view.project(load.getX() + .5 + .52 * socket.getStepX(),
                        load.getY() + .5 + .52 * socket.getStepY(), load.getZ() + .5 + .52 * socket.getStepZ());
                if (face == null) return;
                cursor = face;
            }
            int x = cursor.x(), y = cursor.y();
            FactoryLabels.trace(g, x - 4, y - 4, x + 5, y + 5, 0xE21E2024);
            FactoryLabels.trace(g, x - 3, y - 1, x + 4, y + 2, RED);
            FactoryLabels.submit(g, x, y, RED, caption, 26);
        }

        private static void dashes(GuiGraphicsExtractor g, PlantProjection.Point a, PlantProjection.Point b) {
            int dx = b.x()-a.x(), dy = b.y()-a.y();
            int n = Math.clamp(Math.ceilDiv(Math.max(Math.abs(dx), Math.abs(dy)), 6), 1, 12);
            for (int i = 0; i < n; ++i) {
                int x = a.x()+dx*i/n, y = a.y()+dy*i/n;
                FactoryLabels.trace(g, x-1, y-1, x+2, y+2, 0xD7292425);
                FactoryLabels.trace(g, x, y, x+2, y+2, 0xFFDFC7A9);
            }
        }
    }

    private static final Component FULL = Component.translatable("meter.veilmatics.loaded");
    private static final Component[] SETTINGS = new Component[FeederShare.LAST + 1];

    private static Component limitText(@Nullable BlockState state) {
        if (state == null || !(state.getBlock() instanceof FeederGovernorBlock)
                || state.getValue(FeederGovernorBlock.BYPASS)) return FULL;
        int notch = state.getValue(FeederGovernorBlock.LIMIT);
        if (SETTINGS[notch] == null) SETTINGS[notch] = Component.translatable("meter.veilmatics.governed",
                EngineeringUnits.power(notch * FeederShare.NOTCH_W));
        return SETTINGS[notch];
    }

    /// Use the governor setting sampled with this particular paid edge.
    /// Never infer a bottleneck merely because the branch contains a governor.
    static int rating(@Nullable BlockState state) {
        if (state == null) return 0;
        var block = state.getBlock();
        if (block instanceof PowerPlant plant) return plant.ratedW();
        if (block instanceof FeederGovernorBlock) return state.getValue(FeederGovernorBlock.BYPASS)
                ? Electrical.CABLE_W : state.getValue(FeederGovernorBlock.LIMIT) * FeederShare.NOTCH_W;
        return Conduits.is(state) || block instanceof PowerCableBlock || block instanceof PowerDisconnectBlock
                || block == ContentRegistry.THERMAL_BREAKER.get() || block == ContentRegistry.WIRE_BRIDGE.get()
                || block == ContentRegistry.SUPPLY_YOKE.get()
                || block == ContentRegistry.SPAN_MAST.get() || block == ContentRegistry.LINE_WINDING.get() || block == ContentRegistry.GRAVITY_WINCH.get()
                || block == ContentRegistry.STEAM_GENERATOR.get() || block == ContentRegistry.MOON_CELL_GENERATOR.get() ? Electrical.CABLE_W : 0;
    }

    private static @Nullable BlockState lastBridge;
    private static int lastOver, lastUnder;
    private static @Nullable Component bridgeLabel;
    private static int priorTaken, priorSent, priorMissing;
    private static int priorRated;
    private static @Nullable Component label;

    /// Avoid formatting engineering units and assembling components on every camera frame.
    private static Component reading(int taken, int sent, int missing, int rated) {
        if (label == null || taken != priorTaken || sent != priorSent || missing != priorMissing || rated != priorRated) {
            priorTaken = taken;
            priorSent = sent;
            priorMissing = missing;
            priorRated = rated;
            int watts = Math.max(taken, sent);
            if (missing > 0) label = Component.translatable("meter.veilmatics.deficit",
                    EngineeringUnits.power(taken), EngineeringUnits.power(taken + missing));
            else if (rated == 0 && sent > 0 && taken > 0)
                label = Component.literal("↓ " + EngineeringUnits.power(taken) + "  ↑ " + EngineeringUnits.power(sent));
            else if (rated > 0) label = Component.literal(EngineeringUnits.power(watts) + " / " + EngineeringUnits.power(rated));
            else label = Component.literal(EngineeringUnits.power(watts));
        }
        return label;
    }

    /// A split lightning mark stays distinct from the moving bars even without colour.
    private static void broken(GuiGraphicsExtractor g, PlantProjection.Point p, boolean detail) {
        int x = p.x(), y = p.y() - 3;
        FactoryLabels.trace(g, x - 4, y - 5, x + 5, y + 6, 0xE5281916);
        FactoryLabels.trace(g, x, y - 4, x + 3, y - 2, RED);
        FactoryLabels.trace(g, x - 1, y - 2, x + 1, y, RED);
        FactoryLabels.trace(g, x - 3, y, x + 3, y + 1, 0xFFFFE3BA);
        FactoryLabels.trace(g, x, y + 1, x + 2, y + 3, RED);
        FactoryLabels.trace(g, x - 2, y + 3, x + 1, y + 5, RED);
        if (detail) FactoryLabels.trace(g, x - 4, y + 6, x + 5, y + 7, RED);
    }

    static @Nullable BlockPos target(Minecraft mc) {
        var pinned = WorkshopTarget.blockPosition(mc);
        if (pinned != null) return pinned;
        if (CameraController.controlsActive()) return WorkshopPicking.target();
        if (mc.hitResult instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK)
            return block.getBlockPos();
        return null;
    }

    private static PlantProjection.@Nullable Point point(PlantProjection view, BlockPos pos) {
        return view.project(pos.getX() + .5, pos.getY() + .62, pos.getZ() + .5);
    }

    /// Full blocks obscure a circuit on the floor below. Leave sight glasses and half-height
    /// conveyors transparent; cut-away levels obey the same ceiling as the workshop camera.
    static boolean sight(ClientLevel level, Vec3 eye, BlockPos target) {
        double dx = eye.x - target.getX() - .5;
        double dy = eye.y - target.getY() - .62;
        double dz = eye.z - target.getZ() - .5;
        int count = Math.min(90, (int) Math.ceil(1.75 * Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)))));
        var player = CameraController.controlsActive() ? Minecraft.getInstance().player : null;
        var chunks = level.getChunkSource();
        var chunk = chunks.getChunkNow(target.getX() >> 4, target.getZ() >> 4);
        if (chunk == null) return false;
        int ceiling = WorkshopCutaway.ceiling();
        long previous = target.asLong();
        for (int i = 1; i < count; i++) {
            double f = i / (double) count;
            double x = target.getX() + .5 + dx * f, y = target.getY() + .62 + dy * f, z = target.getZ() + .5 + dz * f;
            check.set(x, y, z);
            if (check.getY() > ceiling) break;
            if (check.asLong() != previous) {
                previous = check.asLong();
                int cx = check.getX() >> 4, cz = check.getZ() >> 4;
                if (chunk.getPos().x() != cx || chunk.getPos().z() != cz)
                    chunk = chunks.getChunkNow(cx, cz);
                if (chunk == null || chunk.getBlockState(check).isSolidRender()) return false;
            }
            if (player != null && player.getBoundingBox().contains(x, y, z))
                return false;
        }
        return true;
    }

    private static void drawLine(GuiGraphicsExtractor g, PlantProjection.Point a, PlantProjection.Point b,
                                 double phase, int watts, boolean hot, boolean distant) {
        int dx = b.x() - a.x(), dy = b.y() - a.y();
        int length = Math.max(Math.abs(dx), Math.abs(dy));
        if (length < 1) return;
        int ink = hot ? 0xFFFFD999 : watts >= Electrical.CABLE_W ? 0xFFF0784E : 0xC6D38642;
        int width = hot && !distant ? 2 : 1;
        int samples = Math.min(20, Math.ceilDiv(length, distant ? 3 : 2));
        for (int i = 0; i < samples; i++) {
            int x = a.x() + i * dx / samples;
            int y = a.y() + i * dy / samples;
            FactoryLabels.trace(g, x, y, x + width, y + width, ink);
        }
        if (phase < 0) return;
        int x = a.x() + (int) Math.round(phase * dx);
        int y = a.y() + (int) Math.round(phase * dy);
        int radius = !distant && (hot || watts > Electrical.CABLE_W / 2) ? 2 : 1;
        if (hot && length >= 10) {
            int vx = (int) Math.round(2.3 * dx / length);
            int vy = (int) Math.round(2.3 * dy / length);
            int left = x - vx - vy, top = y - vy + vx;
            FactoryLabels.trace(g, left, top, left + 2, top + 2, 0xFFFFEDAE);
            int right = x - vx + vy, bottom = y - vy - vx;
            FactoryLabels.trace(g, right, bottom, right + 2, bottom + 2, 0xFFFFEDAE);
        }
        FactoryLabels.trace(g, x - radius, y - radius, x + radius + 1, y + radius + 1, 0xFFB55732);
        FactoryLabels.trace(g, x - 1, y - 1, x + 1, y + 1, 0xFFFFEDAE);
    }
}
