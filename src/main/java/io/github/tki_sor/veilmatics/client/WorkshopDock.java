package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;

import static io.github.tki_sor.veilmatics.client.ClientEntry.*;

/** Render and pointer dispatch share the same scaled GUI geometry. */
public final class WorkshopDock {
    enum Tool {
        MODE, CCW, CW, OUT, IN, DOWN, UP, EXIT, PIN, BEND, LESS, MORE, BUILD, BACK, CANCEL, SLOT, STANCE, PANEL;

        KeyMapping binding() {
            return switch (this) {
                case STANCE -> ClientEntry.MODE;
                case MODE -> PLAN;
                case CCW -> LEFT;
                case CW -> RIGHT;
                case EXIT -> TOGGLE;
                case PIN -> ANCHOR;
                case BEND -> AXIS;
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
            return switch (this) {
                case PIN -> editable && (placing || WorkshopPlan.anchorCount() < BuildRoute.MAX_CELLS)
                        && CameraController.projectionReady();
                case BEND -> editable;
                case LESS -> editable && !WorkshopPlan.fixedSpacing() && WorkshopPlan.spacing() > 1;
                case MORE -> editable && !WorkshopPlan.fixedSpacing() && WorkshopPlan.spacing() < BuildRoute.MAX_SPACING;
                case BUILD -> started && !WorkshopPlan.invalidBelt() && !WorkshopPlan.overflow() && !WorkshopPlan.running()
                        && !WorkshopPlan.waiting() && !WorkshopPlan.awaitingRefill()
                        && !WorkshopPlan.turned() && CameraController.projectionReady();
                case BACK -> (started || WorkshopPlan.confirmed()) && !WorkshopPlan.awaitingRefill();
                case CANCEL -> started || WorkshopPlan.confirmed() || placing;
                case DOWN -> CameraController.layer() > mc.level.getMinY();
                case UP -> CameraController.layer() < mc.level.getMaxY();
                case OUT -> CameraController.canZoom(false);
                case IN -> CameraController.canZoom(true);
                case PANEL -> false;
                default -> true;
            };
        }

        void execute(int slot) {
            var mc = Minecraft.getInstance();
            switch (this) {
                case STANCE -> WorkshopMode.toggle(mc);
                case MODE -> CameraController.togglePlan(mc.player.position(), mc.level);
                case CCW, CW -> CameraController.rotate(this == CCW ? -1 : 1);
                case IN, OUT -> CameraController.zoom(this == IN ? 1 : -1);
                case DOWN, UP -> CameraController.scrollLayer(this == UP ? 1 : -1, mc.level);
                case EXIT -> CameraController.toggle();
                case PIN -> placing = !placing;
                case BEND -> WorkshopPlan.toggleAxis();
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
                case BEND -> Component.literal(WorkshopPlan.xFirst() ? "X>Z" : "Z>X");
                case BUILD -> label(WorkshopPlan.confirmed() ? "again" : "build");
                case BACK -> label(WorkshopPlan.confirmed() ? "edit" : "back");
                default -> label(name().toLowerCase(java.util.Locale.ROOT));
            };
        }
    }

    static Component label(String id, Object... args) {
        return Component.translatable("dock.veilmatics." + id, args);
    }

    static final Tool[] VIEW = {Tool.MODE, Tool.CCW, Tool.CW, Tool.OUT, Tool.IN, Tool.DOWN, Tool.UP, Tool.EXIT};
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
        int cameraX() { return width-35; }
        /// On narrow screens, fit the follow controls between the quest card and the action bar.
        int cameraY() {
            if (width >= 380) return height - 40;
            return height - (!plan && height >= 216 ? 106 : 65);
        }

        Button view(int i) {
            int cx = cameraX(), cy = cameraY();
            return switch (i) {
                case 0 -> new Button(Tool.MODE, 4, 4, 24, 24, -1);
                case 1, 2 -> new Button(VIEW[i], cx+(i == 1 ? -29 : 9), cy-10, 20, 20, -1);
                case 3, 4 -> new Button(VIEW[i], cx-10, cy+(i == 3 ? 10 : -30), 20, 20, -1);
                case 5, 6 -> new Button(VIEW[i], 4+(i-5)*24, 29, 24, 22, -1);
                default -> new Button(Tool.EXIT, width-28, 4, 24, 24, -1);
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
            for (int i = 0; i < VIEW.length; i++) {
                if (!plan && (i == 5 || i == 6)) continue;
                var b = view(i);
                if (b.hit(x,y)) return b;
            }
            if (Math.hypot(x-cameraX(),y-cameraY()) <= 31)
                return panel(cameraX()-31,cameraY()-31,62,62);
            if (plan && x >= start() && x < start()+182 && y >= base() && y < base()+24) {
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
                for (var b : panels) if (b.hit(x,y)) return b;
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
        if (DemoQuest.contains(x,y)) return layout.panel((int)x,(int)y,1,1);
        return layout.pick(x,y);
    }

    public static boolean contains(double x, double y) { return hit(x,y) != null; }

    public static void click(double x, double y) {
        Button b = hit(x,y);
        if (b == null || !b.tool.enabled()) return;
        pressed = b;
        pressedAt = System.nanoTime();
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
