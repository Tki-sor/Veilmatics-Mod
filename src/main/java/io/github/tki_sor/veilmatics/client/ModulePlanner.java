package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ModuleForecast;
import io.github.tki_sor.veilmatics.server.ModuleIssue;
import io.github.tki_sor.veilmatics.server.ModuleNet.Action;
import io.github.tki_sor.veilmatics.server.ModuleNet.Report;
import io.github.tki_sor.veilmatics.server.ModuleNet.Request;
import io.github.tki_sor.veilmatics.server.ModuleShelf;
import io.github.tki_sor.veilmatics.server.ModuleTrial;
import io.github.tki_sor.veilmatics.simulation.ModuleSpan;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import org.jspecify.annotations.Nullable;

/// Two distinct gestures: cut a drawing from the current work plane, then pin
/// a copy. Changing either plane or cursor cannot spend inventory. Each build
/// needs an explicit tap after a matching server survey was actually drawn.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class ModulePlanner {
    private static @Nullable ModulePlanner desk;
    private static int serial;
    private static final Rotation[] TURNS = Rotation.values();

    private final ClientLevel level;
    private @Nullable Request waiting;
    private int age, sent = -99, reviewed = -99;
    private boolean dragging, folded, kits;
    private double dragX, dragY;
    @Nullable BlockPos origin, pointer, pinned;
    @Nullable Report source, review, shown;
    private ModuleForecast.@Nullable Bottleneck highlight;
    @Nullable ModuleIssue notice;
    @Nullable BlockPos problem;
    int turns, gap = 1, built;
    Direction repeat = Direction.SOUTH;

    private ModulePlanner(ClientLevel level) {
        this.level = level;
    }

    @SubscribeEvent
    static void register(RegisterClientPayloadHandlersEvent event) {
        event.register(io.github.tki_sor.veilmatics.server.ModuleService.Quote.TYPE, (reply, context) -> {
            if (Minecraft.getInstance().gui.screen() instanceof ModuleServiceScreen work) work.receive(reply);
        });
        event.register(ModuleShelf.Index.TYPE, (reply, context) -> {
            if (Minecraft.getInstance().gui.screen() instanceof ModuleShelfScreen shelf) shelf.receive(reply);
        });
        event.register(io.github.tki_sor.veilmatics.server.ModuleRace.Sheet.TYPE, (report, context) -> {
            if (Minecraft.getInstance().gui.screen() instanceof ModuleRaceScreen dial) dial.receive(report);
        });
        event.register(ModuleTrial.Log.TYPE, (report, context) -> {
            if (Minecraft.getInstance().gui.screen() instanceof ModuleTrialScreen book) book.receive(report);
        });
        event.register(Report.TYPE, (report, context) -> {
            var m = current();
            if (m != null) m.receive(report);
        });
    }

    public static boolean active() { return current() != null; }

    static @Nullable ModulePlanner current() {
        return desk != null && desk.level == Minecraft.getInstance().level
                && CameraController.planning() ? desk : null;
    }

    static Component text(String id, Object... args) {
        return Component.translatable("module.veilmatics." + id, args);
    }

    static void toggle() {
        var mc = Minecraft.getInstance();
        if (!WorkshopDock.visible()) return;
        if (active()) { close(); return; }
        if (WorkshopPlan.anchorCount() > 0 || WorkshopPlan.confirmed() || WorkshopPlan.running() || PlacementAck.pending()) {
            mc.player.sendOverlayMessage(text("finish_path"));
            return;
        }
        if (!CameraController.planning()) CameraController.togglePlan(mc.player.position(), mc.level);
        WorkshopMode.interrupt(mc);
        WorkshopDock.stopPinning();
        WorkshopPlan.clear();
        WorkshopTarget.clear();
        desk = new ModulePlanner(mc.level);
    }

    static void reset() {
        desk = null;
    }

    static void close() {
        if (desk != null && desk.level == Minecraft.getInstance().level && Minecraft.getInstance().getConnection() != null)
            desk.request(Action.RELEASE, BlockPos.ZERO, BlockPos.ZERO);
        reset();
    }

    static void tick() {
        var m = current();
        if (m == null) {
            if (desk != null) close();
            return;
        }
        m.age++;
        if (Minecraft.getInstance().gui.screen() instanceof ModuleServiceScreen) return;
        if (!WorkshopDock.visible() || !CameraController.projectionReady()) {
            m.dragging = false;
            m.shown = null;
            return;
        }
        if (CameraController.worldPointer()) {
            BlockPos p = WorkshopPicking.target();
            if (p != null) m.point(p);
        }
        if (m.waiting != null && m.age - m.sent > (m.busy() ? 160 : 40)) {
            if (m.waiting.action() == Action.BUILD.ordinal()) {
                // Never re-send a build because of a slow response. The player
                // must read the site again after inspecting the result.
                m.review = m.shown = null;
                m.notice = ModuleIssue.CHANGED;
            }
            m.waiting = null;
        }
        var p = m.anchor();
        if (m.source != null && p != null && m.waiting == null && m.age - m.sent >= 5
                && (!m.fresh() || m.age - m.reviewed >= 40))
            m.request(Action.REVIEW, p, p);
    }

    private void point(BlockPos p) {
        if (!p.equals(pointer)) {
            pointer = p;
            if (pinned == null && !busy()) invalidate();
        }
    }

    /// Filed sheets restore the stencil, never an old site's pin or price.
    boolean recall(Report report, ModuleShelf.Binding layout) {
        if (current() != this || busy() || report.action() != Action.CAPTURE || report.issue() != ModuleIssue.CLEAR
                || report.cells().isEmpty() || report.ticket() <= 0) return false;
        waiting = null;
        pinned = origin = last = null;
        dragging = false;
        highlight = null;
        source = report;
        kits = false;
        turns = layout.turns();
        gap = layout.gap();
        repeat = layout.repeat();
        built = 0;
        invalidate();
        ModuleHud.firstPage();
        return true;
    }

    boolean serviceable(Report cut) {
        return current() == this && !busy() && origin != null && cut == source;
    }

    boolean kits() { return kits; }

    /// No file preference or global default. A new cut or recall is always
    /// loose stock only. Switching the policy invalidates any previous quote.
    void toggleKits(Report cut) {
        if (current() != this || busy() || cut != source || cut.creative()) return;
        kits = !kits;
        waiting = null;
        invalidate();
    }

    void prepareService() {
        waiting = null;
        invalidate();
    }

    void completeService(Report cut) {
        if (source == cut) restart();
    }

    void highlight(ModuleForecast.@Nullable Bottleneck line) {
        if (source == null || line != null && !source.limits().containsAll(line.stations())) return;
        highlight = line;
    }

    ModuleForecast.@Nullable Bottleneck highlight() { return highlight; }

    private void invalidate() {
        receipt = null;
        review = shown = null;
        problem = null;
        notice = null;
    }

    @Nullable BlockPos anchor() { return pinned != null ? pinned : pointer; }
    Rotation turn() { return TURNS[turns]; }

    boolean busy() {
        return waiting != null && waiting.action() != Action.REVIEW.ordinal();
    }

    private boolean fresh() {
        return review != null && review.turns() == turns && review.pin().equals(anchor());
    }

    boolean canBuild() {
        return pinned != null && fresh() && review == shown && review.issue() == ModuleIssue.CLEAR
                && waiting == null && age - reviewed <= 80 && CameraController.projectionReady()
                && WorkshopDock.visible();
    }

    private static int next() {
        if (++serial <= 0) serial = 1;
        return serial;
    }

    private void request(Action action, BlockPos p, BlockPos q) {
        var req = new Request(next(), action.ordinal(), source == null ? 0L : source.ticket(),
                action == Action.BUILD ? review.sequence() : 0, turns, p, q,
                kits && (action == Action.REVIEW || action == Action.BUILD));
        waiting = req;
        sent = age;
        ClientPacketDistributor.sendToServer(req);
    }

    private void receive(Report report) {
        var req = waiting;
        if (req == null || report.sequence() != req.sequence() || req.action() != report.action().ordinal()
                || !req.pin().equals(report.pin()) || req.turns() != report.turns()) return;
        waiting = null;
        if (report.action() == Action.CAPTURE) {
            if (report.issue() == ModuleIssue.CLEAR && !report.cells().isEmpty()) {
                highlight = null;
                source = report;
                kits = false;
                invalidate();
                turns = 0;
                pinned = null;
                ModuleHud.firstPage();
            } else {
                problem = report.problem();
                notice = report.issue();
            }
            return;
        }
        if (source == null || source.ticket() != req.ticket() || req.ticket() != report.ticket()) return;
        if (report.issue() == ModuleIssue.EXPIRED) {
            restart();
            notice = ModuleIssue.EXPIRED;
            return;
        }
        if (report.action() == Action.REVIEW && (turns != report.turns() || !report.pin().equals(anchor()))) return;
        if (report.action() == Action.BUILD && report.issue() == ModuleIssue.CLEAR) {
            built++;
            last = report.pin();
            pinned = nextPin();
            invalidate();
            receipt = report;
            signedAt = age;
            return;
        }
        review = report;
        shown = null;
        reviewed = age;
        notice = null;
        problem = report.issue() == ModuleIssue.CLEAR ? null : report.problem();
    }

    private @Nullable BlockPos last;
    private @Nullable Report receipt;
    private int signedAt;

    /// A successfully built bay must not immediately flash red merely
    /// because the automatic next bay is blocked. A ready next stamp and
    /// every manual edit take precedence; no approval is ever carried over.
    @Nullable Report receipt() {
        if (receipt != null && (age-signedAt >= 32 || review != null && review.issue() == ModuleIssue.CLEAR))
            receipt = null;
        return receipt;
    }

    boolean repeating() { return last != null && pinned != null; }

    private BlockPos nextPin() {
        var span = source.span().turn(turns);
        int step = repeat.getAxis() == Direction.Axis.X ? span.width() : span.depth();
        return last.relative(repeat, step + gap);
    }

    void pitch(int adjust) {
        if (busy() || source == null) return;
        gap = Math.clamp(gap + adjust, 0, 32);
        if (last != null) {
            pinned = nextPin();
            invalidate();
        }
    }

    void side() {
        if (busy() || source == null) return;
        repeat = repeat.getClockWise();
        pitch(0);
    }

    void rotate() {
        if (busy() || source == null) return;
        turns = (turns + 1) & 3;
        if (last != null) pinned = nextPin();
        invalidate();
    }

    private void restart() {
        if (source != null) request(Action.RELEASE, BlockPos.ZERO, BlockPos.ZERO);
        waiting = null;
        origin = pinned = last = null;
        turns = built = 0;
        source = null;
        kits = false;
        highlight = null;
        dragging = false;
        invalidate();
        ModuleHud.firstPage();
    }

    void back() {
        if (busy()) return;
        if (highlight != null) { highlight = null; return; }
        if (pinned != null) {
            pinned = last = null;
            invalidate();
        } else if (origin != null || source != null) restart();
        else close();
    }

    void pin() {
        if (busy() || pointer == null) return;
        if (source != null) {
            last = null;
            if (!pointer.equals(anchor())) invalidate();
            pinned = pointer;
        } else if (origin == null) {
            origin = pointer;
            invalidate();
        } else {
            if (!ModuleSpan.allowed((long)pointer.getX() - origin.getX(), (long)pointer.getY() - origin.getY(),
                    (long)pointer.getZ() - origin.getZ())) {
                notice = ModuleIssue.SIZE;
                problem = pointer;
                return;
            }
            request(Action.CAPTURE, origin, pointer);
        }
    }

    void build() {
        if (!canBuild()) return;
        request(Action.BUILD, pinned, pinned);
        shown = null;
    }

    static void keys(boolean clear, boolean back, boolean pin, boolean rotate, boolean less, boolean more, boolean build) {
        var m = current();
        if (m == null || !WorkshopDock.visible() || CameraController.orbiting()) return;
        if (clear) { close(); return; }
        if (back) { m.back(); return; }
        if (less != more) m.pitch(more ? 1 : -1);
        if (rotate) m.rotate();
        else if (pin && CameraController.projectionReady()) m.pin();
        else if (build) m.build();
    }

    /// A tap marks one corner. A drag marks both without needing a second tap;
    /// for vertical cuts, tap once, change the Y plane, then tap the opposite corner.
    public static void mouse(boolean left, boolean release) {
        var m = current();
        if (m == null) return;
        if (left && release) ModuleHud.release();
        boolean drag = m.dragging;
        // Projection and picking must agree for the entire gesture, including
        // a release arriving before the first frame with the tools folded.
        try {
            if (!WorkshopDock.visible() || !CameraController.worldPointer() || !CameraController.projectionReady()
                    || CameraController.orbiting() || m.busy()) return;
            if (!left) { if (!release) m.back(); return; }
            WorkshopPicking.update(Minecraft.getInstance());
            var p = WorkshopPicking.target();
            if (p == null) return;
            m.point(p);
            if (!release) {
                m.dragging = m.origin == null && m.source == null;
                m.dragX = CameraController.cursorX();
                m.dragY = CameraController.cursorY();
                m.folded = false;
                m.pin();
            } else if (drag && !p.equals(m.origin)) m.pin();
        } finally {
            if (release || !left) m.dragging = false;
        }
    }

    /// Once a world drag has travelled four GUI pixels, keep the module
    /// tools out of its way even if the player doubles back to adjust.
    static boolean measuring() {
        var m = current();
        if (m == null || !m.dragging || m.origin == null || m.source != null) return false;
        if (!m.folded) {
            double dx = CameraController.cursorX() - m.dragX;
            double dy = CameraController.cursorY() - m.dragY;
            m.folded = dx*dx + dy*dy >= 16.0;
        }
        return m.folded;
    }
}
