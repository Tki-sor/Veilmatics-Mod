package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.client.WorkshopDock.label;
import static io.github.tki_sor.veilmatics.server.ModuleIssue.*;
import static io.github.tki_sor.veilmatics.simulation.RainDeck.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.WorkshopPlan.Cell;
import io.github.tki_sor.veilmatics.client.WorkshopPlan.Status;
import io.github.tki_sor.veilmatics.server.CanopyPermit;
import io.github.tki_sor.veilmatics.server.CanopyPermit.Ask;
import io.github.tki_sor.veilmatics.server.CanopyPermit.Reply;
import io.github.tki_sor.veilmatics.server.RainTroughBlock;
import io.github.tki_sor.veilmatics.simulation.RainLayout;
import io.github.tki_sor.veilmatics.simulation.RainLayout.Cut;
import io.github.tki_sor.veilmatics.simulation.RainLayout.Plan;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/// While pinned to a real collector, the usual route tools become a roof
/// stencil. Aim and zoom do not alter it. Only an explicit tap cuts a hole.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class CanopyDraft {
    static final double LIP = .54;
    private static int serial;
    private static @Nullable CanopyDraft job;

    private final Matrix4f view = new Matrix4f();
    private final Vector4f sample = new Vector4f();
    private final BlockPos hub;
    private final ArrayDeque<Cut> history = new ArrayDeque<>();
    private Cut cut = new Cut(0);
    private @Nullable Plan plan;
    private @Nullable Reply offer, sampled, shown;
    private boolean placing, outside;
    private int request, clock, sent = -10;
    private List<Cell> preview = List.of();

    private CanopyDraft(BlockPos hub) { this.hub = hub.immutable(); }

    @SubscribeEvent static void register(RegisterClientPayloadHandlersEvent event) {
        event.register(Reply.TYPE, (reply, context) -> {
            var draft = job;
            if (draft == null || draft.request != reply.id()) return;
            if (draft.placing && reply.issue() == CLEAR) {
                WorkshopPlan.completed(draft.plan.cost());
                return;
            }
            draft.placing = false;
            draft.offer = reply;
            draft.shown = null;
        });
    }

    static boolean active() { return job != null; }
    static boolean submitted() { return job != null && job.placing; }
    static boolean editable() { return job != null && !job.placing && job.onLayer(); }
    static void cancel() { job = null; }
    static boolean wide() { return job.cut.radius() == REACH; }

    static boolean start(ClientLevel level, BlockPos pos) {
        if (!CanopyPermit.holds(Minecraft.getInstance().player.getMainHandItem())
                || !WorkshopPicking.loaded(level, pos) || !level.getBlockState(pos).is(ContentRegistry.RAIN_CROWN.get())) return false;
        job = new CanopyDraft(pos);
        return true;
    }

    private BlockPos at(int cell) { return hub.offset(x(cell), 0, z(cell)); }

    private void invalidate() {
        request = 0;
        outside = false;
        offer = sampled = shown = null;
        preview = List.of();
        plan = null;
    }

    private void apply(Cut next) {
        if (placing || cut.equals(next) || !onLayer()) return;
        if (history.size() == 32) history.removeFirst();
        history.addLast(cut);
        cut = next;
        invalidate();
    }

    static void edit(BlockPos at) {
        var d = job;
        if (d == null || d.placing || at.getY() != d.hub.getY()) return;
        int cell = index(at.getX() - d.hub.getX(), at.getZ() - d.hub.getZ());
        if (cell < 0) return;
        if (cell != CENTER && (d.plan == null
                || ((d.plan.base().fitted() | d.plan.base().occupied()) & 1 << cell) != 0)) return;
        d.apply(d.cut.tap(cell));
    }

    static void axis() { job.apply(job.cut.axis()); }
    static void resize(int delta) {
        if (delta != 0 && (delta < 0) == wide()) job.apply(job.cut.tap(CENTER));
    }

    static void undo() {
        var d = job;
        if (d.placing) return;
        if (d.history.isEmpty()) WorkshopPlan.clear();
        else {
            d.cut = d.history.removeLast();
            d.invalidate();
        }
    }

    private boolean onLayer() { return CameraController.layer() == hub.getY(); }

    private void send(long ticket) {
        do { request = ++serial; } while (request == 0);
        sent = clock;
        placing = ticket != 0;
        shown = offer = null;
        ClientPacketDistributor.sendToServer(new Ask(request, hub, cut.flags(), plan.base(), ticket));
    }

    static @Nullable Object quote() { return ready() ? job.shown : null; }

    static boolean ready() {
        var d = job;
        return d != null && !d.outside && !d.placing && d.onLayer() && d.plan != null && d.plan.cost() != 0
                && d.shown != null && d.shown == d.offer && d.offer.issue() == CLEAR && d.offer.ticket() != 0;
    }

    static void confirm() {
        if (!ready()) return;
        var d = job;
        if (!d.plan.base().equals(CanopyPermit.survey(Minecraft.getInstance().level, d.hub))) {
            d.invalidate();
            return;
        }
        d.send(d.offer.ticket());
    }

    /// An order must never pay for panels the player has panned out of view.
    /// Reset even when this frame draws no workshop overlay (e.g. a dialog).
    static void frame(boolean complete) {
        if (job == null) return;
        // Preserve the previous rendered receipt for the HUD between Pre
        // and Post. ready() gates it on this frame’s own complete footprint.
        job.outside = !complete || !job.cornersVisible();
    }

    /// The section culling frustum is deliberately padded. A partly
    /// clipped panel can pass that test even when its outlet is off screen.
    /// Require all four real corners in the current visible projection.
    private boolean cornersVisible() {
        var camera = Minecraft.getInstance().gameRenderer.mainCamera();
        if (!camera.isInitialized()) return false;
        camera.getViewRotationProjectionMatrix(view);
        var eye = camera.position();
        for (var cell : preview) {
            var p = cell.pos();
            for (int i = 0; i < 4; i++) {
                float x = (float) (p.getX() - eye.x + ((i & 1) == 0 ? .015 : .985));
                float z = (float) (p.getZ() - eye.z + ((i & 2) == 0 ? .015 : .985));
                view.transform(sample.set(x, (float) (p.getY() - eye.y + LIP), z, 1));
                if (!sample.isFinite() || sample.w <= .01f
                        || Math.abs(sample.x) > sample.w || Math.abs(sample.y) > sample.w) return false;
            }
        }
        return true;
    }

    static void markShown() {
        if (job != null && !job.outside && job.sampled == job.offer && job.preview == WorkshopPlan.preview()) job.shown = job.sampled;
    }

    static List<Cell> tick(ClientLevel level) {
        var d = job;
        int age = ++d.clock - d.sent;
        if (d.placing && age > 120) {
            WorkshopPlan.clear();
            return List.of();
        }
        if (!d.onLayer()) {
            d.shown = null;
            return List.of();
        }
        if (!d.placing) {
            var current = CanopyPermit.survey(level, d.hub);
            if (current == null) {
                d.invalidate();
                return List.of();
            }
            if (d.plan == null || !current.equals(d.plan.base())) {
                d.invalidate();
                d.plan = RainLayout.route(current, d.cut);
            }
            if (age >= 3 && (d.request == 0 || age >= (d.offer == null ? 100 :
                    d.offer.issue() == CLEAR ? 78 : d.offer.issue() == EMPTY ? 95 : 20))) d.send(0);
        }
        if (d.sampled == d.offer && !d.preview.isEmpty()) return d.preview;
        var reply = d.sampled = d.offer;
        var cells = new ArrayList<Cell>();
        for (int i = 0; i < AREA; i++) if ((d.plan.additions() & 1 << i) != 0) {
            var p = d.at(i);
            var status = reply == null ? Status.PENDING : switch (reply.issue()) {
                case CLEAR -> Status.READY;
                case STOCK -> cells.size() >= d.plan.cost() - reply.missing() ? Status.MISSING : Status.PENDING;
                case RANGE -> Status.FAR;
                default -> Status.BLOCKED;
            };
            cells.add(new Cell(p, CanopyPermit.panel(d.plan.result().direction(i)), status));
        }
        return d.preview = List.copyOf(cells);
    }

    static Component title() {
        int side = job.cut.radius() * 2 + 1;
        return label("apron_title", side, side, WorkshopDock.Tool.PIN.cue());
    }

    static Component total() {
        var d = job;
        if (d.plan == null || d.sampled == null) return label("apron_check");
        if (d.sampled.issue() != CLEAR && d.sampled.issue() != STOCK && d.sampled.issue() != EMPTY)
            return label("apron_cost", d.plan.cost());
        int before = Integer.bitCount(d.plan.before() & ~d.sampled.shade());
        int after = Integer.bitCount(d.plan.after() & ~d.sampled.shade());
        return label("apron_bill", d.plan.cost(), before * RAIN_MB, after * RAIN_MB);
    }

    static Component hint() {
        var d = job;
        if (!d.onLayer()) return label("apron_layer", d.hub.getY());
        if (d.plan == null) return label("apron_missing");
        if (d.placing) return label("apron_work");
        if (d.sampled == null) return label("apron_check");
        var r = d.sampled;
        return switch (r.issue()) {
            case CLEAR -> d.outside ? label("apron_frame") : label("apron_ready", WorkshopDock.Tool.BEND.cue(),
                    WorkshopDock.Tool.BUILD.cue());
            case STOCK -> label("apron_short", r.missing());
            case EMPTY -> label("apron_complete");
            case SUPPORT -> label("apron_tank");
            default -> Component.translatable(r.issue().title());
        };
    }

    /// Draw one uninterrupted collector lip. Branch width encodes location
    /// only, never water: this view is a wiring preview, not a live rain pulse.
    static void tile(Cell cell, int rgb) {
        var center = Vec3.atBottomCenterOf(cell.pos()).add(0, LIP, 0);
        var side = cell.state().getValue(RainTroughBlock.FACING);
        var d = job;
        int i = index(cell.pos().getX() - d.hub.getX(), cell.pos().getZ() - d.hub.getZ());
        if (i < 0) return;
        boolean covered = d.sampled != null && (d.sampled.shade() & 1 << i) != 0;
        if (covered && cell.status() == Status.READY) rgb = 0xf4bf69;
        boolean focused = cell.pos().equals(WorkshopPicking.target());
        var rim = new AABB(.015, LIP - .045, .015, .985, LIP, .985).move(cell.pos());
        Gizmos.cuboid(rim, GizmoStyle.strokeAndFill((focused ? 0xff000000 : 0x54000000) | rgb,
                focused ? 2 : .7f, (focused ? 0x45000000 : 0x21000000) | rgb));
        boolean spine = d.cut.eastWest() ? z(i) == 0 && side.getAxis() == Direction.Axis.X
                : x(i) == 0 && side.getAxis() == Direction.Axis.Z;
        var finish = center.relative(side, .98);
        Gizmos.line(center, finish, 0x9911283e, spine ? 5 : 3).setAlwaysOnTop();
        Gizmos.line(center, finish, 0xe0000000 | rgb, spine ? 2.6f : 1.2f).setAlwaysOnTop();
        var tip = center.relative(side, .61);
        var leg = center.relative(side, .4);
        Gizmos.line(tip, leg.relative(side.getClockWise(), .115), 0xff000000 | rgb, 1.5f).setAlwaysOnTop();
        Gizmos.line(tip, leg.relative(side.getCounterClockWise(), .115), 0xff000000 | rgb, 1.5f).setAlwaysOnTop();
    }

    static void draw() {
        var d = job;
        if (d == null || !d.onLayer() || d.plan == null) return;
        var pos = Vec3.atBottomCenterOf(d.hub).add(0, LIP, 0);
        Gizmos.point(pos, 0xff183345, 11).setAlwaysOnTop();
        Gizmos.point(pos, 0xffffca7e, 7).setAlwaysOnTop();
        if (d.sampled != null && d.sampled.issue() != CLEAR && d.sampled.issue() != STOCK
                && d.sampled.issue() != EMPTY && d.sampled.issue() != EXPIRED) {
            var pin = d.sampled.pin();
            if (pin.getY() == d.hub.getY() && pin.closerThan(d.hub, 3)) {
                var p = Vec3.atBottomCenterOf(pin).add(0, LIP + .08, 0);
                Gizmos.line(p.add(-.32, 0, -.32), p.add(.32, 0, .32), 0xffff754b, 3).setAlwaysOnTop();
                Gizmos.line(p.add(.32, 0, -.32), p.add(-.32, 0, .32), 0xffff754b, 3).setAlwaysOnTop();
            }
        }
        int gaps = d.cut.skipped() | d.plan.isolated();
        while (gaps != 0) {
            int i = Integer.numberOfTrailingZeros(gaps);
            gaps &= gaps - 1;
            var p = d.at(i);
            if (((d.plan.base().occupied() | d.plan.base().fitted()) & 1 << i) != 0) continue;
            int color = (d.cut.skipped() & 1 << i) != 0 ? 0xccafcbd9 : 0xfffa8a67;
            var rim = new AABB(.15, LIP - .01, .15, .85, LIP, .85).move(p);
            Gizmos.cuboid(rim, GizmoStyle.stroke(color, p.equals(WorkshopPicking.target()) ? 2 : 1));
        }
    }
}
