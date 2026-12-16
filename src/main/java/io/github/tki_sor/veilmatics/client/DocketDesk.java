package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.server.KitOrder;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import static io.github.tki_sor.veilmatics.client.WorkshopHud.text;

/// A screen layer over the real crafting menu, never a second container.
/// No item packets or changes to the workshop until the player returns,
/// then explicitly requests stock or stamps a paper copy.
final class DocketDesk extends Screen implements WorkshopSurface {
    private static final int W = 308, H = 187;
    private static final int TABS = 0x100, LINE = 0x200;
    private static final int BACK = 0x400, RESTORE = BACK + 1, CLEAR = BACK + 2, USE = BACK + 3;
    private static final int LESS = BACK + 4, MORE = BACK + 5, FIELD = BACK + 6;
    private static final int PER_PAGE = 12;
    private static final int FRINGE = 0xFF08141B, NAVY = 0xFF162932, BLUE = 0xFF253E47, EDGE = 0xFF58727A;
    private static final int TITLE = 0xFFFFE4B5, MINT = 0xFF87E4CD, GHOST = 0xFFABC0C4, COPPER = 0xFFFFAB64;
    private static final int PAPER = 0xFFF0DEB7, RULE = 0xFFCDB98F, INK = 0xFF3D3531, WRITING = 0xFF065A52;
    private final KitScreen bench;
    private final Inventory pack;
    private final DocketLayout draft;
    private final int pages = Math.ceilDiv(KitOrder.capacity(), PER_PAGE);
    private final ItemStack[] parts = new ItemStack[KitOrder.capacity()];
    private int page, pressed = -1, button;
    private float scale;
    private int x, y;

    DocketDesk(KitScreen bench, Inventory pack, List<KitOrder> original) {
        super(tr("binder"));
        this.bench = bench;
        this.pack = pack;
        this.draft = new DocketLayout(original);
        page = draft.selected() / PER_PAGE;
        for (int i = 0; i < parts.length; i++) parts[i] = KitOrder.catalog(i).getDefaultInstance();
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("screen.veilmatics.kit." + key, args);
    }

    @Override protected void init() {
        scale = Math.min(1f, Math.min(width / (float) W, height / (float) H));
        x = Math.round((width - W * scale) / 2);
        y = Math.round((height - H * scale) / 2);
        pressed = -1;
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() {
        if (minecraft.gui.screen() == this) minecraft.gui.popScreenLayer();
    }

    @Override public void tick() {
        if (!bench.atBench()) onClose();
    }

    private int hit(double mx, double my) {
        int a = (int) Math.floor((mx - x) / scale), b = (int) Math.floor((my - y) / scale);
        if (a >= 7 && a < 7 + pages * 18 && b >= 7 && b < 29) return TABS + (a - 7) / 18;
        if (a >= 7 && a < 151 && b >= 46 && b < 136) {
            int id = page * PER_PAGE + 4 * ((b - 46) / 30) + (a - 7) / 36;
            return id < parts.length ? id : -1;
        }
        if (a >= 244 && a < 298 && b >= 10 && b < 28) {
            return switch ((a - 244) / 18) {
                case 0 -> RESTORE;
                case 1 -> CLEAR;
                default -> BACK;
            };
        }
        if (a >= 165 && a < 297 && b >= 32 && b < 124) {
            int id = draft.at((a - 165) / 44 + 3 * ((b - 32) / 23));
            if (id >= 0) return LINE + id;
        }
        if (a >= 197 && a < 297 && b >= 128 && b < 146)
            return a < 215 ? LESS : a >= 279 ? MORE : FIELD;
        if (a >= 247 && a < 297 && b >= 150 && b < 175) return USE;
        return -1;
    }

    private void turn(int dest) {
        page = Math.floorMod(dest, pages);
        draft.select(page * PER_PAGE);
    }

    private void undo() {
        draft.undo();
        page = draft.selected() / PER_PAGE;
    }

    private void amend(int id, int delta) {
        draft.change(id, delta);
        page = draft.selected() / PER_PAGE;
    }

    private void commit() {
        if (draft.size() == 0 || !bench.atBench()) return;
        var rows = draft.seal();
        if (rows.size() != draft.size()) return;
        bench.file(rows);
        onClose();
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        pressed = event.isLeftMouse() || event.isRightMouse() ? hit(event.x(), event.y()) : -1;
        button = event.button();
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() != button) return true;
        int key = pressed;
        pressed = -1;
        if (key < 0 || key != hit(event.x(), event.y())) return true;
        int step = event.hasShiftDown() ? 8 : 1;
        if (key < TABS) {
            amend(key, event.isRightMouse() ? -step : step);
        } else if (key >= LINE && key < BACK) {
            int id = key - LINE;
            if (event.isRightMouse()) amend(id, -draft.quantity(id));
            else {
                draft.select(id);
                page = id / PER_PAGE;
            }
        } else if (event.isLeftMouse()) {
            switch (key) {
                case RESTORE -> undo();
                case CLEAR -> draft.clear();
                case BACK -> onClose();
                case USE -> commit();
                case LESS, MORE -> amend(draft.selected(), key == MORE ? step : -step);
                case FIELD -> draft.select(draft.selected());
                default -> turn(key - TABS);
            }
        }
        return true;
    }

    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (dy == 0) return true;
        pressed = -1;
        int key = hit(mx, my);
        int step = dy > 0 ? 1 : -1;
        if (key == FIELD || key == MORE || key == LESS) amend(draft.selected(), step);
        else if (key >= LINE && key < BACK) amend(key - LINE, step);
        else if (mx >= x && mx < x + 154 * scale && my >= y && my < y + H * scale) turn(page - step);
        return true;
    }

    @Override public boolean charTyped(CharacterEvent input) {
        if (input.codepoint() >= '0' && input.codepoint() <= '9') {
            pressed = -1;
            draft.digit(input.codepoint() - '0');
        }
        return true;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        pressed = -1;
        if (event.key() == InputConstants.KEY_ESCAPE || minecraft.options.keyInventory.matches(event)) {
            onClose();
            return true;
        }
        int step = event.hasShiftDown() ? 8 : 1;
        switch (event.key()) {
            case InputConstants.KEY_LEFT -> turn(page - 1);
            case InputConstants.KEY_RIGHT -> turn(page + 1);
            case InputConstants.KEY_UP -> amend(draft.selected(), step);
            case InputConstants.KEY_DOWN -> amend(draft.selected(), -step);
            case InputConstants.KEY_BACKSPACE -> draft.digit(-1);
            case InputConstants.KEY_DELETE -> amend(draft.selected(), -draft.quantity(draft.selected()));
            case InputConstants.KEY_Z -> { if (event.hasControlDown()) undo(); }
            case InputConstants.KEY_RETURN -> commit();
        }
        return true;
    }

    private static void box(GuiGraphicsExtractor g, int a, int b, int w, int h, int color) {
        g.fill(a, b, a + w, b + h, color);
    }

    private void middle(GuiGraphicsExtractor g, Component label, int a, int b, int w, int ink) {
        text(g, label, a + Math.max(0, (w - font.width(label)) / 2), b, w, ink);
    }

    private static Component shortCount(int n) {
        return Component.literal(n < 1000 ? Integer.toString(n) : n < 100_000 ? n / 1000 + "k" : "99k+");
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        if (!bench.atBench()) return;
        // This layer neither draws nor scrolls the underlying recipe book.
        g.fill(0, 0, width, height, 0xD2091219);
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale);
        int over = hit(g.mouseX(), g.mouseY());
        int id = draft.selected();
        int stock = KitOrder.carrying(pack, parts[id].getItem());
        box(g, 3, 6, W - 3, H - 5, 0xC3000609);
        box(g, 1, 3, W - 2, H - 6, FRINGE);
        box(g, 4, 1, W - 8, H - 2, FRINGE);
        box(g, 3, 4, W - 6, H - 9, NAVY);
        box(g, 5, 3, W - 10, 1, EDGE);
        box(g, 156, 4, 147, H - 9, 0xFF34292A);
        // A riveted hinge between the metal index and the removable paper.
        for (int j = 10; j < H - 11; j += 26) {
            box(g, 153, j, 4, 16, 0xFF664333);
            box(g, 154, j, 2, 14, 0xFFE3A05D);
            box(g, 154, j + 1, 2, 2, TITLE);
        }
        index(g, over, stock);
        ticket(g, over);
        g.pose().popMatrix();
        if (over >= 0) help(g, over);
    }

    private void index(GuiGraphicsExtractor g, int over, int carried) {
        for (int i = 0; i < pages; i++) {
            int a = 7 + 18 * i;
            boolean here = i == page;
            box(g, a, 7, 17, 21, here ? BLUE : over == TABS + i ? EDGE : FRINGE);
            g.item(parts[i * PER_PAGE], a + 1, here ? 7 : 9);
            if (here) box(g, a + 1, 25, 15, 2, MINT);
        }
        int id = draft.selected();
        int qty = draft.quantity(id);
        text(g, tr("tab." + page), 10, 33, 110, TITLE);
        middle(g, Component.literal((page + 1) + "/" + pages), 120, 33, 32, GHOST);
        box(g, 7, 44, 144, 93, FRINGE);
        for (int i = 0; i < PER_PAGE; i++) {
            int key = page * PER_PAGE + i;
            int a = 7 + (i % 4) * 36, b = 46 + (i / 4) * 30;
            boolean hover = key == over;
            boolean selected = key == id;
            int shade = hover ? EDGE : selected ? 0xFF295149 : BLUE;
            if (key >= parts.length) {
                box(g, a + 1, b, 34, 28, NAVY);
                box(g, a + 12, b + 13, 10, 1, BLUE);
                continue;
            }
            if (selected || hover) box(g, a, b, 35, 29, selected ? MINT : TITLE);
            box(g, a + 1, b + 1, 33, 27, shade);
            box(g, a + 2, b + 26, 31, 2, NAVY);
            g.item(parts[key], a + 10, b + (pressed == key && hover ? 5 : 3));
            int n = draft.quantity(key);
            if (n == 0) {
                box(g, a + 13, b + 23, 10, 1, EDGE);
            } else {
                box(g, a + 6, b + 19, 23, 9, FRINGE);
                middle(g, shortCount(n), a + 6, b + 19, 23, MINT);
            }
        }
        middle(g, parts[id].getHoverName(), 8, 140, 142, TITLE);
        middle(g, tr("carried", carried, Math.max(0, qty - carried)), 8, 154, 142, GHOST);
        box(g, 7, 167, 144, 13, FRINGE);
        middle(g, draft.full(id) ? tr("twelve") : tr("hint"), 9, 169, 140, draft.full(id) ? COPPER : MINT);
    }

    private void ticket(GuiGraphicsExtractor g, int over) {
        box(g, 159, 9, 143, 172, 0xFF956348);
        box(g, 160, 7, 141, 170, PAPER);
        box(g, 161, 7, 139, 1, 0xFFFFF4D7);
        for (int a = 162; a <= 296; a += 6) box(g, a, 176, 4, 2, PAPER);
        for (int b = 34; b < 120; b += 23) {
            box(g, 161, b + 6, 2, 7, RULE);
            box(g, 161, b + 6, 2, 5, INK);
        }
        text(g, title, 165, 11, 75, INK);
        text(g, tr("kinds", draft.size()), 165, 21, 75, WRITING);
        for (int i = 0; i < 3; i++) {
            int a = 244 + i * 18, key = RESTORE + i;
            boolean allowed = i == 0 ? draft.canUndo() : i == 1 ? draft.size() > 0 : true;
            int ink = !allowed ? 0xFFA99475 : i == 2 ? 0xFF9A3730 : INK;
            int b = 10 + (over == key && pressed == key ? 1 : 0);
            box(g, a + 1, b, 16, 17, over == key && allowed ? TITLE : RULE);
            if (i == 0) {
                box(g, a + 5, b + 6, 7, 2, ink);
                box(g, a + 11, b + 7, 2, 6, ink);
                box(g, a + 6, b + 11, 6, 2, ink);
                for (int j = -3; j <= 3; j++) box(g, a + 4 + Math.abs(j), b + 6 + j, 2, 1, ink);
            } else if (i == 1) {
                box(g, a + 4, b + 5, 10, 2, ink);
                box(g, a + 7, b + 3, 4, 2, ink);
                box(g, a + 6, b + 8, 6, 6, ink);
            } else {
                for (int j = 0; j < 8; j++) {
                    box(g, a + 5 + j, b + 5 + j, 2, 1, ink);
                    box(g, a + 12 - j, b + 5 + j, 2, 1, ink);
                }
            }
        }
        // The tear-off is wider than a vanilla stack count. A six-digit civil
        // works target still has its full value in the dial and the tooltip.
        for (int i = 0; i < KitOrder.LINES; i++) {
            int a = 165 + i % 3 * 44, b = 32 + i / 3 * 23;
            int id = draft.at(i);
            box(g, a, b + 21, 42, 1, RULE);
            if (id < 0) {
                for (int d = 3; d <= 37; d += 5) box(g, a + d, b + 10, 2, 1, RULE);
                continue;
            }
            boolean selected = id == draft.selected();
            box(g, a, b, 42, 21, over == LINE + id ? TITLE : selected ? 0xFFBDD1AA : PAPER);
            if (selected) box(g, a, b, 2, 21, WRITING);
            g.item(parts[id], a + 3, b + 2);
            middle(g, shortCount(draft.quantity(id)), a + 19, b + 6, 23, selected ? WRITING : INK);
        }
        if (draft.size() == 0) {
            box(g, 166, 66, 129, 23, PAPER);
            middle(g, tr("newDraft"), 166, 72, 129, INK);
        }
        text(g, tr("qty"), 165, 133, 30, INK);
        box(g, 197, 128, 100, 18, INK);
        box(g, 215, 129, 64, 16, draft.typing() || over == FIELD ? 0xFF315453 : NAVY);
        int n = draft.quantity(draft.selected());
        middle(g, Component.literal(Integer.toString(n)), 216, 133, 62, MINT);
        if (draft.typing()) box(g, 218, 143, 58, 1, MINT);
        for (int i = 0; i < 2; i++) {
            int a = i == 0 ? 198 : 280, key = i == 0 ? LESS : MORE;
            boolean active = i == 0 ? n > 0 : n < KitOrder.AMOUNT && !draft.full(draft.selected());
            box(g, a, 129, 16, 16, over == key && active ? COPPER : RULE);
            box(g, a + 4, 136, 8, 2, active ? INK : PAPER);
            if (i == 1) box(g, a + 7, 133, 2, 8, active ? INK : PAPER);
        }
        int pencil = draft.size() == 0 ? RULE : over == USE ? 0xFF145C54 : 0xFF277163;
        box(g, 247, 150, 50, 23, pencil);
        box(g, 248, 171, 48, 2, draft.size() == 0 ? RULE : INK);
        middle(g, tr("apply"), 248, 156 + (over == USE && pressed == USE ? 1 : 0), 48, draft.size() == 0 ? INK : PAPER);
        text(g, tr("total", draft.total(), draft.cases()), 165, 156, 80, INK);
    }

    private void help(GuiGraphicsExtractor g, int over) {
        if (over < TABS || over >= LINE && over < BACK) {
            int id = over < TABS ? over : over - LINE;
            int have = KitOrder.carrying(pack, parts[id].getItem()), n = draft.quantity(id);
            Component part = tr("itemCount", parts[id].getHoverName(), n);
            Component due = tr("lineShort", have, Math.max(0, n - have));
            Component tip = tr(over >= LINE ? "tapRow" : draft.full(id) ? "twelve" : "tapParts");
            g.setComponentTooltipForNextFrame(font, List.of(part, due, tip), g.mouseX(), g.mouseY());
            return;
        }
        Component label = switch (over) {
            case BACK -> tr("close");
            case RESTORE -> tr("undo");
            case CLEAR -> tr("wipe");
            case USE -> tr("commit");
            case FIELD, LESS, MORE -> tr("enter");
            default -> tr("tab." + (over - TABS));
        };
        g.setTooltipForNextFrame(label, g.mouseX(), g.mouseY());
    }
}
