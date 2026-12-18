package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.server.ModuleForecast;
import io.github.tki_sor.veilmatics.server.ModuleIssue;
import io.github.tki_sor.veilmatics.server.ModuleNet.Action;
import io.github.tki_sor.veilmatics.server.ModuleNet.Report;
import io.github.tki_sor.veilmatics.server.ModuleNet.Request;
import io.github.tki_sor.veilmatics.server.ModuleShelf;
import io.github.tki_sor.veilmatics.server.ModuleTrial;
import io.github.tki_sor.veilmatics.server.TransportBlock;
import io.github.tki_sor.veilmatics.server.VoxelPlantBlock;
import io.github.tki_sor.veilmatics.simulation.ModulePlot;
import io.github.tki_sor.veilmatics.simulation.ModuleRow;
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
    final ConduitGhost services = new ConduitGhost();
    final EtchPlacementGhost.Survey etchFigure = new EtchPlacementGhost.Survey();
    byte[] deckContacts = new byte[0];
    private ModuleForecast.@Nullable Bottleneck highlight;
    @Nullable ModuleIssue notice;
    @Nullable BlockPos problem;
    @Nullable Direction faultFlow;
    int turns, gap = 1, copies = 1, built;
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
        if (m.waiting != null && (m.waiting.action() == Action.CAPTURE.ordinal()
                || m.waiting.action() == Action.CAPTURE_PLANT.ordinal() || m.waiting.action() == Action.REFLECT.ordinal()) && m.age-m.sent > 160) {
            // A lost replacement receipt makes both tickets ambiguous.
            m.restart();
            m.notice = ModuleIssue.EXPIRED;
        }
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
        var p = m.quotePin();
        if (m.source != null && p != null && m.validRow() && m.waiting == null && m.age - m.sent >= 5
                && (!m.fresh() || m.age - m.reviewed >= 40))
            m.request(Action.REVIEW, p, p);
    }

    private void point(BlockPos p) {
        if (!p.equals(pointer)) {
            pointer = p;
            if (pinned == null && !busy()) invalidate();
        }
    }

    /// Save the part that the cursor follows, not the location where it stood.
    int bookmark() {
        return source == null || pivot < 0 ? -1 : new ModulePlot(source.span(),turns).address(key());
    }

    /// Filed sheets restore the stencil, never an old site's pin or price.
    boolean recall(Report report, ModuleShelf.Binding layout) {
        if (current() != this || busy() || report.action() != Action.CAPTURE || report.issue() != ModuleIssue.CLEAR
                || report.cells().isEmpty() || report.ticket() <= 0) return false;
        int next = -1;
        if (layout.anchor() >= 0) {
            int key = new ModulePlot(report.span(),layout.turns()).resolve(layout.anchor());
            for (int i = 0; i < report.cells().size(); i++) {
                if (report.cells().get(i).key() == key) {
                    next = i;
                    break;
                }
            }
            if (next < 0) return false;
        }
        waiting = null;
        pinned = origin = last = null;
        pivot = next;
        dragging = false;
        peg = -1;
        highlight = null;
        source = report;
        deckContacts = report.deckContacts();
        kits = false;
        turns = layout.turns();
        gap = layout.gap();
        repeat = layout.repeat();
        copies = 1;
        built = 0;
        invalidate();
        ModuleHud.firstPage();
        return true;
    }

    boolean serviceable(Report cut) {
        return current() == this && !busy() && origin != null && cut == source;
    }

    boolean mayNarrow(Report cut) {
        return serviceable(cut) && cut.action()!=Action.CAPTURE_PLANT && built == 0 && cut.span().height() > 1;
    }

    /// Resurvey selected floors at the original site. It is not possible
    /// to cut an archived sheet without its original structures, nor can
    /// an existing placement change the reference bill for its test run.
    void narrow(Report cut, int bottom, int top) {
        if (!mayNarrow(cut)) return;
        var plot = new ModulePlot(cut.span(),0);
        var ends = plot.cut(bottom,top);
        if (!plot.narrower(ends.start(),ends.end())) return;
        waiting = null;
        invalidate();
        request(Action.CAPTURE,origin.offset(0,ends.start(),0),
                origin.offset(cut.span().x(),ends.end(),cut.span().z()));
    }

    /// A peg in the old bay stays on that block. A peg in the preview
    /// follows the chosen part through later turns and repeat placements.
    private int peg = -1, pegBay;
    private boolean surveyPeg;

    int peg() { return peg; }
    boolean sourcePeg() { return peg >= 0 && surveyPeg; }
    void peg(Report cut, int index, boolean original, BlockPos site) {
        if (cut != source || index < 0 || index >= cut.cells().size()) return;
        surveyPeg = original && origin != null;
        peg = index;
        var start = anchor();
        pegBay = surveyPeg || start == null || copies == 1 ? 0 : start.distManhattan(site) / stride().distManhattan(BlockPos.ZERO);
        highlight = null;
        receipt = null;
    }

    @Nullable BlockPos pegged() {
        var at = surveyPeg ? origin : anchor();
        if (peg < 0 || at == null || source == null || peg >= source.cells().size()) return null;
        if (!surveyPeg && pegBay > 0 && copies > 1)
            at = at.relative(repeat, Math.min(pegBay, copies - 1) * stride().distManhattan(BlockPos.ZERO));
        var ink = source.cells().get(peg);
        return at.offset(ink.offset(source.span(),surveyPeg ? Rotation.NONE : turn()));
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
        if (line != null) peg = -1;
        highlight = line;
    }

    ModuleForecast.@Nullable Bottleneck highlight() { return highlight; }

    private void invalidate() {
        receipt = null;
        review = shown = null;
        problem = null;
        notice = null;
    }

    /// Picking the output crate as the reference lets a line snap to
    /// the floor under a crane. Keep the actual pin at the original corner
    /// in every request, and reprice before a changed pin can be built.
    private int pivot = -1;
    private int placedTurns;

    int pivot() { return pivot; }

    boolean pivot(Report cut, int index) {
        if (current() != this || busy() || source != cut || index < 0 || index >= cut.cells().size()) return false;
        pivot = pivot == index ? -1 : index;
        peg = -1;
        highlight = null;
        waiting = null;
        if (repeating()) pinned = nextPin();
        invalidate();
        return true;
    }

    /// A layer resurvey can renumber cells and move the source corner
    /// vertically. Follow a retained machine, not its former list index.
    private int retainedPivot(Report next) {
        if (pivot < 0 || origin == null || source == null) return -1;
        var old = source.cells().get(pivot);
        var at = origin.offset(old.offset(source.span(),Rotation.NONE)).subtract(next.pin());
        if (!next.span().contains(at.getX(),at.getY(),at.getZ())) return -1;
        int key = next.span().pack(at.getX(),at.getY(),at.getZ());
        for (int i = 0; i < next.cells().size(); i++) {
            var ink = next.cells().get(i);
            if (ink.key() == key && ink.shape().is(old.shape().getBlock())) return i;
        }
        return -1;
    }

    private int key() { return pivot < 0 ? -1 : source.cells().get(pivot).key(); }

    BlockPos pivotOffset() {
        if (pivot < 0) return BlockPos.ZERO;
        return source.cells().get(pivot).offset(source.span(),turn());
    }

    @Nullable BlockPos anchor() {
        if (pinned != null) return pinned;
        if (source == null && waiting != null && (waiting.action() == Action.CAPTURE.ordinal()
                || waiting.action() == Action.CAPTURE_PLANT.ordinal()))
            return waiting.corner();
        return pointer == null || pivot < 0 ? pointer : pointer.subtract(pivotOffset());
    }
    Rotation turn() { return TURNS[turns]; }

    boolean busy() {
        return waiting != null && waiting.action() != Action.REVIEW.ordinal();
    }

    private boolean alongX() {
        return (repeat.getStepX() != 0) == ((turns & 1) == 0);
    }

    ModuleRow row() {
        return copies == 1 ? ModuleRow.SINGLE : new ModuleRow(copies, gap, alongX());
    }

    boolean spool() {
        if (source == null || source.cells().isEmpty()) return false;
        for (var cell : source.cells()) if (cell.runs().isEmpty()) return false;
        return true;
    }

    int limit() {
        if (source == null) return 1;
        boolean lines = gap == 0 && spool();
        return ModuleRow.limit(source.span(),source.cells().size(),lines ? 0 : Math.max(1,gap),alongX(),lines);
    }

    boolean validRow() { return copies == 1 || copies <= limit(); }

    BlockPos stride() {
        if (copies == 1) return BlockPos.ZERO;
        var row = row();
        return new BlockPos(row.stepX(source.span()), 0, row.stepZ(source.span())).rotate(turn());
    }

    /// Ink is packed away from one corner. When building back toward
    /// that corner the first bay stays on the cursor, not the last one.
    @Nullable BlockPos quotePin() {
        var start = anchor();
        if (start == null || copies == 1) return start;
        var by = stride();
        return (by.getX() * repeat.getStepX() + by.getZ() * repeat.getStepZ() < 0)
                ? start.offset(by.multiply(1 - copies)) : start;
    }

    private boolean fresh() {
        return review != null && review.turns() == turns && review.pin().equals(quotePin());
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
        boolean placement = action == Action.REVIEW || action == Action.BUILD;
        var req = new Request(next(), action.ordinal(), source == null ? 0L : source.ticket(),
                action == Action.BUILD ? review.sequence() : 0, action.capture() ? 0 : turns, p, q,
                kits && placement, placement ? row() : ModuleRow.SINGLE);
        waiting = req;
        sent = age;
        ClientPacketDistributor.sendToServer(req);
    }

    private void receive(Report report) {
        var req = waiting;
        if (req == null || report.sequence() != req.sequence() || req.action() != report.action().ordinal()
                || report.action()!=Action.CAPTURE_PLANT && !req.pin().equals(report.pin())
                || req.turns() != report.turns()) return;
        waiting = null;
        if (report.action() == Action.REFLECT) {
            if (source == null || req.ticket() != source.ticket()) return;
            if (report.issue() != ModuleIssue.CLEAR || report.cells().size() != source.cells().size()) {
                if (report.issue() == ModuleIssue.EXPIRED) restart();
                notice = report.issue();
                return;
            }
            var center = pinned != null ? pinned.offset(pivotOffset()) : null;
            highlight = null;
            peg = -1;
            origin = last = null;
            source = report;
            deckContacts = report.deckContacts();
            if (center != null) pinned = center.subtract(pivotOffset());
            invalidate();
            return;
        }
        if (report.action().capture()) {
            if (report.issue() == ModuleIssue.CLEAR && !report.cells().isEmpty()) {
                highlight = null;
                peg = -1;
                pivot = req.ticket() == 0 ? -1 : retainedPivot(report);
                if (req.ticket() == 0 || origin == null) pinned = null;
                else if (pinned != null) pinned = pinned.offset(0,req.pin().getY()-origin.getY(),0);
                origin = report.pin();
                if(report.action()==Action.CAPTURE_PLANT){
                    // The selected fitting remains the handle even when the
                    // minimum corner is empty or lies behind the machine.
                    var local=req.pin().subtract(origin);
                    if(report.span().contains(local.getX(),local.getY(),local.getZ())){
                        int code=report.span().pack(local.getX(),local.getY(),local.getZ());
                        for(int i=0;i<report.cells().size();++i)
                            if(report.cells().get(i).key()==code){pivot=i;break;}
                    }
                }
                source = report;
                deckContacts = report.deckContacts();
                kits = false;
                built = 0;
                copies = 1;
                invalidate();
                if (req.ticket() == 0) turns = 0;
                last = null;
                ModuleHud.firstPage();
            } else {
                if (report.issue() == ModuleIssue.EXPIRED) restart();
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
        if (report.action() == Action.REVIEW && (turns != report.turns()
                || !req.row().equals(row()) || !report.pin().equals(quotePin()))) return;
        if (report.action() == Action.BUILD && report.issue() == ModuleIssue.CLEAR) {
            built += copies;
            placedTurns = turns;
            last = pinned.relative(repeat, stride().distManhattan(BlockPos.ZERO) * (copies - 1));
            pinned = nextPin();
            peg = -1;
            highlight = null;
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
        faultFlow = null;
        if (problem != null && report.issue() != ModuleIssue.STOCK) {
            for (var cell : report.cells()) {
                if (cell.issue() != report.issue() || !(cell.shape().getBlock() instanceof TransportBlock.Belt)) continue;
                if (!report.pin().offset(cell.offset(report.span(), turn())).equals(problem)) continue;
                faultFlow = TransportBlock.output(cell.shape());
                break;
            }
        }
    }

    private @Nullable BlockPos last;
    private @Nullable Report receipt;
    private int signedAt;

    /// A success caption and permission to build another bay are independent.
    /// A second receipt replaces the first. Never draw a frame at its old pin.
    @Nullable Report signed() {
        if (receipt != null && age-signedAt >= 46) receipt = null;
        return receipt;
    }

    @Nullable Report receipt() {
        return review != null && review.issue() == ModuleIssue.CLEAR ? null : signed();
    }

    boolean repeating() { return last != null && pinned != null; }

    private BlockPos nextPin() {
        var step = new ModulePlot(source.span(),turns).step(placedTurns,key(),repeat.getStepX(),repeat.getStepZ(),gap);
        return last.offset(step.x(),step.y(),step.z());
    }

    void batch(int adjust) {
        if (busy() || source == null) return;
        if (adjust > 0 && copies < limit()) copies++;
        else if (adjust < 0 && copies > 1) copies--;
        else return;
        pitch(0);
    }

    void pitch(int adjust) {
        if (busy() || source == null) return;
        gap = Math.clamp(gap + adjust, copies > 1 && !spool() ? 1 : 0, 32);
        if (last != null) pinned = nextPin();
        invalidate();
    }

    void side() {
        if (busy() || source == null) return;
        repeat = repeat.getClockWise();
        pitch(0);
    }

    boolean canMirror() {
        return source != null && source.cells().stream().anyMatch(ink -> !ink.runs().isEmpty()
                || ink.shape().is(ContentRegistry.RECOVERY_SLUICE.get()));
    }

    void rotate() {
        if (busy() || source == null) return;
        if ((InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT))
                && canMirror()) {
            invalidate();
            request(Action.REFLECT,BlockPos.ZERO,BlockPos.ZERO);
            return;
        }
        var center = pinned != null && pivot >= 0 ? pinned.offset(pivotOffset()) : null;
        turns = (turns + 1) & 3;
        if (last != null) pinned = nextPin();
        else if (center != null) pinned = center.subtract(pivotOffset());
        invalidate();
    }

    private void restart() {
        if (source != null) request(Action.RELEASE, BlockPos.ZERO, BlockPos.ZERO);
        waiting = null;
        origin = pinned = last = null;
        pivot = -1;
        turns = built = 0;
        copies = 1;
        source = null;
        services.clear();
        deckContacts = new byte[0];
        peg = -1;
        kits = false;
        highlight = null;
        dragging = false;
        invalidate();
        ModuleHud.firstPage();
    }

    void back() {
        if (busy()) return;
        if (peg >= 0) { peg = -1; return; }
        if (highlight != null) { highlight = null; return; }
        if (pinned != null) {
            pinned = last = null;
            invalidate();
        } else if (origin != null || source != null) restart();
        else close();
    }

    boolean plantUnderPointer(){
        if(source!=null || origin!=null || pointer==null)return false;
        var state=level.getBlockState(pointer);
        return state.getBlock() instanceof VoxelPlantBlock && state.getValue(VoxelPlantBlock.FORMED);
    }

    private boolean grabPlant(){
        if(!plantUnderPointer() || !(InputConstants.isKeyDown(InputConstants.KEY_LCONTROL)
                || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL)))return false;
        dragging=false;
        request(Action.CAPTURE_PLANT,pointer,pointer);
        return true;
    }

    void pin() {
        if (busy() || pointer == null || grabPlant()) return;
        if (source != null) {
            last = null;
            var corner = pointer.subtract(pivotOffset());
            if (!corner.equals(anchor())) invalidate();
            pinned = corner;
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
        var pin = quotePin();
        request(Action.BUILD, pin, pin);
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
