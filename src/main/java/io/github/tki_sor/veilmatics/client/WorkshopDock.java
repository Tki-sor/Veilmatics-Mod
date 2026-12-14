package io.github.tki_sor.veilmatics.client;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;

import static io.github.tki_sor.veilmatics.client.ClientEntry.*;

/** Render and pointer dispatch share the same scaled GUI geometry. */
public final class WorkshopDock {
    enum Tool {
        MODE(PLAN, "0e111f111f110e"), CCW(LEFT, "04081f0905010e"), CW(RIGHT, "04021f1210100e"),
        OUT(null, "0e111f110e0201"), IN(null, "0e151f150e0201"),
        DOWN(null, "0404150e04001f"), UP(null, "040e150404001f"), EXIT(TOGGLE, "00110a040a1100"),
        PIN(ANCHOR, "0e1115110e0404"), BEND(AXIS, "001c14071d0507"),
        LESS(DECREASE, "0000001f000000"), MORE(INCREASE, "0004041f040400"),
        BUILD(CONFIRM, "00010204140800"), BACK(UNDO, "00081e0901010e"), CANCEL(CLEAR, "0e11150a15110e"),
        SLOT(null, "00000000000000"), PANEL(null, "00000000000000");

        final KeyMapping binding;
        final long icon;

        Tool(KeyMapping binding, String bitmap) {
            this.binding = binding;
            icon = Long.parseLong(bitmap, 16);
        }

        boolean enabled() {
            var mc = Minecraft.getInstance();
            boolean editable = !WorkshopPlan.confirmed() && !mc.player.isSpectator()
                    && mc.player.getMainHandItem().getItem() instanceof BlockItem;
            boolean started = WorkshopPlan.anchorCount() > 0;
            return switch (this) {
                case PIN -> editable && WorkshopPlan.anchorCount() < BuildRoute.MAX_CELLS && CameraController.projectionReady();
                case BEND -> editable;
                case LESS -> editable && !WorkshopPlan.fixedSpacing() && WorkshopPlan.spacing() > 1;
                case MORE -> editable && !WorkshopPlan.fixedSpacing() && WorkshopPlan.spacing() < BuildRoute.MAX_SPACING;
                case BUILD -> started && !WorkshopPlan.invalidBelt() && !WorkshopPlan.overflow() && !WorkshopPlan.running()
                        && !WorkshopPlan.waiting() && !WorkshopPlan.turned() && CameraController.projectionReady();
                case BACK, CANCEL -> started || WorkshopPlan.confirmed() || this == CANCEL && placing;
                case DOWN -> CameraController.layer() > mc.level.getMinY();
                case UP -> CameraController.layer() < mc.level.getMaxY();
                case OUT -> CameraController.distance() < 32;
                case IN -> CameraController.distance() > 6;
                case PANEL -> false;
                default -> true;
            };
        }

        void execute(int slot) {
            var mc = Minecraft.getInstance();
            switch (this) {
                case MODE -> CameraController.togglePlan(mc.player.position(), mc.level);
                case CCW, CW -> CameraController.rotate(this == CCW ? -1 : 1);
                case IN, OUT, DOWN, UP -> CameraController.scroll(this == IN || this == UP ? 1 : -1,
                        this == DOWN || this == UP, mc.level);
                case EXIT -> CameraController.toggle();
                case PIN -> placing = !placing;
                case BEND -> WorkshopPlan.toggleAxis();
                case LESS, MORE -> WorkshopPlan.adjustSpacing(this == LESS ? -1 : 1);
                case BUILD -> WorkshopPlan.confirm();
                case BACK -> WorkshopPlan.undo();
                case CANCEL -> WorkshopPlan.clear();
                case SLOT -> mc.player.getInventory().setSelectedSlot(slot);
                case PANEL -> {}
            }
        }

        Component caption() {
            return switch (this) {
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

    record Layout(int width, int height, boolean plan) {
        int topWidth() { return plan ? 272 : 208; }
        int step() { return Math.min(54, (width-12)/7); }
        int start() { return width/2 - step()*7/2; }
        int base() { return height-110; }

        Button view(int i) {
            return new Button(!plan && i == 5 ? Tool.EXIT : VIEW[i], i == 0 ? 6 : 54+(i-1)*32, 21, i == 0 ? 48 : 32, 28, -1);
        }

        Button build(int i) {
            return new Button(BUILDERS[i], start()+i*step(), base(), step(), 30, -1);
        }

        Button pick(double x, double y) {
            if (x >= 6 && x < 6+topWidth() && y >= 5 && y < 64) {
                if (y >= 21 && y < 49) {
                    int i = x < 54 ? 0 : 1+(int)(x-54)/32;
                    return view(i);
                }
                return new Button(Tool.PANEL, 6, 5, topWidth(), 59, -1);
            }
            if (plan && y >= 64 && y < 90 && x >= 6 && x < 6+topWidth()) {
                var stats = WorkshopHud.stats(this);
                if (stats != null && stats.panel().hit(x,y)) return stats.panel();
            }
            if (plan && x >= start() && x < start()+7*step() && y >= base()-14 && y < base()+30) {
                if (y >= base()) return build((int)(x-start())/step());
                return new Button(Tool.PANEL, start(), base()-14, 7*step(), 14, -1);
            }
            int left = width/2-90;
            if (y >= height-22 && y < height && x >= left && x < left+180
                    && !Minecraft.getInstance().player.isSpectator()) {
                int slot = (int)(x-left)/20;
                return new Button(Tool.SLOT, left+20*slot, height-22, 20, 22, slot);
            }
            return null;
        }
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
        return new Layout(window.getGuiScaledWidth(), window.getGuiScaledHeight(), CameraController.planning()).pick(x,y);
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
