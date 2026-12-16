package io.github.tki_sor.veilmatics.client;

import static io.github.tki_sor.veilmatics.server.BeltTurn.Fault.*;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.WorkshopPlan.Cell;
import io.github.tki_sor.veilmatics.client.WorkshopPlan.Status;
import io.github.tki_sor.veilmatics.server.BeltLayout;
import io.github.tki_sor.veilmatics.server.BeltTurn;
import io.github.tki_sor.veilmatics.server.BeltTurn.Fault;
import io.github.tki_sor.veilmatics.server.BeltTurn.Route;
import io.github.tki_sor.veilmatics.server.BeltTurnPermit;
import io.github.tki_sor.veilmatics.server.BeltTurnPermit.Ask;
import io.github.tki_sor.veilmatics.server.BeltTurnPermit.Reply;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

/// The retrofit never shares the normal construction queue. A quote only
/// describes one frozen, already installed span. Once a change is seen, a new
/// explicit survey is required, even if the same belt later comes back.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class BeltTurnDraft {
    private static @Nullable BeltTurnDraft current;
    private static int serial;

    private final Route run;
    private final int high, originalLayer;
    private final ClientLevel world;
    private boolean lifted;
    private int request, age;
    private boolean placing, visible;
    private @Nullable Reply sampled, shown;
    private Reply response;
    private List<Cell> drawing = List.of();

    private BeltTurnDraft(ClientLevel world, Route run) {
        this.world = world;
        this.run = run;
        originalLayer = CameraController.layer();
        high = run.high();
        response = new Reply(0, run.reversible() ? WAIT : run.fault(), run.spot(), 0);
    }

    @SubscribeEvent public static void register(RegisterClientPayloadHandlersEvent event) {
        event.register(Reply.TYPE, (reply, ctx) -> {
            var d = current;
            if (d == null || d.request != reply.id()) return;
            if (d.placing && reply.fault() == READY) {
                WorkshopPlan.clear();
                WorkshopPlan.sign(WorkshopDock.label("turned", d.run.before().size()));
                return;
            }
            d.placing = false;
            d.shown = null;
            d.response = reply;
        });
    }

    static boolean active() { return current != null; }
    static boolean submitted() { return current != null && current.placing; }
    static void cancel() {
        var d = current;
        current = null;
        // Return to the floor where inspection began. A deliberate change
        // of cut height by the operator always takes priority.
        if (d != null && d.lifted && Minecraft.getInstance().level == d.world
                && CameraController.layer() == d.high)
            CameraController.scrollLayer(d.originalLayer - d.high, d.world);
    }

    static void start(ClientLevel level, BlockPos focus) {
        var d = new BeltTurnDraft(level, BeltTurn.survey(level, focus));
        current = d;
        if (!d.run.reversible()) return;
        // Raise the cut only if needed. Never hide a grade or an upper run.
        d.lifted = d.originalLayer < d.high;
        if (d.lifted) CameraController.scrollLayer(d.high - d.originalLayer, level);
        d.send(0);
    }

    private void send(long token) {
        request = ++serial;
        age = 0;
        placing = token != 0;
        shown = null;
        var before = run.before();
        ClientPacketDistributor.sendToServer(new Ask(request, before.getFirst().pos(),
                BeltLayout.encode(before), run.docks(), token));
    }

    static @Nullable Object quote() { return ready() ? current.shown : null; }

    static boolean ready() {
        var d = current;
        return d != null && d.visible && !d.placing && d.run.reversible()
                && d.response.fault() == READY && d.response.token() != 0
                && d.response == d.shown && d.drawing == WorkshopPlan.preview()
                && CameraController.layer() >= d.high;
    }

    static void confirm() {
        if (ready()) current.send(current.response.token());
    }

    static void frame(boolean visible) {
        if (current != null) current.visible = visible;
    }

    static void markShown() {
        var d = current;
        if (d != null && d.visible && d.drawing == WorkshopPlan.preview())
            d.shown = d.sampled;
    }

    private void invalidate(Fault fault, BlockPos pos) {
        request = 0;
        shown = null;
        response = new Reply(0, fault, pos, 0);
    }

    static List<Cell> tick(ClientLevel level) {
        var d = current;
        if (d.lifted && CameraController.layer() != d.high) d.lifted = false;
        if (++d.age > 120 && d.placing) {
            WorkshopPlan.clear();
            return List.of();
        }
        if (!d.placing && d.run.reversible() && (d.response.fault() == READY || d.response.fault() == WAIT)) {
            if (d.response.fault() == WAIT && d.response.id() == d.request && d.age >= 4)
                d.send(0);
            if (d.age >= BeltTurnPermit.LIFETIME || d.response.fault() == WAIT && d.age > 100) {
                d.invalidate(STALE, d.run.spot());
            } else for (var old : d.run.before()) {
                if (!BeltLayout.present(level, old.pos()) || level.getBlockState(old.pos()) != old.state()) {
                    d.invalidate(STALE, old.pos());
                    break;
                }
            }
        }
        if (d.sampled != d.response) {
            d.sampled = d.response;
            var fault = d.response.fault();
            var spot = d.response.spot();
            if (!d.run.reversible()) {
                var at = BeltLayout.present(level, spot) ? level.getBlockState(spot) : null;
                d.drawing = at != null && at.is(ContentRegistry.BELT.get())
                        ? List.of(new Cell(spot, at, Status.BLOCKED)) : List.of();
            } else {
                d.drawing = d.run.after().stream().map(step -> new Cell(step.pos(), step.state(),
                        fault == READY ? Status.READY : fault != WAIT && step.pos().equals(spot)
                        ? Status.BLOCKED : Status.PENDING)).toList();
                if (fault == READY) BeltDrawing.rehearse(d.run.after(), level.getGameTime());
                else BeltDrawing.clear();
            }
        }
        return CameraController.layer() < d.high && d.run.reversible() ? List.of() : d.drawing;
    }

    static boolean store(boolean inlet) {
        return (current.run.docks() & (inlet ? 2 : 1)) != 0;
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("belt.veilmatics.rewind_" + key, args);
    }

    static Component problem() {
        var f = current.response.fault();
        return f == LONG ? text("long", BeltTurn.LIMIT) : text(f.name().toLowerCase(Locale.ROOT));
    }

    static Component title() {
        var d = current;
        if (!d.run.reversible()) return text("inspect");
        return text("count", d.run.before().size(), d.run.upgrades());
    }

    static Component total() {
        var d = current;
        var reply = d.response;
        if (reply.fault() != READY && reply.fault() != WAIT) {
            var p = reply.spot();
            return text("position", p.getX(), p.getY(), p.getZ());
        }
        return text(switch (d.run.docks()) {
            case 1 -> "now_out";
            case 2 -> "now_in";
            case 3 -> "swap";
            default -> "keep";
        });
    }

    static Component hint() {
        var d = current;
        if (d.placing) return text("working");
        if (d.response.fault() != READY) return problem();
        if (CameraController.layer() < d.high) return text("layer", d.high);
        if (!d.visible) return text("frame");
        return text("apply", WorkshopDock.Tool.BUILD.cue(),
                WorkshopDock.Tool.CANCEL.cue());
    }
}
