package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.client.processscene.LiveEtchingBench;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;

import java.util.List;

import static io.github.tki_sor.veilmatics.client.ClientEntry.*;

/** Render and pointer dispatch share the same scaled GUI geometry. */
public final class WorkshopDock {
    enum Tool {
        MODE, DOWN, UP, EXIT, ASSEMBLY, PIN, BEND, LESS, MORE, BUILD, BACK, CANCEL, SLOT, STANCE, PANEL, FLIP, LATCH, PEG;

        Tool context(boolean belt) {
            return switch (this) {
                case LESS -> belt ? FLIP : this;
                case MORE -> belt ? LATCH : this;
                default -> this;
            };
        }

        KeyMapping binding() {
            return switch (this) {
                case STANCE -> ClientEntry.MODE;
                case MODE -> PLAN;
                case EXIT -> TOGGLE;
                case PIN -> ANCHOR;
                case BEND -> AXIS;
                case FLIP -> REVERSE;
                case LESS -> DECREASE;
                case MORE -> INCREASE;
                case BUILD -> CONFIRM;
                case BACK -> UNDO;
                case CANCEL -> CLEAR;
                default -> null;
            };
        }

        /// Inline prompts must remain actionable even after a shortcut is cleared.
        Component cue() {
            var key = binding();
            if (key != null && !key.isUnbound()) return key.getTranslatedKeyMessage();
            if (this == PIN) {
                if (pinning()) return Component.translatable("key.mouse.left");
                var use = Minecraft.getInstance().options.keyUse;
                if (!use.isUnbound()) return Component.literal("Ctrl + ").append(use.getTranslatedKeyMessage());
                return label("pin_mouse");
            }
            return label("button_name",caption());
        }

        boolean enabled() {
            var mc = Minecraft.getInstance();
            boolean editable = !LoomDraft.submitted() && !WorkshopPlan.confirmed() && !mc.player.isSpectator()
                    && mc.player.getMainHandItem().getItem() instanceof BlockItem;
            boolean started = WorkshopPlan.anchorCount() > 0;
            var draft = Draft.current();
            if (draft != Draft.ROUTE) {
                if (draft.submitted() && (this == FLIP || this == BACK || this == CANCEL)) return false;
                editable &= draft.editable();
            }
            return switch (this) {
                case PIN -> editable && !BeltTurnDraft.active() && (placing || WorkshopPlan.anchorCount() < BuildRoute.MAX_CELLS)
                        && CameraController.projectionReady();
                case BEND -> editable && !BeltTurnDraft.active() && !RunwayDraft.active()
                        && (!WorkshopPlan.loom() || WorkshopPlan.singleLine() || WorkshopPlan.canBend())
                        && (!WorkshopPlan.belt() || BeltDrawing.single()
                        || WorkshopPlan.canBend() || WorkshopPlan.bridgeKey());
                case FLIP -> editable && WorkshopPlan.belt() && (WorkshopPlan.preview().size() > 1
                        || WorkshopPlan.turnCandidate() || BeltTurnDraft.active());
                case LATCH -> editable && (WorkshopPlan.belt() || WorkshopPlan.loom()) && started && !BeltTurnDraft.active();
                case LESS -> editable && (CanopyDraft.active() ? CanopyDraft.wide()
                        : WorkshopPlan.loom() || !WorkshopPlan.fixedSpacing() && WorkshopPlan.spacing() > 1);
                case MORE -> editable && (CanopyDraft.active() ? !CanopyDraft.wide()
                        : WorkshopPlan.loom() || !WorkshopPlan.fixedSpacing() && WorkshopPlan.spacing() < BuildRoute.MAX_SPACING);
                case BUILD -> !LoomDraft.submitted() && (LoomDraft.sketch() == null || LoomDraft.sketch().ready()) && (started || editable && WorkshopPlan.belt() && BeltDrawing.single())
                        && !WorkshopPlan.invalidBelt() && !WorkshopPlan.invalidPipe() && !WorkshopPlan.overflow()
                        && !WorkshopPlan.running() && !PlacementAck.pending() && !WorkshopPlan.turned()
                        && CameraController.projectionReady()
                        && (draft != Draft.ROUTE ? draft.quote() != null
                                : WorkshopPlan.awaitingRefill() ? WorkshopPlan.trayAmount() > 0
                                : WorkshopPlan.count(WorkshopPlan.Status.READY) > 0);
                case BACK -> (started || WorkshopPlan.confirmed()) && !WorkshopPlan.awaitingRefill();
                case CANCEL -> started || WorkshopPlan.confirmed() || placing || BeltDrawing.manual();
                case DOWN -> CameraController.layer() > mc.level.getMinY();
                case UP -> CameraController.layer() < mc.level.getMaxY();
                case ASSEMBLY -> CameraController.planning()&&!ModulePlanner.active()&&!WorkshopPlan.confirmed()
                        &&LiveEtchingBench.available(mc,WorkshopTarget.blockPosition(mc));
                case STANCE -> !ModulePlanner.active();
                case PEG -> editable && draft == Draft.ROUTE && WorkshopPlan.loom()
                        && LoomDraft.held(mc.player.getMainHandItem());
                case PANEL -> false;
                default -> true;
            };
        }

        void execute(int slot) {
            var mc = Minecraft.getInstance();
            switch (this) {
                case STANCE -> WorkshopMode.toggle(mc);
                case MODE -> CameraController.togglePlan(mc.player.position(), mc.level);
                case DOWN, UP -> CameraController.scrollLayer(this == UP ? 1 : -1, mc.level);
                case EXIT -> CameraController.toggle();
                case ASSEMBLY -> LiveEtchingBench.open(mc,WorkshopTarget.blockPosition(mc));
                case PIN -> placing = !placing;
                case BEND -> WorkshopPlan.toggleAxis();
                case FLIP -> WorkshopPlan.reverseBelt();
                case LATCH -> WorkshopPlan.latch();
                case LESS, MORE -> WorkshopPlan.adjustSpacing(this == LESS ? -1 : 1);
                case BUILD -> WorkshopPlan.confirm();
                case BACK -> WorkshopPlan.undo();
                case CANCEL -> WorkshopPlan.clear();
                case SLOT -> {
                    var inventory = mc.player.getInventory();
                    int source = WorkshopPlan.refillSource(inventory, slot);
                    inventory.setSelectedSlot(slot);
                    WorkshopPlan.finishRefill(inventory, source, slot);
                }
                case PEG -> LoomDraft.choose(slot);
                case PANEL -> {}
            }
        }

        Component caption() {
            return switch (this) {
                case STANCE -> label(WorkshopMode.combat() ? "stance_attack" : "stance_build");
                case MODE -> label(CameraController.planning() ? "track" : "plan");
                case PEG -> LoomDraft.word("pins");
                case LESS -> CanopyDraft.active() ? Component.literal("3×3") : WorkshopPlan.loom() ? LoomDraft.word("prev") : label("less");
                case MORE -> CanopyDraft.active() ? Component.literal("5×5") : WorkshopPlan.loom() ? LoomDraft.word("next") : label("more");
                case BEND -> RollDraft.active() ? label("roll_switch")
                        : CanopyDraft.active() ? label("apron_axis")
                        : WorkshopPlan.singleLine() ? LoomDraft.word("turn")
                        : WorkshopPlan.riser() ? LoomDraft.word("riser")
                        : WorkshopPlan.belt() && BeltDrawing.single() ? label("rotate")
                        : WorkshopPlan.bridgeKey() ? label(WorkshopPlan.raised() ? "flatten" : "span")
                        : label("axis", WorkshopPlan.xFirst() ? "Z" : "X");
                case LATCH -> label(WorkshopPlan.latched() ? "release" : "latch");
                case BUILD -> label(WorkshopPlan.trayAmount() > 0 ? "tray" : WorkshopPlan.confirmed() ? "again" : "build");
                case BACK -> label(WorkshopPlan.confirmed() ? "edit" : "back");
                default -> label(name().toLowerCase(java.util.Locale.ROOT));
            };
        }
    }

    static Component label(String id, Object... args) {
        return Component.translatable("dock.veilmatics." + id, args);
    }

    static final Tool[] VIEW = {Tool.MODE, Tool.DOWN, Tool.UP, Tool.EXIT, Tool.ASSEMBLY};
    static final Tool[] BUILDERS = {Tool.PIN, Tool.BEND, Tool.LESS, Tool.MORE, Tool.BUILD, Tool.BACK, Tool.CANCEL};

    record Button(Tool tool, int x, int y, int w, int h, int slot, ModuleHud.Tool module) {
        Button(Tool tool, int x, int y, int w, int h, int slot) {
            this(tool, x, y, w, h, slot, null);
        }

        Button forModule(ModuleHud.Tool t) {
            return new Button(Tool.PANEL, x, y, w, h, -1, t);
        }

        boolean enabled() {
            return module != null ? module.enabled(ModulePlanner.current()) : tool.enabled();
        }

        boolean hit(double mx, double my) {
            return mx >= x && mx < x+w && my >= y && my < y+h;
        }
    }

    static Layout current(int width, int height) {
        var hud = Minecraft.getInstance().gui.hud;
        return new Layout(width,height,CameraController.planning(),Math.max(hud.leftHeight,hud.rightHeight));
    }

    record Layout(int width, int height, boolean plan, int statusHeight) {
        Layout(int width, int height, boolean plan) {
            this(width,height,plan,39);
        }

        // Leave the vanilla selected-item name (height - 59), armor and mount hearts clear.
        int base() { return Math.max(53,height-29-Math.max(59,statusHeight)); }
        int start() { return width/2-91; }

        /// The rail stays left of the 182-pixel survival/status area even
        /// at 320×180. Its three commit positions never shift with context.
        int rail() { return Math.clamp(start() - 7, 61, 77); }
        int stride() { return Math.clamp((height - 64) / 5, 21, 25); }
        int row(int i) { return 34 + stride()*i + (i == 4 ? 5 : 0); }
        int edge() { return Math.min(22, (rail() - 27)/2); }
        int after() { return row(4) + stride() + 3; }

        Button readout(int row) {
            return panel(4+edge(),row(row),rail()-2*edge(),stride()-1);
        }

        /// Each hole fills a third of the existing spacing readout. Use
        /// half-open edge cuts to avoid dead pixels on narrow, odd widths.
        Button peg(int slot) {
            Button b = readout(2);
            int u = slot % 3, v = 2 - slot / 3;
            int x = b.w()*u/3, y = b.h()*v/3;
            return new Button(Tool.PEG, b.x()+x, b.y()+y,
                    b.w()*(u+1)/3-x, b.h()*(v+1)/3-y, slot);
        }

        /// A contextual chip is not a tool. Suppress it *before* registering
        /// its hover area so it can't mask the ground being aimed at.
        boolean coversAim(Button b, double x, double y) {
            return plan && b.tool() == Tool.PANEL && b.module() == null && b.x() > rail()+4
                    && x >= b.x()-9 && x < b.x()+b.w()+9 && y >= b.y()-9 && y < b.y()+b.h()+9;
        }

        Button end(Tool tool, int row, boolean right) {
            return new Button(tool, right ? 4 + rail() - edge() : 4, row(row), edge(), stride()-1, -1);
        }

        Button commit(Tool tool, int column) {
            int pitch = (rail()+1)/3;
            return new Button(tool, 4+column*pitch, row(4), column == 2 ? rail()-pitch*2 : pitch-1, stride()-1, -1);
        }

        Button view(Tool tool) {
            return switch (tool) {
                case MODE -> new Button(tool, 4, 4, 24, 24, -1);
                case DOWN, UP -> plan ? end(tool, 0, tool == Tool.UP) : null;
                case EXIT -> new Button(tool, width-28, 4, 24, 24, -1);
                case ASSEMBLY -> plan && tool.enabled() ? new Button(tool, 29, 4, 24, 24, -1) : null;
                default -> throw new IllegalArgumentException(tool.name());
            };
        }

        Button route(Tool tool) {
            return switch (tool) {
                case PIN, BEND -> end(tool, 1, tool == Tool.BEND);
                case FLIP, LATCH, LESS, MORE -> end(tool, 2, tool == Tool.MORE || tool == Tool.LATCH);
                case BUILD -> commit(tool, 0);
                case BACK -> commit(tool, 1);
                case CANCEL -> commit(tool, 2);
                default -> throw new IllegalArgumentException(tool.name());
            };
        }

        Button panel(int x, int y, int w, int h) {
            return new Button(Tool.PANEL, x, y, w, h, -1);
        }

        /// A cost strip has no action of its own. Move it out of a route's
        /// way instead of letting its input reservation eat the next pin.
        Button tally(FactorySpace room, Button strip, int aimX, int aimY) {
            int mark = room.mark();
            room.reserve(0,0,rail()+5,height);
            room.reserve(aimX-9,aimY-9,19,19);
            var rect = room.place(strip.x()+strip.w()/2,strip.y(),strip.w(),strip.h(),0);
            room.rollback(mark);
            return rect == null ? null : panel(rect.x(),rect.y(),rect.w(),rect.h());
        }

        /// Keep the detail directly beside its command whenever possible.
        /// At compact scales place it *below*, not across, a quest or Jade.
        Button tip(FactorySpace room, Button owner, int w, int h) {
            int x = owner.x()+owner.w()/2, y = owner.y()+owner.h()/2;
            if (owner.x() < rail()+5 && owner.y() < after()) {
                int left = rail()+8, top = Math.max(4,y-h/2);
                if (room.free(new FactorySpace.Rect(left,top,w,h))) return panel(left,top,w,h);
            }
            var rect = room.place(x,y,w,h,3);
            return rect == null ? null : panel(rect.x(),rect.y(),rect.w(),rect.h());
        }

        /// Prefer stable strips on the left and top before trimming text.
        /// Neither a recent build nor an incoming quote can move a key.
        Button notice(FactorySpace room, int request, int h) {
            return notice(room,request,h,82);
        }

        Button notice(FactorySpace room, int request, int h, int minimum) {
            int highest = Math.min(request, width-12);
            if (highest < 1) return null;
            int min = Math.clamp(minimum,1,highest);
            int low = height - Math.max(63,statusHeight+5) - h;
            int x = h < 24 ? 55 : rail()+8;
            for (int w=highest; w>=min; w=Math.max(min,w-12)) {
                int right = width-w-5;
                if (after() <= low && w < width/2-7 && room.free(new FactorySpace.Rect(4,after(),w,h)))
                    return panel(4,after(),w,h);
                if (room.free(new FactorySpace.Rect(x,5,w,h))) return panel(x,5,w,h);
                if (room.free(new FactorySpace.Rect(right-26,5,w,h))) return panel(right-26,5,w,h);
                if (room.free(new FactorySpace.Rect(4,low,w,h))) return panel(4,low,w,h);
                if (room.free(new FactorySpace.Rect(right,low,w,h))) return panel(right,low,w,h);
                if (room.free(new FactorySpace.Rect(rail()+8,row(0),w,h))) return panel(rail()+8,row(0),w,h);
                if (w == highest || w == min) {
                    // In a small viewport the only wide strip may be just
                    // below Jade. Use the gap before ellipsizing a receipt.
                    var fit = room.place(x,5,w,h,0);
                    if (fit != null) return panel(fit.x(),fit.y(),w,h);
                }
                if (w == min) break;
            }
            return null;
        }

        Button controls(double x, double y) {
            if (!equals(drawn)) return null;
            for (var b : buttons)
                if (b.hit(x,y) && !ModuleHud.withdrawn(this,b)) return b;
            return null;
        }

        Button pick(double x, double y) {
            var control = controls(x,y);
            if (control != null) return control;
            if (equals(drawn)) {
                for (var b : panels) if (b.hit(x,y) && !ModuleHud.withdrawn(this,b)) return b;
            }
            if (y >= height-22 && y < height && Minecraft.getInstance().player != null
                    && !Minecraft.getInstance().player.isSpectator())
                return hotbar(x,y,!Minecraft.getInstance().player.getOffhandItem().isEmpty());
            return null;
        }

        Button stance() {
            return new Button(Tool.STANCE,start()-65,height-22,61,22,-1);
        }

        Button slot(int i) {
            return new Button(Tool.SLOT,start()+1+i*20,height-22,20,22,i);
        }

        Button offhand() {
            return panel(start()+186,height-22,22,22);
        }

        Button hotbar(double x, double y, boolean hasOffhand) {
            if (stance().hit(x,y)) return stance();
            if (hasOffhand && offhand().hit(x,y)) return offhand();
            double offset = x-start()-1;
            if (offset >= -1 && offset < 181 && y >= height-22 && y < height)
                return slot(Math.clamp((int)offset/20,0,8));
            return null;
        }
    }

    // Hit-test the exact labels shown last frame, even while picking resets the world target.
    private static Layout drawn;
    private static final java.util.List<Button> buttons = new java.util.ArrayList<>();
    private static final java.util.List<Button> panels = new java.util.ArrayList<>();

    // Projected labels share screen space with the dock, but they are
    // not controls. Never let a drifting label cancel a world gesture.
    private static final java.util.List<FactorySpace.Rect> annotations = new java.util.ArrayList<>();

    static void beginFrame(Layout layout) {
        drawn = layout;
        annotations.clear();
        panels.clear();
        buttons.clear();
    }

    static void register(Button b) {
        buttons.add(b);
    }

    static void protect(Button b) {
        panels.add(b);
    }

    static void annotation(FactorySpace.Rect rect) {
        annotations.add(rect);
    }

    static void protectForLabels(FactorySpace space, Layout layout) {
        if (!layout.equals(drawn)) return;
        for (var r : annotations) space.reserve(r);
        for (var b : buttons) space.reserve(b.x(),b.y(),b.w(),b.h());
        for (var b : panels) space.reserve(b.x(),b.y(),b.w(),b.h());
    }

    /// Only a press and release on the same painted command can dispatch it.
    /// The server may re-quote another site under the same Build button.
    record Press(Layout layout, Button target, Object owner, Object quote) {
        boolean accepts(Layout current, Button hit, Object active, Object approval) {
            return layout.equals(current) && target.equals(hit) && owner == active && matches(quote,approval);
        }
    }

    /// Engineered drafts and module reports are opaque quotes. Ordinary
    /// plans rebuild an immutable preview every tick, so compare every
    /// tile's position, block state and availability, not the list object.
    /// An unchanged wait may finish a click. A new tile at the same price
    /// may not borrow a held confirmation from the old one.
    private static boolean matches(Object before, Object after) {
        return before == after || before instanceof List<?> cells && cells.equals(after);
    }

    /// These tools are mutually exclusive. Only their current, painted
    /// server quote can authorize a release on the shared check mark.
    private enum Draft {
        ROUTE, TURN, ROOF, ROLLS, BEAM;

        static Draft current() {
            if (BeltTurnDraft.active()) return TURN;
            if (RunwayDraft.active()) return BEAM;
            if (CanopyDraft.active()) return ROOF;
            if (RollDraft.active()) return ROLLS;
            return ROUTE;
        }

        boolean editable() {
            return switch (this) {
                case BEAM -> RunwayDraft.editable();
                case ROOF -> CanopyDraft.editable();
                case ROLLS -> RollDraft.editable();
                default -> true;
            };
        }

        boolean submitted() {
            return switch (this) {
                case TURN -> BeltTurnDraft.submitted();
                case BEAM -> RunwayDraft.submitted();
                case ROOF -> CanopyDraft.submitted();
                case ROLLS -> RollDraft.submitted();
                default -> false;
            };
        }

        Object quote() {
            return switch (this) {
                case TURN -> BeltTurnDraft.quote();
                case BEAM -> RunwayDraft.quote();
                case ROOF -> CanopyDraft.quote();
                case ROLLS -> RollDraft.quote();
                case ROUTE -> WorkshopPlan.preview();
            };
        }
    }

    static boolean submitted() { return LoomDraft.submitted() || Draft.current().submitted(); }

    private record Context(boolean planning, boolean combat, ModulePlanner planner, Object source,
                           Object corner, Object pin, int slot, Object item, int anchors,
                           boolean locked, boolean single, Draft draft, int layer) {
        Object quote() { return planner == null ? draft.quote() : planner.review; }

        static Context current() {
            var p = Minecraft.getInstance().player;
            var m = ModulePlanner.current();
            return new Context(CameraController.planning(), WorkshopMode.combat(), m,
                    m == null ? null : m.source, m == null ? null : m.origin, m == null ? null : m.pinned,
                    p.getInventory().getSelectedSlot(), p.getMainHandItem().getItem(),
                    WorkshopPlan.anchorCount(), WorkshopPlan.confirmed(),
                    BeltDrawing.single(), Draft.current(), CameraController.layer());
        }
    }

    private static Press press;
    private static Context painted;
    private static Object approval;

    static void beginInput() {
        var next = Context.current();
        if (!next.equals(painted)) {
            press = null;
            painted = next;
        }
        approval = painted.quote();
        if (press != null && press.quote != null && !matches(press.quote,approval)) press = null;
    }

    static void interrupt() {
        press = null;
        painted = null;
        approval = null;
    }

    static boolean pressed(Button button) {
        return press != null && button.equals(press.target) && button.hit(CameraController.cursorX(), CameraController.cursorY());
    }

    static boolean visible() {
        var mc = Minecraft.getInstance();
        return CameraController.controlsActive() && !mc.gui.hud.isHidden() && mc.gui.screen() == null && mc.player != null;
    }

    private static Button hit(double x, double y) {
        if (!visible()) return null;
        var window = Minecraft.getInstance().getWindow();
        var layout = current(window.getGuiScaledWidth(),window.getGuiScaledHeight());
        if (DemoQuest.contains(x,y) || FactoryPorts.contains(x,y)) return layout.panel((int)x,(int)y,1,1);
        return layout.pick(x,y);
    }

    public static boolean contains(double x, double y) { return hit(x,y) != null; }

    public static void click(double x, double y) {
        press = null;
        if (!visible() || FactoryPorts.click(x,y)) return;
        Button b = hit(x,y);
        if (b == null || !b.enabled() || !Context.current().equals(painted)) return;
        boolean purchase = b.module == ModuleHud.Tool.BUILD || b.tool == Tool.BUILD;
        if (purchase && !matches(approval,painted.quote())) return;
        press = new Press(drawn, b, painted, purchase ? approval : null);
    }

    public static void release() {
        var held = press;
        press = null;
        if (held == null || !visible() || CameraController.orbiting() || !Context.current().equals(painted)) return;
        Button b = hit(CameraController.cursorX(), CameraController.cursorY());
        var w = Minecraft.getInstance().getWindow();
        var layout = current(w.getGuiScaledWidth(),w.getGuiScaledHeight());
        if (b == null || !b.enabled() || !held.accepts(layout,b,painted,
                b.module == ModuleHud.Tool.BUILD || b.tool == Tool.BUILD ? painted.quote() : null)) return;
        if (b.module != null) {
            b.module.execute(painted.planner);
            return;
        }
        if (b.tool == Tool.CANCEL || b.tool == Tool.BUILD || b.tool == Tool.SLOT
                || b.tool == Tool.MODE || b.tool == Tool.EXIT) placing = false;
        b.tool.execute(b.slot);
    }

    private static boolean placing;
    static void stopPinning() { placing = false; }

    public static boolean pinning() {
        return placing && visible() && CameraController.planning() && !WorkshopPlan.confirmed()
                && Minecraft.getInstance().player.getMainHandItem().getItem() instanceof BlockItem;
    }

    public static void pin() {
        if (pinning()) WorkshopPlan.addAnchor();
    }

    private WorkshopDock() {}
}
