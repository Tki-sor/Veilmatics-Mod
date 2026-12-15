package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.PowerSweep;
import io.github.tki_sor.veilmatics.simulation.CircuitTrace;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import io.github.tki_sor.veilmatics.simulation.PowerWindow;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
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
    private static int count;
    private static long last;
    private static long checked;
    private static Vec3 known = Vec3.ZERO;
    private static final BlockPos.MutableBlockPos check = new BlockPos.MutableBlockPos();

    private PowerLineOverlay() {}

    private static final class Segment {
        final BlockPos a, b;
        final int watts;
        boolean visible;

        Segment(BlockPos origin, int sample) {
            a = origin.offset(CircuitTrace.dx(sample), CircuitTrace.dy(sample), CircuitTrace.dz(sample));
            b = a.relative(DIRECTIONS[CircuitTrace.direction(sample)]);
            watts = CircuitTrace.watts(sample);
        }
    }

    @SubscribeEvent
    public static void register(RegisterClientPayloadHandlersEvent event) {
        event.register(PowerSweep.TYPE, (sweep, context) -> {
            if (!(context.player().level() instanceof ClientLevel level)) return;
            seen = new WeakReference<>(level);
            last = level.getGameTime();
            checked = last - PowerWindow.TICKS;
            count = 0;
            for (int sample : sweep.samples()) lines[count++] = new Segment(sweep.origin(), sample);
        });
    }

    @SubscribeEvent
    public static void draw(RenderHudEvent.Post event) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || mc.player == null || count == 0 || level != seen.get()
                || !mc.player.isHolding(ContentRegistry.POWER_PROBE.get())) return;
        long now = level.getGameTime();
        if (now < last || now - last > PowerWindow.TICKS + 4) return;
        var g = event.getGuiGraphics();
        var view = PlantProjection.current(g);
        if (view == null) return;
        var chosen = target(mc);
        boolean refresh = now - checked >= 5 || known.distanceToSqr(view.eye()) > .12;
        if (refresh) {
            known = view.eye();
            checked = now;
        }
        int taken = 0, sent = 0;
        int ceiling = WorkshopCutaway.ceiling();
        double distance = CameraController.distance();
        boolean distant = distance > 21;
        double beat = (now % 12 + mc.getDeltaTracker().getGameTimeDeltaPartialTick(false)) / 12;
        for (int i = 0; i < count; i++) {
            var edge = lines[i];
            if (Math.max(edge.a.getY(), edge.b.getY()) > ceiling) continue;
            var a = point(view, edge.a);
            var b = point(view, edge.b);
            if (a == null || b == null) continue;
            if (refresh) edge.visible = sight(level, known, edge.a) && sight(level, known, edge.b);
            if (!edge.visible) continue;
            boolean inlet = edge.b.equals(chosen), outlet = edge.a.equals(chosen);
            if (inlet) taken += edge.watts;
            if (outlet) sent += edge.watts;
            drawLine(g, a, b, beat, edge.watts, inlet || outlet, distant);
        }
        int watts = Math.max(taken, sent);
        if (chosen != null && watts > 0) {
            var target = point(view, chosen);
            if (target != null) FactoryLabels.submit(g, target.x(), target.y(), watts >= Electrical.CABLE_W ? RED : AMBER,
                    Component.literal(EngineeringUnits.power(watts) + " / " + EngineeringUnits.power(Electrical.CABLE_W)),
                    25);
        }
    }

    private static @Nullable BlockPos target(Minecraft mc) {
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
    private static boolean sight(ClientLevel level, Vec3 eye, BlockPos target) {
        double dx = eye.x - target.getX() - .5;
        double dy = eye.y - target.getY() - .62;
        double dz = eye.z - target.getZ() - .5;
        int count = Math.min(90, (int) Math.ceil(1.75 * Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)))));
        for (int i = 1; i < count; i++) {
            double f = i / (double) count;
            check.set(target.getX() + .5 + dx * f, target.getY() + .62 + dy * f, target.getZ() + .5 + dz * f);
            if (check.getY() > WorkshopCutaway.ceiling()) break;
            if (!target.equals(check) && level.getBlockState(check).isSolidRender()) return false;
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
        int x = a.x() + (int) Math.round(phase * dx);
        int y = a.y() + (int) Math.round(phase * dy);
        int radius = !distant && (hot || watts > Electrical.CABLE_W / 2) ? 2 : 1;
        FactoryLabels.trace(g, x - radius, y - radius, x + radius + 1, y + radius + 1, 0xFFB55732);
        FactoryLabels.trace(g, x - 1, y - 1, x + 1, y + 1, 0xFFFFEDAE);
    }
}
