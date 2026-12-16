package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.server.ModuleIssue.CLEAR;
import static io.github.tki_sor.veilmatics.simulation.OverheadTravel.MAX_SPAN;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.WorkshopPlan.Cell;
import io.github.tki_sor.veilmatics.client.WorkshopPlan.Status;
import io.github.tki_sor.veilmatics.server.ModuleIssue;
import io.github.tki_sor.veilmatics.server.RunwayPermit;
import io.github.tki_sor.veilmatics.server.RunwayPermit.Ask;
import io.github.tki_sor.veilmatics.server.RunwayPermit.Line;
import io.github.tki_sor.veilmatics.server.RunwayPermit.Reply;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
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
import org.jspecify.annotations.Nullable;

/// A crane has a fixed orientation and is not a polyline. Aim along its
/// shaft to choose an extension, without pinning or paying for the old rails.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class RunwayDraft {
    private static int serial;
    private static @Nullable RunwayDraft job;

    private final Line line;
    private int end;
    private boolean pinned, placing;
    private int request, since, clock, sent = -10;
    private @Nullable Reply offer, sampled, shown;

    private RunwayDraft(Line line) {
        this.line = line;
        end = line.built();
    }

    @SubscribeEvent static void register(RegisterClientPayloadHandlersEvent event) {
        event.register(Reply.TYPE, (answer, context) -> {
            var draft = job;
            if (draft == null || draft.request != answer.id()) return;
            if (draft.placing && answer.issue() == CLEAR) {
                WorkshopPlan.completed(draft.end - draft.line.built());
                return;
            }
            draft.placing = false;
            draft.offer = answer;
            draft.shown = null;
        });
    }

    static boolean active() { return job != null; }
    static boolean submitted() { return job != null && job.placing; }
    static boolean editable() { return job != null && !job.placing && CameraController.layer() == job.line.motor().getY(); }
    static boolean locked() { return job != null && job.pinned; }
    static void cancel() { job = null; }

    static boolean start(ClientLevel level, BlockPos pos) {
        if (!RunwayPermit.rail(Minecraft.getInstance().player.getMainHandItem())) return false;
        var line = RunwayPermit.locate(level, pos);
        if (line == null) return false;
        job = new RunwayDraft(line);
        return true;
    }

    static void latch(BlockPos pos) {
        var draft = job;
        if (!editable()) return;
        if (!draft.pinned) {
            draft.aim(pos);
            if (!draft.valid()) return;
        }
        draft.pinned = !draft.pinned;
        draft.shown = null;
    }

    static void undo() {
        if (job.pinned && !job.placing) job.pinned = false;
        else WorkshopPlan.clear();
    }

    private int projection(@Nullable BlockPos pos) {
        if (pos == null || pos.getY() != line.motor().getY()) return line.built();
        int span = line.span(pos);
        // Allow the ruler to snap laterally, but never extend off-screen
        // from a pointer across a different aisle.
        return line.at(span).distManhattan(pos) <= 1 ? span : line.built();
    }

    private void aim(@Nullable BlockPos pos) {
        if (pinned || placing || !CameraController.worldPointer()) return;
        int length = projection(pos);
        if (end == length) return;
        end = length;
        request = since = 0;
        shown = offer = null;
    }

    private boolean valid() {
        return end > line.built() && end <= MAX_SPAN && CameraController.layer() == line.motor().getY();
    }

    private void send(long ticket) {
        request = ++serial;
        if (request == 0) request = ++serial;
        sent = clock;
        placing = ticket != 0;
        shown = offer = null;
        ClientPacketDistributor.sendToServer(new Ask(request, line.motor(), line.at(end), line.built(), ticket));
    }

    /// Enter may confirm the live world endpoint. A dock click needs the pinned one.
    static @Nullable Object quote() { return locked() && ready() ? job.shown : null; }

    static boolean ready() {
        var draft = job;
        return draft != null && !draft.placing && draft.valid() && draft.shown != null
                && draft.shown == draft.offer && draft.offer.issue() == CLEAR && draft.offer.ticket() != 0
                && (draft.pinned || CameraController.worldPointer());
    }

    static void confirm(@Nullable BlockPos pos) {
        if (!ready() || !job.pinned && job.projection(pos) != job.end) return;
        job.send(job.offer.ticket());
    }

    /// Mark only the reply sampled into the cells that the renderer actually
    /// submitted; a newer network reply is not a displayed quotation.
    static void markShown() {
        if (job != null && job.sampled == job.offer) job.shown = job.sampled;
    }

    static List<Cell> tick(ClientLevel level, @Nullable BlockPos pos) {
        var draft = job;
        draft.clock++;
        draft.aim(pos);
        int age = draft.clock - draft.sent;
        if (draft.placing && age > 120) {
            WorkshopPlan.clear();
            return List.of();
        }
        if (!draft.valid()) return List.of();
        if (!draft.placing && ++draft.since >= 2 && age >= 3 && (draft.request == 0
                || age >= (draft.offer == null ? 100 : draft.offer.issue() == CLEAR ? 78 : 15))) draft.send(0);
        var reply = draft.sampled = draft.offer;
        var path = new ArrayList<Cell>();
        for (int step = draft.line.built() + 1; step <= draft.end; step++) {
            var p = draft.line.at(step);
            var status = reply == null ? Status.PENDING : switch (reply.issue()) {
                case CLEAR -> Status.READY;
                case RANGE -> Status.FAR;
                case STOCK -> step + reply.missing() > draft.end ? Status.MISSING : Status.BUILT;
                default -> p.equals(reply.pin()) || p.below().equals(reply.pin()) ? Status.BLOCKED : Status.BUILT;
            };
            path.add(new Cell(p, draft.line.shape(level, step, draft.end), status));
        }
        return List.copyOf(path);
    }

    static Component title() {
        if (!locked() && WorkshopDock.pinning()) return WorkshopDock.label("beam_click",
                job.line.built(), Math.clamp(job.end, job.line.built(), MAX_SPAN));
        return WorkshopDock.label(locked() ? "beam_hold" : "beam", job.line.built(),
                Math.clamp(job.end, job.line.built(), MAX_SPAN), WorkshopDock.Tool.PIN.cue());
    }

    static Component hint() {
        var draft = job;
        if (draft.placing) return WorkshopDock.label("beam_work");
        if (CameraController.layer() != draft.line.motor().getY())
            return WorkshopDock.label("beam_level", draft.line.motor().getY());
        if (draft.end > MAX_SPAN || draft.line.built() == MAX_SPAN) return WorkshopDock.label("beam_max", MAX_SPAN);
        if (!draft.valid()) return WorkshopDock.label("beam_aim");
        var reply = draft.sampled;
        if (reply == null) return WorkshopDock.label("beam_check");
        if (reply.issue() == CLEAR && !draft.pinned
                && (ClientEntry.CONFIRM.isUnbound() || !CameraController.worldPointer()))
            return WorkshopDock.label("beam_fix", WorkshopDock.Tool.PIN.cue());
        return switch (reply.issue()) {
            case CLEAR -> WorkshopDock.label("beam_ready", WorkshopDock.Tool.BUILD.cue(),
                    draft.end - draft.line.built());
            case STOCK -> WorkshopDock.label("beam_short", reply.missing());
            case SUPPORT -> WorkshopDock.label("beam_blocked");
            case CROSSED -> WorkshopDock.label("beam_cross");
            case CHANGED -> WorkshopDock.label("beam_park");
            default -> Component.translatable(reply.issue().title());
        };
    }

    /// A brass rule above the running surface, with metre marks over the
    /// reused section and a hanging clearance gauge on the new buffer end.
    static void draw() {
        var draft = job;
        if (draft == null || CameraController.layer() != draft.line.motor().getY()) return;
        var line = draft.line;
        var front = line.front();
        var across = front.getClockWise();
        var start = Vec3.atCenterOf(line.motor()).add(0, .72, 0);
        int length = Math.clamp(draft.end, line.built(), MAX_SPAN);
        var finish = start.relative(front, length);
        var seam = start.relative(front, line.built());
        int steel = 0xffa7c2d3;
        int ink = draft.pinned ? 0xffffc16b : 0xff74f6e0;
        if (length > 0) Gizmos.line(start, finish, 0xcc102432, 4).setAlwaysOnTop();
        if (line.built() > 0) Gizmos.line(start, seam, steel, 1.6f).setAlwaysOnTop();
        if (length > line.built()) Gizmos.line(seam, finish, ink, 1.8f).setAlwaysOnTop();
        for (int i = 0; i <= length; i++) {
            var p = start.relative(front, i);
            double wing = i == line.built() || i == length || i % 3 == 0 ? .21 : .09;
            Gizmos.line(p.relative(across, -wing), p.relative(across, wing),
                    i > line.built() ? ink : steel, 2).setAlwaysOnTop();
        }
        if (length == line.built()) Gizmos.arrow(seam, seam.relative(front, .77), ink, 2).setAlwaysOnTop();
        else {
            var end = line.at(length);
            var base = new AABB(.18, -.99, .18, .82, -.95, .82).move(end);
            Gizmos.cuboid(base, GizmoStyle.strokeAndFill(ink, 1.2f, 0x2277e8d4));
            for (int sign : new int[]{-1, 1}) {
                var pin = finish.relative(across, .27 * sign);
                Gizmos.line(pin.add(0, -.45, 0), pin.add(0, -2.18, 0), ink, 1.3f);
            }
        }
        var mark = draft.sampled;
        if (draft.valid() && mark != null && mark.issue() != CLEAR && mark.issue() != ModuleIssue.STOCK)
            Gizmos.cuboid(mark.pin(), GizmoStyle.strokeAndFill(0xffff6357, 1.8f, 0x30dd4832)).setAlwaysOnTop();
    }
}
