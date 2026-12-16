package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.bootstrap.Veilmatics;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.server.CamDrumMenu;
import io.github.tki_sor.veilmatics.simulation.CamScore;
import java.util.List;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/// The three moving parts have separate handles: stop dog across the numbered rack,
/// tappets on the two shafts, and the travelling follower. Never commit a drag mid-flight.
@EventBusSubscriber(modid = Veilmatics.MOD_ID, value = Dist.CLIENT)
public final class CamDrumScreen extends AbstractContainerScreen<CamDrumMenu> implements WorkshopSurface {
    private static final Identifier SHEET = Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "textures/gui/cam_drum.png");
    private static final int JADE = 0xff85e7bd, GOLD = 0xffffc779, INK = 0xff101b22, DIM = 0xff91a7a9,
            DULL = 0xff5b737b, PAPER = 0xffffeac1, VIOLET = 0xffdfb4e3, ALERT = 0xffff8b6a;
    private static final int RACK = 8, UPPER = 16, LOWER = 24,
            MODE = 32, INVERT = 33, CLEAR = 34, RELOAD = 35, HOME = 36, CRANK = 37, APPLY = 38,
            NUDGE_LEFT = 39, NUDGE_RIGHT = 40, IN = 41, OUT = 42, EAST = 43, WEST = 44, CLIP = 45;
    private static final int X = 43, PITCH = 20;

    private CamScore base = CamScore.SHUTTLE;
    private CamScore drawing = base;
    private int revision = -1, waiting, preview = -1, focused = -1;
    private int painting, lastCell, hover = -1;
    private boolean raised;
    private long hoveredAt;

    public CamDrumScreen(CamDrumMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 246, 154);
    }

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ClientRegistries.MENU_SCREEN,
                Identifier.fromNamespaceAndPath(Veilmatics.MOD_ID, "cam_drum"),
                () -> (MenuScreens.ScreenConstructor<CamDrumMenu, CamDrumScreen>) CamDrumScreen::new);
    }

    private static Component word(String key, Object... values) {
        return Component.translatable("cam_drum.veilmatics." + key, values);
    }

    private static Component pole(Direction side) {
        return Component.translatable("factory.veilmatics.side." + side.getSerializedName());
    }

    /// The read-only trial bench may start with this draft, not just the installed gearing.
    public CamScore draft() { return drawing; }

    private boolean changed() { return !drawing.equals(base); }
    private boolean stale() { return revision != menu.revision(); }
    private boolean editable() { return revision >= 0 && menu.writable() && waiting == 0; }
    private int point() { return changed() ? preview : menu.step(); }

    @Override protected void init() {
        super.init();
        painting = 0;
        hover = -1;
        refresh();
    }

    private void refresh() {
        if (menu.revision() < 0 || !stale()) return;
        if (revision < 0) {
            reload();
            // The one-time seed arrives before the menu's serial. It must not be reapplied
            // on GUI scale changes, book returns, manual rereads or another player's edit.
            var seed = menu.strip();
            if (seed != null) update(seed);
        } else if (!changed() || menu.score().equals(drawing)) reload();
        else waiting = 0;
    }

    private void reload() {
        revision = menu.revision();
        base = drawing = menu.score();
        preview = -1;
        painting = waiting = 0;
    }

    @Override protected void containerTick() {
        super.containerTick();
        if (waiting > 0) waiting--;
        refresh();
    }

    private static int hit(double x, double y) {
        if (x < 0 || y < 0 || x >= 246 || y >= 154) return -1;
        if (x >= 114 && x < 132 && y >= 3 && y < 20) return CLIP;
        if (y >= 23 && y < 35) return x < 110 ? IN : x > 136 ? OUT : -1;
        if (x >= X && x < X + PITCH * CamScore.STEPS) {
            int index = (int) (x - X) / PITCH;
            if (y >= 35 && y < 52) return RACK + index;
            if (y >= 52 && y < 74) return UPPER + index;
            if (y >= 74 && y < 97) return LOWER + index;
        }
        if (x >= 8 && x < 37 && y >= 52 && y < 95) return y < 74 ? WEST : NUDGE_RIGHT;
        if (x >= 209 && x < 238 && y >= 52 && y < 95) return y < 74 ? NUDGE_LEFT : EAST;
        if (x >= 10 && x < 236 && y >= 103 && y < 121)
            return x < 90 ? MODE : x < 151 ? INVERT : x < 198 ? CLEAR : RELOAD;
        if (x >= 11 && x < 235 && y >= 127 && y < 146)
            return x < 68 ? HOME : x < 146 ? CRANK : APPLY;
        return -1;
    }

    private boolean available(int id) {
        if (id == CLIP) return revision >= 0 && waiting == 0;
        if (id == RELOAD) return revision >= 0 && (changed() || stale()) && waiting == 0;
        if (!editable()) return false;
        return switch (id) {
            case IN, OUT, WEST, EAST -> false;
            case HOME -> changed() ? preview >= 0 : !stale() && menu.step() >= 0;
            case CRANK -> changed() || !stale() && menu.linked() && !menu.reset();
            case APPLY -> changed() && !stale();
            default -> id >= RACK;
        };
    }

    private void update(CamScore pattern) {
        drawing = pattern;
        if (!changed() || preview >= drawing.span()) preview = -1;
    }

    private void flip(int row, int cell, boolean forceLow) {
        int bank = row == UPPER ? CamScore.LEFT : CamScore.RIGHT;
        raised = !forceLow && (drawing.contacts(cell) & bank) == 0;
        lastCell = cell;
        update(drawing.peg(bank, cell, raised));
    }

    private void send(int token) {
        if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, token);
    }

    private void act(int id, boolean reverse) {
        switch (id) {
            case CLIP -> {
                if (!reverse) CamClip.copy(drawing);
                else if (editable() && !stale()) {
                    update(CamClip.swap(drawing));
                    preview = -1;
                }
            }
            case RELOAD -> reload();
            case MODE -> update(drawing.togglePulse());
            case INVERT -> update(drawing.complement());
            case CLEAR -> update(drawing.clear());
            case NUDGE_LEFT -> update(drawing.shift(CamScore.LEFT, !reverse));
            case NUDGE_RIGHT -> update(drawing.shift(CamScore.RIGHT, !reverse));
            case HOME -> {
                if (changed()) preview = -1;
                else send(CamDrumMenu.park(revision));
            }
            case CRANK -> {
                if (changed()) preview = drawing.advance(preview);
                else send(CamDrumMenu.turn(revision));
            }
            case APPLY -> {
                waiting = 48;
                send(CamDrumMenu.program(revision, drawing));
            }
            default -> {
                painting = id & ~7;
                if (painting == RACK) update(drawing.length((id & 7) + 1));
                else flip(painting, id & 7, reverse);
            }
        }
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        refresh();
        focused = -1;
        int id = hit(event.x() - leftPos, event.y() - topPos);
        if (id == -1 || !event.isLeftMouse() && !event.isRightMouse()) return super.mouseClicked(event, twice);
        if (!available(id)) return true;
        if (event.isRightMouse() && !(id >= UPPER && id < MODE || id == NUDGE_LEFT || id == NUDGE_RIGHT || id == CLIP)) return true;
        act(id, event.isRightMouse());
        hoveredAt = System.nanoTime();
        return true;
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (painting == 0 || !editable()) return super.mouseDragged(event, dx, dy);
        int cell = Math.clamp((int) ((event.x() - leftPos - X) / PITCH), 0, CamScore.STEPS - 1);
        if (painting == RACK) update(drawing.length(cell + 1));
        else {
            int bank = painting == UPPER ? CamScore.LEFT : CamScore.RIGHT;
            // Do not lose teeth when the mouse crosses several windows in a single frame.
            while (lastCell != cell) {
                lastCell += Integer.signum(cell - lastCell);
                update(drawing.peg(bank, lastCell, raised));
            }
        }
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (painting == 0) return super.mouseReleased(event);
        painting = 0;
        hoveredAt = System.nanoTime();
        return true;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        int dx = event.key() == InputConstants.KEY_LEFT ? -1 : event.key() == InputConstants.KEY_RIGHT ? 1 : 0;
        int dy = event.key() == InputConstants.KEY_UP ? -1 : event.key() == InputConstants.KEY_DOWN ? 1 : 0;
        if (dx != 0 || dy != 0) {
            if (focused < UPPER) focused = UPPER + Math.max(0, point());
            else focused = (dy > 0 ? LOWER : dy < 0 ? UPPER : focused & ~7) | ((focused + dx) & 7);
            return true;
        }
        if (event.key() == InputConstants.KEY_SPACE && focused >= UPPER) {
            if (!event.repeat() && editable()) flip(focused & ~7, focused & 7, false);
            return true;
        }
        return super.keyPressed(event);
    }

    private void drawKey(GuiGraphicsExtractor g, int id, int x, int y, int w, String key, int tint) {
        boolean available = available(id);
        if (id == APPLY && available) {
            g.fill(x, y - 3, x + w, y + 10, 0xff86472e);
            g.fill(x, y - 3, x + w, y - 2, GOLD);
        }
        if (hover == id && available) g.fill(x, y - 2, x + w, y + 10, 0x244fdccf);
        ProcessArt.text(g, word(key), x + w / 2, y, w - 2, available ? hover == id ? PAPER : tint : DULL);
    }

    private void sheet(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, SHEET, x, y, u, v, w, h, 256, 256);
    }

    private void rail(GuiGraphicsExtractor g) {
        int cursor = point();
        int length = drawing.span();
        for (int i = 0; i < CamScore.STEPS; i++) {
            int x = X + i * PITCH;
            if (i < length) g.fill(x, 37, x + PITCH, 38, GOLD);
            if (hover == RACK + i) g.fill(x + 1, 40, x + 19, 51, 0x55478283);
            ProcessArt.text(g, Component.literal(Integer.toString(i + 1)), x + 10, 41, 16,
                    i == cursor ? GOLD : i >= length ? DULL : PAPER);
            if (i != length - 1) continue;
            g.fill(x + 16, 35, x + 20, 41, 0xff753921);
            g.fill(x + 17, 35, x + 20, 39, GOLD);
        }
        for (int row = 0; row < 2; row++) {
            int key = row == 0 ? UPPER : LOWER;
            int bank = row == 0 ? CamScore.LEFT : CamScore.RIGHT;
            int y = 52 + row * 23, tint = row == 0 ? JADE : GOLD;
            boolean lit = changed() ? (drawing.contacts(cursor) & bank) != 0 : menu.on(bank);
            for (int i = 0; i < CamScore.STEPS; i++) {
                int x = X + PITCH * i;
                if ((drawing.contacts(i) & bank) != 0)
                    sheet(g, x, y + 1, row * 20 + (i == cursor && lit ? 40 : 0), 160, 20, 18);
                if (i >= length) g.fill(x, y, x + 20, y + 20, 0x99101b22);
                if (key + i == hover || key + i == focused) g.outline(x + 2, y, 16, 19, hover == key + i ? PAPER : tint);
                if (changed() && ((drawing.contacts(i) ^ base.contacts(i)) & bank) != 0)
                    g.fill(x + 8, y + 18, x + 12, y + 20, VIOLET);
            }
            int x = row == 0 ? 8 : 209;
            var side = row == 0 ? menu.front().getCounterClockWise() : menu.front().getClockWise();
            if (lit) g.fill(x + 2, y + 3, x + 27, y + 15, tint);
            ProcessArt.text(g, pole(side), x + 14, y + 5, 22, lit ? INK : tint);
            if (lit) g.fill(row == 0 ? 35 : 203, y + 9, row == 0 ? 43 : 211, y + 11, tint);
            int arrow = row == 0 ? 224 : 22;
            int color = hover == (row == 0 ? NUDGE_LEFT : NUDGE_RIGHT) ? PAPER : tint;
            g.fill(arrow - 5, y + 8, arrow + 4, y + 10, color);
            for (int i = 0; i < 4; i++)
                g.fill(arrow + 1 + i, y + 5 + i, arrow + 3 + i, y + 13 - i, color);
        }
        if (cursor >= 0) sheet(g, X + PITCH * cursor, 50, 84, 160, 20, 50);
    }

    private Component stateLabel() {
        if (stale()) return word("conflict");
        if (waiting > 0) return word("waiting");
        if (!menu.writable()) return word("locked");
        if (changed()) return preview < 0 ? word("draft") : word("preview", preview + 1, drawing.span());
        if (menu.reset()) return word("held");
        if (!menu.linked()) return word("asleep");
        return menu.step() < 0 ? word("ready") : word("beat", menu.step() + 1, drawing.span());
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        refresh();
        int target = hit(g.mouseX() - leftPos, g.mouseY() - topPos);
        if (target != hover) {
            hover = target;
            hoveredAt = System.nanoTime();
        }
        g.pose().pushMatrix();
        g.pose().translate(leftPos, topPos);
        sheet(g, 0, 0, 0, 0, 246, 154);
        WorkshopHud.text(g, title, 14, 8, 99, PAPER);
        CamClip.draw(g, 115, 5, drawing, hover == CLIP);
        if (revision >= 0) {
            var state = stateLabel();
            int wide = Math.min(font.width(state), 101);
            WorkshopHud.text(g, state, 232 - wide, 8, wide, stale() ? ALERT : changed() ? VIOLET : JADE);
            WorkshopHud.text(g, word("input", pole(menu.front())), 17, 25, 84, menu.clock() ? ALERT : DIM);
            var out = word("home_in", pole(menu.front().getOpposite()));
            WorkshopHud.text(g, out, 229 - Math.min(84, font.width(out)), 25, 84, menu.reset() ? VIOLET : DIM);
            g.fill(9, 28, 13, 31, menu.clock() ? ALERT : 0xff703e35);
            g.fill(233, 28, 237, 31, menu.reset() ? VIOLET : 0xff593c65);
            if (menu.clock()) g.fill(106, 26, 110, 32, ALERT);
            if (menu.reset()) g.fill(136, 26, 140, 32, VIOLET);
            if (menu.on(CamScore.LEFT)) g.fill(116, 26, 120, 32, JADE);
            if (menu.on(CamScore.RIGHT)) g.fill(126, 26, 130, 32, GOLD);
            rail(g);
            drawKey(g, MODE, 12, 108, 73, drawing.pulsed() ? "pulse" : "latch", GOLD);
            drawKey(g, INVERT, 94, 108, 55, "match", DIM);
            drawKey(g, CLEAR, 154, 108, 42, "clear", DIM);
            drawKey(g, RELOAD, 200, 108, 35, "reload", stale() ? ALERT : DIM);
            drawKey(g, HOME, 13, 132, 51, "park", PAPER);
            drawKey(g, CRANK, 71, 132, 70, changed() ? "trial" : "crank", changed() ? VIOLET : PAPER);
            drawKey(g, APPLY, 150, 132, 83, "apply", PAPER);
        }
        g.pose().popMatrix();
        if (hover >= 0 && painting == 0 && revision >= 0 && System.nanoTime() - hoveredAt > 380_000_000L) {
            if (hover == CLIP) {
                var held = CamClip.pattern();
                if (held == null || !editable() || stale())
                    g.setComponentTooltipForNextFrame(font, List.of(word("clip.take")), g.mouseX(), g.mouseY());
                else
                    g.setComponentTooltipForNextFrame(font, List.of(
                            word(CamClip.matches(drawing) ? "clip.same" : "clip.held", held.span()),
                            word("clip.take"), word("clip.swap")), g.mouseX(), g.mouseY());
                return;
            }
            var text = tip(hover);
            g.setComponentTooltipForNextFrame(font, List.of(text), g.mouseX(), g.mouseY());
        }
    }

    private Component tip(int id) {
        if (id < UPPER) return word("loop", 1 + (id & 7));
        if (id < MODE) return (id & 7) >= drawing.span() ? word("parked") : word("pin");
        return word("tip." + switch (id) {
            case MODE -> drawing.pulsed() ? "pulse" : "latch";
            case INVERT -> "match";
            case CLEAR -> "clear";
            case RELOAD -> "reload";
            case HOME -> changed() ? "preview_home" : "park";
            case CRANK -> changed() ? "trial" : "crank";
            case APPLY -> stale() ? "conflict" : "apply";
            case IN -> "input";
            case OUT -> "home";
            case WEST -> "jade";
            case EAST -> "brass";
            default -> "shift";
        });
    }

    @Override protected void extractLabels(GuiGraphicsExtractor g) {}
}
