package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;

import static io.github.tki_sor.veilmatics.client.ClientEntry.*;

/** Render and pointer dispatch share the same scaled GUI geometry. */
public final class WorkshopDock {
    enum Tool {
        MODE, DOWN, UP, EXIT, PIN, BEND, LESS, MORE, BUILD, BACK, CANCEL, SLOT, STANCE, PANEL, FLIP, LATCH;

        /// Resolve the two otherwise dead spacing slots identically for
        /// paint, hover help and dispatch. The picker grid stays unchanged.
        Tool context() { return context(WorkshopPlan.belt()); }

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

        boolean enabled() {
            var mc = Minecraft.getInstance();
            boolean editable = !WorkshopPlan.confirmed() && !mc.player.isSpectator()
                    && mc.player.getMainHandItem().getItem() instanceof BlockItem;
            boolean started = WorkshopPlan.anchorCount() > 0;
            if (BeltTurnDraft.submitted() && (this == FLIP || this == BACK || this == CANCEL)) return false;
            return switch (this) {
                case PIN -> editable && !BeltTurnDraft.active() && (placing || WorkshopPlan.anchorCount() < BuildRoute.MAX_CELLS)
                        && CameraController.projectionReady();
                case BEND -> editable && !BeltTurnDraft.active() && !RunwayDraft.active() && (!WorkshopPlan.belt() || BeltDrawing.single()
                        || WorkshopPlan.canBend() || WorkshopPlan.bridgeKey());
                case FLIP -> editable && WorkshopPlan.belt() && (WorkshopPlan.anchorCount() > 1
                        || WorkshopPlan.turnCandidate() || BeltTurnDraft.active());
                case LATCH -> editable && WorkshopPlan.belt() && started && !BeltTurnDraft.active();
                case LESS -> editable && (CanopyDraft.active() ? CanopyDraft.wide()
                        : !WorkshopPlan.fixedSpacing() && WorkshopPlan.spacing() > 1);
                case MORE -> editable && (CanopyDraft.active() ? !CanopyDraft.wide()
                        : !WorkshopPlan.fixedSpacing() && WorkshopPlan.spacing() < BuildRoute.MAX_SPACING);
                case BUILD -> started && (!RunwayDraft.active() || RunwayDraft.ready())
                        && (!CanopyDraft.active() || CanopyDraft.ready())
                        && (!RollDraft.active() || RollDraft.ready())
                        && (!BeltTurnDraft.active() || BeltTurnDraft.ready())
                        && !WorkshopPlan.invalidBelt() && !WorkshopPlan.invalidPipe() && !WorkshopPlan.overflow() && !WorkshopPlan.running()
                        && !WorkshopPlan.waiting() && (!WorkshopPlan.awaitingRefill() || WorkshopPlan.trayAmount() > 0)
                        && !WorkshopPlan.turned() && CameraController.projectionReady();
                case BACK -> (started || WorkshopPlan.confirmed()) && !WorkshopPlan.awaitingRefill();
                case CANCEL -> started || WorkshopPlan.confirmed() || placing || BeltDrawing.manual();
                case DOWN -> CameraController.layer() > mc.level.getMinY();
                case UP -> CameraController.layer() < mc.level.getMaxY();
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
                case PANEL -> {}
            }
        }

        Component caption() {
            return switch (this) {
                case STANCE -> label(WorkshopMode.combat() ? "stance_attack" : "stance_build");
                case MODE -> label(CameraController.planning() ? "track" : "plan");
                case LESS -> CanopyDraft.active() ? Component.literal("3×3") : label("less");
                case MORE -> CanopyDraft.active() ? Component.literal("5×5") : label("more");
                case BEND -> RollDraft.active() ? label("roll_switch")
                        : CanopyDraft.active() ? label("apron_axis")
                        : WorkshopPlan.belt() && BeltDrawing.single() ? label("rotate")
                        : WorkshopPlan.bridgeKey() ? label(WorkshopPlan.raised() ? "flatten" : "span")
                        : Component.literal(WorkshopPlan.xFirst() ? "X>Z" : "Z>X");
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

    static final Tool[] VIEW = {Tool.MODE, Tool.DOWN, Tool.UP, Tool.EXIT};
    static final Tool[] BUILDERS = {Tool.PIN, Tool.BEND, Tool.LESS, Tool.MORE, Tool.BUILD, Tool.BACK, Tool.CANCEL};

    record Button(Tool tool, int x, int y, int w, int h, int slot) {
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

        Button view(Tool tool) {
            return switch (tool) {
                case MODE -> new Button(tool, 4, 4, 24, 24, -1);
                case DOWN, UP -> plan ? new Button(tool, tool == Tool.DOWN ? 4 : 28, 29, 24, 22, -1) : null;
                case EXIT -> new Button(tool, width-28, 4, 24, 24, -1);
                default -> throw new IllegalArgumentException(tool.name());
            };
        }

        Button build(int i) {
            int offset = i < 2 ? 1 : i < 4 ? 4 : 8;
            return new Button(BUILDERS[i], start()+offset+i*24, base(), 24, 24, -1);
        }

        Button panel(int x, int y, int w, int h) {
            return new Button(Tool.PANEL, x, y, w, h, -1);
        }

        Button controls(double x, double y) {
            for (var tool : VIEW) {
                var b = view(tool);
                if (b != null && b.hit(x,y)) return b;
            }
            if (plan && !ModulePlanner.active() && x >= start() && x < start()+182 && y >= base() && y < base()+24) {
                for (int i = 0; i < BUILDERS.length; i++) {
                    var b = build(i);
                    if (b.hit(x,y)) return b;
                }
                return panel(start(),base(),182,24);
            }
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
    private static final java.util.List<Button> panels = new java.util.ArrayList<>();

    static void beginFrame(Layout layout) {
        drawn = layout;
        panels.clear();
    }

    static void protect(Button b) {
        panels.add(b);
    }

    static void protectForLabels(FactorySpace space, Layout layout) {
        if (!layout.equals(drawn)) return;
        for (var b : panels) space.reserve(b.x(),b.y(),b.w(),b.h());
    }

    private static Button pressed;
    private static long pressedAt;
    static boolean pressed(Button button) {
        return button.equals(pressed) && System.nanoTime()-pressedAt < 130_000_000L;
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
        if (visible()) {
            var w = Minecraft.getInstance().getWindow();
            if (ModuleHud.click(current(w.getGuiScaledWidth(),w.getGuiScaledHeight()),x,y)) return;
            if (FactoryPorts.click(x,y)) return;
        }
        Button b = hit(x,y);
        if (b == null || !b.tool.context().enabled()) return;
        if (ModulePlanner.active() && b.tool != Tool.UP && b.tool != Tool.DOWN
                && b.tool != Tool.EXIT && b.tool != Tool.MODE && b.tool != Tool.SLOT) return;
        pressed = b;
        pressedAt = System.nanoTime();
        if (b.tool == Tool.CANCEL || b.tool == Tool.BUILD || b.tool == Tool.SLOT
                || b.tool == Tool.MODE || b.tool == Tool.EXIT) placing = false;
        b.tool.context().execute(b.slot);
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
