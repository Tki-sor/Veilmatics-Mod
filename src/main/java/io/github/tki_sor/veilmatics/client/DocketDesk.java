package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.research.ResearchView;
import io.github.tki_sor.veilmatics.server.KitOrder;
import io.github.tki_sor.veilmatics.server.KitDocketItem;
import io.github.tki_sor.veilmatics.server.KitQuote;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import static io.github.tki_sor.veilmatics.client.WorkshopHud.text;

/// A screen layer over the real crafting menu, never a second container.
/// No item packets or changes to the workshop until the player returns,
/// then explicitly requests stock or stamps a paper copy.
final class DocketDesk extends Screen implements WorkshopSurface {
    private static final int W = 308, H = 187;
    private static final int LOOKUP = 0xb50;
    // Allow every one of the 524 catalogue choices and editable lines.
    // Do not reuse button IDs from tabs, navigation, or the request field.
    private static final int TABS = 0x240, LINE = 0x800, VISIBLE = 6;
    private static final int PREVIOUS = 0xb51, NEXT = PREVIOUS + 1;
    private static final int BACK = 0xb00, RESTORE = BACK + 1, CLEAR = BACK + 2, USE = BACK + 3;
    private static final int LESS = BACK + 4, MORE = BACK + 5, FIELD = BACK + 6;
    private static final int PER_PAGE = 12, ESTIMATE = 0x500, STUDY = 0x502;
    private static final int DRAWING = 0x503;
    private @Nullable DocketPress press;
    private int stampId = -1;
    private ResearchView lastView = ResearchView.EMPTY;
    private @Nullable DocketStudy study, heldStudy, currentStudy, markedStudy;
    private boolean preferCurrent;
    private @Nullable DocketMargin margin;
    private static final int RUN = 0x581;
    private @Nullable DocketSpread spread;
    private KitDocketItem.@Nullable Bill pending;
    private int timeout;
    private static final int FRINGE = 0xFF08141B, NAVY = 0xFF162932, BLUE = 0xFF253E47, EDGE = 0xFF58727A;
    private static final int TITLE = 0xFFFFE4B5, MINT = 0xFF87E4CD, GHOST = 0xFFABC0C4, COPPER = 0xFFFFAB64;
    private static final int PAPER = 0xFFF0DEB7, RULE = 0xFFCDB98F, INK = 0xFF3D3531, WRITING = 0xFF065A52;
    private final KitScreen bench;
    private final Inventory pack;
    private final DocketLayout draft;
    private final int pages = Math.ceilDiv(KitOrder.capacity(), PER_PAGE);
    private final DocketIndex search;
    private final boolean[] hasDrawing = new boolean[KitOrder.capacity()];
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
        for (int i = 0; i < parts.length; i++) {
            parts[i] = KitOrder.catalog(i).getDefaultInstance();
            hasDrawing[i] = new KitOrder(parts[i].getItem(), 1).hasDrawings();
        }
        search = new DocketIndex(parts);
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("screen.veilmatics.kit." + key, args);
    }

    @Override protected void init() {
        heldStudy = null;
        search.refresh();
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
        if (margin != null) margin.tick();
        if (spread != null) spread.tick();
        if (timeout > 0 && --timeout == 0) closeLeaf();
    }

    void accept(KitQuote quote) {
        if (pending == null || !bench.atBench() || bench.getMenu().containerId != quote.menuId()
                || !pending.equals(quote.bill())) return;
        pending = null;
        timeout = 0;
        pressed = -1;
        if (stampId >= 0) press = new DocketPress(quote);
        else margin = new DocketMargin(quote, pack, parts);
    }

    private boolean reading() { return pending != null || margin != null || press != null; }

    private void closeLeaf() {
        pending = null;
        margin = null;
        spread = null;
        press = null;
        stampId = -1;
        timeout = 0;
    }

    private boolean canDraw() {
        int id = draft.selected();
        return draft.quantity(id) > 0 && hasDrawing[id];
    }

    private void estimate() {
        if (reading()) closeLeaf();
        else request(draft.seal());
    }

    private void drawings() {
        if (!canDraw() || !bench.atBench()) return;
        stampId = draft.selected();
        draft.select(stampId);
        request(List.of(new KitOrder(parts[stampId].getItem(), draft.quantity(stampId), draft.tool(stampId))));
    }

    private void stamp(int code) {
        draft.stamp(stampId, code);
        closeLeaf();
    }

    private void request(List<KitOrder> rows) {
        if (rows.isEmpty() || !bench.atBench()) return;
        pending = new KitDocketItem.Bill(rows);
        timeout = 60;
        ClientPacketDistributor.sendToServer(new KitQuote.Ask(bench.getMenu().containerId, pending));
    }

    private int hit(double mx, double my) {
        int a = (int) Math.floor((mx - x) / scale), b = (int) Math.floor((my - y) / scale);
        if (spread != null) return a < 154 && margin != null ? margin.pageHit(a, b) : spread.hit(a, b);
        if (a >= 165 && a < 241 && b >= 9 && b < 30) return ESTIMATE;
        if (press != null) {
            if (a < 154) return press.hit(a, b);
            if (a >= 280 && a < 298 && b >= 10 && b < 28) return BACK;
            if (a >= 165 && a < 297 && b >= 128 && b < 146) return ESTIMATE;
            return -1;
        }
        if (pending != null && a < 280) return -1;
        if (margin != null || pending != null) {
            if (a < 154) return margin != null ? margin.hit(a, b) : -1;
            if (a >= 228 && a < 297 && b >= 128 && b < 146 && margin != null && margin.supportsRun()) return RUN;
            if (a >= 165 && a < 297 && b >= 128 && b < 146) return ESTIMATE;
            if (a < 280 && b < 32) return -1;
        }
        if (study != null && margin == null && pending == null) {
            if (draft.size() == 0 ? a >= 167 && a < 295 && b >= 34 && b < 121
                    : a >= 7 && a < 151 && b >= 167 && b < 180) return STUDY;
        }
        if (a >= 7 && a < 151 && b >= 7 && b < 29) {
            int tab = (a - 7) / 18;
            if (tab == 0) return PREVIOUS;
            if (tab == VISIBLE + 1) return NEXT;
            int index = firstTab() + tab - 1;
            return index < pages ? TABS + index : -1;
        }
        if (a >= 7 && a < 151 && b >= 29 && b < 45) return LOOKUP;
        if (a >= 7 && a < 151 && b >= 46 && b < 136)
            return search.id(4 * ((b - 46) / 30) + (a - 7) / 36, page);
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
        if (a >= 165 && a < 195 && b >= 128 && b < 146 && canDraw()) return DRAWING;
        if (a >= 197 && a < 297 && b >= 128 && b < 146)
            return a < 215 ? LESS : a >= 279 ? MORE : FIELD;
        if (a >= 247 && a < 297 && b >= 150 && b < 175) return USE;
        return -1;
    }

    private int firstTab() { return page / VISIBLE * VISIBLE; }

    private int group(int direction) {
        int count = Math.ceilDiv(pages, VISIBLE);
        return Math.floorMod(page / VISIBLE + direction, count) * VISIBLE;
    }

    private void turn(int dest) {
        if (search.filtered()) {
            search.turn(dest - page);
            return;
        }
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
        heldStudy = pressed == STUDY ? study : null;
        button = event.button();
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() != button) return true;
        int key = pressed;
        pressed = -1;
        if (key < 0 || key != hit(event.x(), event.y())) return true;
        if (spread != null && margin != null) {
            if (key >= 0x600) {
                if (spread.editable() && event.isLeftMouse() && margin.toggleStock(key))
                    spread = new DocketSpread(margin.arrange(), pack);
                else margin.pressPage(key);
            }
            else if (event.isLeftMouse() && spread.click(key, bench.getMenu().containerId, margin)) spread = null;
            return true;
        }
        if (key == RUN && margin != null) {
            if (event.isLeftMouse()) {
                margin.showRun();
                spread = new DocketSpread(margin.arrange(), pack);
            }
            return true;
        }
        if (key == STUDY) {
            // Another player may have finished the project or filled its
            // supply rack between press and release. Never file a new bill.
            if (event.isRightMouse() && heldStudy != null && currentStudy != null && markedStudy != null) {
                preferCurrent = heldStudy.pinned();
                study = preferCurrent ? currentStudy : markedStudy;
                return true;
            }
            var live = heldStudy != null && heldStudy.pinned() ? StudyMarks.quote(ResearchClient.view())
                    : DocketStudy.read(ResearchClient.view());
            if (event.isLeftMouse() && heldStudy != null && heldStudy.equals(live)
                    && draft.include(heldStudy.order())) {
                search.clear();
                page = draft.selected() / PER_PAGE;
            }
            return true;
        }
        if (key == LOOKUP) {
            if (event.isRightMouse() || event.x() >= x + 104 * scale && search.active()) search.clear();
            else search.start();
            return true;
        }
        search.finish();
        if (key == ESTIMATE) {
            if (event.isLeftMouse()) estimate();
            return true;
        }
        if (press != null && key != BACK) {
            if (event.isLeftMouse()) {
                int code = press.click(key);
                if (code >= 0) stamp(code);
            }
            return true;
        }
        if (pending != null && key != BACK) return true;
        if (margin != null && key != BACK && key != USE) {
            if (key >= LINE && key < BACK) margin.focus(key - LINE);
            else if (event.isLeftMouse()) margin.press(key);
            return true;
        }
        int step = event.hasShiftDown() ? 8 : 1;
        if (key < TABS) {
            amend(key, event.isRightMouse() ? -step : step);
        } else if (key >= LINE && key < BACK) {
            search.clear();
            int id = key - LINE;
            if (event.isRightMouse()) amend(id, -draft.quantity(id));
            else {
                draft.select(id);
                page = id / PER_PAGE;
            }
        } else if (event.isLeftMouse()) {
            switch (key) {
                case PREVIOUS, NEXT -> {
                    search.clear();
                    turn(group(key == NEXT ? 1 : -1));
                }
                case DRAWING -> drawings();
                case RESTORE -> undo();
                case CLEAR -> draft.clear();
                case BACK -> onClose();
                case USE -> commit();
                case LESS, MORE -> amend(draft.selected(), key == MORE ? step : -step);
                case FIELD -> draft.select(draft.selected());
                default -> {
                    search.clear();
                    turn(key - TABS);
                }
            }
        }
        return true;
    }

    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (dy == 0) return true;
        pressed = -1;
        int key = hit(mx, my);
        int step = dy > 0 ? 1 : -1;
        if (reading()) {
            if (press != null) press.turn(-step);
            if (margin != null) margin.turn(-step);
            return true;
        }
        if (key == FIELD || key == MORE || key == LESS) amend(draft.selected(), step);
        else if (key >= LINE && key < BACK) amend(key - LINE, step);
        else if (mx >= x && mx < x + 154 * scale && my >= y && my < y + H * scale) turn(page - step);
        return true;
    }

    @Override public boolean charTyped(CharacterEvent input) {
        if (reading()) return true;
        if (search.editing()) {
            pressed = -1;
            search.type(input.codepoint());
            return true;
        }
        if (input.codepoint() >= '0' && input.codepoint() <= '9') {
            pressed = -1;
            draft.digit(input.codepoint() - '0');
        }
        return true;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        pressed = -1;
        if (spread != null) {
            if (event.key() == InputConstants.KEY_ESCAPE) spread = null;
            else if (margin != null && event.key() == InputConstants.KEY_LEFT) margin.turn(-1);
            else if (margin != null && event.key() == InputConstants.KEY_RIGHT) margin.turn(1);
            return true;
        }
        if (!reading()) {
            if (event.key() == InputConstants.KEY_F && event.hasControlDown()) {
                search.start();
                return true;
            }
            if (search.active() && event.key() == InputConstants.KEY_ESCAPE) {
                search.clear();
                return true;
            }
            if (search.editing()) {
                switch (event.key()) {
                    case InputConstants.KEY_BACKSPACE -> search.type(8);
                    case InputConstants.KEY_DELETE -> search.clear();
                    case InputConstants.KEY_LEFT -> turn(page - 1);
                    case InputConstants.KEY_RIGHT -> turn(page + 1);
                    case InputConstants.KEY_RETURN -> {
                        int first = search.id(0, page);
                        if (first >= 0) {
                            amend(first, 1);
                            search.finish();
                        }
                    }
                }
                return true;
            }
        }
        if (event.key() == InputConstants.KEY_ESCAPE || minecraft.options.keyInventory.matches(event)) {
            if (reading()) closeLeaf();
            else onClose();
            return true;
        }
        if (pending != null) return true;
        if (press != null) {
            if (event.key() == InputConstants.KEY_LEFT) press.turn(-1);
            if (event.key() == InputConstants.KEY_RIGHT) press.turn(1);
            if (event.key() == InputConstants.KEY_RETURN && press.selection() > 0) stamp(press.selection());
            return true;
        }
        if (margin != null) {
            if (event.key() == InputConstants.KEY_LEFT) margin.turn(-1);
            if (event.key() == InputConstants.KEY_RIGHT) margin.turn(1);
            if (event.key() == InputConstants.KEY_RETURN) estimate();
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
        var state = ResearchClient.view();
        if (state != lastView) {
            currentStudy = DocketStudy.read(state);
            markedStudy = StudyMarks.quote(state);
            study = markedStudy != null && (!preferCurrent || currentStudy == null) ? markedStudy : currentStudy;
            lastView = state;
        }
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
        if (press != null) press.draw(g, over);
        else if (margin != null) margin.draw(g, over);
        else index(g, over, stock);
        if (spread != null) spread.draw(g, over);
        else ticket(g, over);
        g.pose().popMatrix();
        if (over >= 0) help(g, over);
    }

    private void index(GuiGraphicsExtractor g, int over, int carried) {
        // Keep page hit targets and icons completely on the metal half
        // of the book. The last bank can have fewer than six full pages.
        int first = firstTab();
        int last = Math.min(pages, first + VISIBLE);
        box(g, 7, 7, 144, 21, FRINGE);
        for (int j = 0; j < 5; j++) {
            box(g, 12 + j, 16 - j, 2, 2 + 2 * j, over == PREVIOUS ? TITLE : COPPER);
            box(g, 143 - j, 16 - j, 2, 2 + 2 * j, over == NEXT ? TITLE : COPPER);
        }
        for (int i = first; i < last; i++) {
            int a = 25 + 18 * (i - first);
            boolean here = i == page && !search.filtered();
            box(g, a, 7, 17, 21, here ? BLUE : over == TABS + i ? EDGE : FRINGE);
            g.item(parts[i * PER_PAGE], a + 1, here ? 7 : 9);
            if (here) box(g, a + 1, 25, 15, 2, MINT);
        }
        int id = draft.selected();
        int qty = draft.quantity(id);
        searchLine(g, over == LOOKUP);
        box(g, 7, 44, 144, 93, FRINGE);
        for (int i = 0; i < PER_PAGE; i++) {
            int key = search.id(i, page);
            int a = 7 + (i % 4) * 36, b = 46 + (i / 4) * 30;
            boolean hover = key == over;
            boolean selected = key == id;
            int shade = hover ? EDGE : selected ? 0xFF295149 : BLUE;
            if (key < 0) {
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
        if (search.filtered() && search.pages() == 0)
            middle(g, tr("absent"), 7, 88, 143, GHOST);
        middle(g, parts[id].getHoverName(), 8, 140, 142, TITLE);
        middle(g, tr("carried", carried, Math.max(0, qty - carried)), 8, 154, 142, GHOST);
        if (study != null && draft.size() != 0 && pending == null) {
            boolean fits = draft.fits(study.order()), done = draft.covers(study.order());
            box(g, 7, 167, 144, 13, over == STUDY && fits && !done ? BLUE : FRINGE);
            box(g, 7, 167, 2, 13, !fits ? COPPER : done ? EDGE : MINT);
            var label = !fits ? tr("twelve") : !done ? tr(study.pinned() ? "study.import" : "study.add")
                    : study.outside() > 0 ? tr("study.other", study.outside()) : tr("study.ready");
            middle(g, label, 10, 169, 139,
                    !fits ? COPPER : done ? GHOST : over == STUDY ? TITLE : MINT);
        } else {
            box(g, 7, 167, 144, 13, FRINGE);
            middle(g, draft.full(id) ? tr("twelve") : tr("hint"), 9, 169, 140, draft.full(id) ? COPPER : MINT);
        }
    }

    private Component tabTitle(int tab) {
        if (Language.getInstance().has("screen.veilmatics.kit.tab." + tab)) return tr("tab." + tab);
        int first = tab * PER_PAGE;
        int last = Math.min(parts.length, first + PER_PAGE) - 1;
        return tr("span", tab + 1, parts[first].getHoverName(), parts[last].getHoverName());
    }

    private void searchLine(GuiGraphicsExtractor g, boolean over) {
        boolean on = search.active();
        if (on || over) box(g, 7, 30, 111, 13, FRINGE);
        if (on) {
            String value = search.input();
            while (font.width(value) > 88 && !value.isEmpty()) value = value.substring(value.offsetByCodePoints(0, 1));
            text(g, value.isEmpty() ? tr("filter") : Component.literal(value), 10, 33, 94, MINT);
            if (search.editing()) box(g, 8, 42, 95, 1, MINT);
            middle(g, Component.literal("×"), 104, 33, 13, COPPER);
        } else {
            text(g, tabTitle(page), 10, 33, 94, TITLE);
            box(g, 106, 32, 6, 6, over ? TITLE : GHOST);
            box(g, 107, 33, 4, 4, over ? FRINGE : NAVY);
            for (int j = 0; j < 3; j++) box(g, 111 + j, 37 + j, 2, 1, over ? TITLE : GHOST);
        }
        int total = search.filtered() ? search.pages() : pages;
        int current = search.filtered() ? search.page() : page;
        middle(g, Component.literal(total == 0 ? "0/0" : current + 1 + "/" + total), 120, 33, 32, GHOST);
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
        boolean estimate = reading();
        box(g, 165, 10, 75, 18, over == ESTIMATE ? TITLE : RULE);
        box(g, 165, 10, 2, 18, WRITING);
        text(g, tr(estimate ? "return" : "estimate"), 170, 15, 44, WRITING);
        text(g, Component.literal(draft.size() + "/12"), 212, 15, 28, INK);
        for (int i = 0; i < 3; i++) {
            int a = 244 + i * 18, key = RESTORE + i;
            boolean allowed = i == 2 || !estimate && (i == 0 ? draft.canUndo() : draft.size() > 0);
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
            boolean selected = id == (margin == null ? draft.selected() : margin.focus());
            box(g, a, b, 42, 21, over == LINE + id ? TITLE : selected ? 0xFFBDD1AA : PAPER);
            if (selected) box(g, a, b, 2, 21, WRITING);
            g.item(parts[id], a + 3, b + 2);
            if (draft.tool(id) != 0) {
                box(g, a + 34, b + 1, 7, 3, WRITING);
                box(g, a + 35, b + 2, 5, 1, COPPER);
            }
            middle(g, shortCount(draft.quantity(id)), a + 19, b + 6, 23, selected ? WRITING : INK);
        }
        if (draft.size() == 0 && study != null && !estimate) {
            studySlip(g, study, over == STUDY);
        } else if (draft.size() == 0) {
            box(g, 166, 66, 129, 23, PAPER);
            middle(g, tr("newDraft"), 166, 72, 129, INK);
        }
        if (estimate && margin != null && margin.supportsRun()) {
            box(g, 165, 128, 61, 18, over == ESTIMATE ? TITLE : RULE);
            middle(g, tr("run.back"), 166, 133, 59, WRITING);
            box(g, 228, 128, 69, 18, over == RUN ? 0xFF81391F : 0xFF256A5F);
            middle(g, tr("run.open"), 229, 133, 67, PAPER);
        } else if (estimate) {
            box(g, 165, 128, 132, 18, over == ESTIMATE ? TITLE : RULE);
            middle(g, tr(pending != null ? "checking" : "resume"), 166, 133, 130, WRITING);
        } else dial(g, over);
        boolean disabled = draft.size() == 0 || stampId >= 0;
        int pencil = disabled ? RULE : over == USE ? 0xFF145C54 : 0xFF277163;
        box(g, 247, 150, 50, 23, pencil);
        box(g, 248, 171, 48, 2, disabled ? RULE : INK);
        middle(g, tr("apply"), 248, 156 + (over == USE && pressed == USE ? 1 : 0), 48, disabled ? INK : PAPER);
        text(g, tr("total", draft.total(), draft.cases()), 165, 156, 80, INK);
    }

    private void studySlip(GuiGraphicsExtractor g, DocketStudy plan, boolean hot) {
        box(g, 165, 32, 132, 92, PAPER);
        box(g, 167, 34, 128, 87, RULE);
        box(g, 167, 34, 128, 17, NAVY);
        box(g, 167, 34, 2, 17, hot ? COPPER : MINT);
        middle(g, studyTitle(plan), 171, 38, 121, TITLE);
        var rows = plan.order();
        int slots = Math.min(4, rows.size());
        for (int i = 0; i < slots; i++) {
            var row = rows.get(i);
            int x0 = 231 - slots * 15 + i * 30;
            box(g, x0 + 1, 54, 28, 31, PAPER);
            if (i == 3 && rows.size() > 4) {
                middle(g, Component.literal("+" + (rows.size() - 3)), x0, 65, 30, WRITING);
            } else {
                g.item(parts[row.catalogIndex()], x0 + 7, 56);
                middle(g, shortCount(row.target()), x0, 74, 30, INK);
            }
        }
        middle(g, plan.pinned() ? tr("study.count", plan.order().size())
                : plan.outside() == 0 ? tr("study.current") : tr("study.other", plan.outside()),
                169, 88, 124, INK);
        box(g, 167, 100, 128, 21, INK);
        box(g, 167, 100, 128, 19, hot ? 0xFF28756B : WRITING);
        middle(g, tr(plan.pinned() ? "study.import" : "study.add"), 170, 105 + (hot && pressed == STUDY ? 1 : 0), 122, hot ? TITLE : PAPER);
    }

    private static Component studyTitle(DocketStudy plan) {
        return !plan.pinned() ? plan.project().title() : plan.marked().size() == 1
                ? tr("study.from",plan.project().title()) : tr("study.group",plan.marked().size());
    }

    private void studyHelp(GuiGraphicsExtractor g, DocketStudy plan) {
        var tips = new java.util.ArrayList<Component>();
        tips.add(studyTitle(plan));
        for (var line : plan.shortfall()) {
            var name = line.item().getDefaultInstance().getHoverName();
            tips.add(tr(line.external() ? "study.extra" : "itemCount", name, line.units().toString()));
            if (line.capped()) tips.add(tr("study.cap", line.target()));
            if (line.scheduled() > 0) tips.add(tr("study.scheduled", line.scheduled()));
        }
        tips.add(tr(plan.pinned() ? "study.notice" : "study.note"));
        if (currentStudy != null && markedStudy != null)
            tips.add(tr(plan.pinned() ? "study.swap" : "study.show"));
        if (!draft.fits(plan.order())) tips.add(tr("twelve"));
        else if (draft.size() > 0) tips.add(tr("study.merge"));
        g.setComponentTooltipForNextFrame(font, tips, g.mouseX(), g.mouseY());
    }

    private void dial(GuiGraphicsExtractor g, int over) {
        if (canDraw()) {
            boolean pinned = draft.tool(draft.selected()) != 0;
            box(g, 165, 128, 30, 18, over == DRAWING ? TITLE : pinned ? WRITING : NAVY);
            box(g, 166, 144, 28, 2, pinned ? MINT : COPPER);
            middle(g, tr("die"), 166, 132, 28, over == DRAWING ? INK : TITLE);
        } else text(g, tr("qty"), 165, 133, 30, INK);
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
    }

    private void help(GuiGraphicsExtractor g, int over) {
        if (spread != null && over < 0x600) {
            spread.help(g, over);
            return;
        }
        if (over == RUN) {
            g.setTooltipForNextFrame(tr("run.hint"), g.mouseX(), g.mouseY());
            return;
        }
        if (over == STUDY && study != null) {
            studyHelp(g, study);
            return;
        }
        if (over == ESTIMATE) {
            g.setTooltipForNextFrame(tr(reading() ? "resume"
                    : draft.size() == 0 ? "newDraft" : "estimateHelp"), g.mouseX(), g.mouseY());
            return;
        }
        if (press != null && over != BACK) {
            press.help(g, over);
            return;
        }
        boolean row = over >= LINE && over < BACK;
        if (margin != null && !row && over != BACK && over != USE) {
            if (!margin.detail(g, over)) g.setTooltipForNextFrame(margin.help(over), g.mouseX(), g.mouseY());
            return;
        }
        if (over < TABS || row) {
            int id = row ? over - LINE : over;
            int have = KitOrder.carrying(pack, parts[id].getItem()), n = draft.quantity(id);
            var name = parts[id].getHoverName();
            if (draft.tool(id) != 0) name = tr("dieProduct", name, KitOrder.drawingLabel(draft.tool(id)));
            Component part = tr("itemCount", name, n);
            Component due = tr("lineShort", have, Math.max(0, n - have));
            Component tip = tr(margin != null ? "tapEstimate" : row ? "tapRow" : draft.full(id) ? "twelve" : "tapParts");
            var tech = n > 0 && have >= n ? null : KitScreen.missing(parts[id].getItem());
            var lines = tech == null ? List.of(part, due, tip) : List.of(part, due, KitScreen.requirement(tech), tip);
            g.setComponentTooltipForNextFrame(font, lines, g.mouseX(), g.mouseY());
            return;
        }
        Component label = switch (over) {
            case DRAWING -> tr("dieHelp");
            case LOOKUP -> tr("lookup");
            case BACK -> tr("close");
            case RESTORE -> tr("undo");
            case CLEAR -> tr("wipe");
            case USE -> tr("commit");
            case FIELD, LESS, MORE -> tr("enter");
            case PREVIOUS, NEXT -> {
                int tab = group(over == NEXT ? 1 : -1);
                yield tr("range", tab + 1, Math.min(pages, tab + VISIBLE));
            }
            default -> tabTitle(over - TABS);
        };
        g.setTooltipForNextFrame(label, g.mouseX(), g.mouseY());
    }
}
