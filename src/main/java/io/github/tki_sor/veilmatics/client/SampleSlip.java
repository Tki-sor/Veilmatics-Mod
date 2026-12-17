package io.github.tki_sor.veilmatics.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tki_sor.veilmatics.research.TechTree;
import io.github.tki_sor.veilmatics.server.StudyIssue;
import io.github.tki_sor.veilmatics.server.StudyIssue.Status;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

/// In front of the actual kitting menu, not a craft recipe or a second
/// inventory. Only the server's quoted column can be picked, never the whole
/// backlog of a study or any materials for later studies.
final class SampleSlip extends Screen implements WorkshopSurface {
    private static final int W = 272, ROW = 22;
    private static final int BACK = 1, RECHECK = 2, TAKE = 3, NEXT = 4, PREVIOUS = 5;
    private static final int INK = 0xFF3E372F, PAPER = 0xFFF2E6CA, SHADE = 0xFFE5D5B5;
    private static final int NAVY = 0xFF152B33, TEAL = 0xFF196558, MINT = 0xFF9EE9CB;
    private static final int WARN = 0xFF96462C, GOLD = 0xFFFFBA75;
    private final KitScreen bench;
    private @Nullable StudyIssue slip;
    private ItemStack[] icons = new ItemStack[0];
    private int left, top, h, page, pages, timeout, pressed;
    private float scale;

    static Component tr(String id, Object... args) {
        return Component.translatable("screen.veilmatics.issue." + id, args);
    }

    SampleSlip(KitScreen bench) {
        super(tr("title"));
        this.bench = bench;
    }

    @Override protected void init() {
        if (slip == null && timeout == 0) ask(0, 0);
        place();
    }

    private void place() {
        pressed = 0;
        h = 88 + ROW * Math.max(1, icons.length);
        scale = Math.min(1f, Math.min(width / (float) W, height / (float) h));
        left = Math.round((width - W * scale) / 2);
        top = Math.round((height - h * scale) / 2);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() {
        if (minecraft.gui.screen() == this) minecraft.gui.popScreenLayer();
    }

    @Override public void tick() {
        if (!bench.atBench()) onClose();
        if (timeout > 0 && --timeout == 0) {
            slip = null;
            icons = new ItemStack[0];
            place();
        }
    }

    private void ask(int target, int ticket) {
        if (timeout != 0 || !bench.atBench()) return;
        timeout = 80;
        page = target;
        ClientPacketDistributor.sendToServer(new StudyIssue.Ask(bench.getMenu().containerId, page, ticket));
    }

    void accept(StudyIssue answer) {
        if (timeout == 0 || !bench.atBench() || answer.menuId() != bench.getMenu().containerId
                || answer.page() != page) return;
        timeout = 0;
        slip = answer;
        var topic = TechTree.find(answer.project());
        pages = topic == null ? 1 : Math.ceilDiv(topic.costs().size(), StudyIssue.ROWS);
        icons = answer.rows().stream().map(line -> line.item().getDefaultInstance()).toArray(ItemStack[]::new);
        place();
    }

    private boolean stale() {
        var state = ResearchClient.view();
        return slip != null && (state.paused() || !slip.project().equals(state.project()));
    }

    private int hit(double mouseX, double mouseY) {
        float x = (float) (mouseX - left) / scale, y = (float) (mouseY - top) / scale;
        if (y < h - 28 || y >= h - 8) return 0;
        if (x >= 8 && x < 62) return BACK;
        if (timeout > 0) return 0;
        if (x >= 68 && x < 122) return RECHECK;
        if (pages > 1 && x >= 126 && x < 176) {
            if (x < 141 && page > 0) return PREVIOUS;
            if (x >= 161 && page + 1 < pages) return NEXT;
        }
        return x >= 180 && x < 264 && slip != null && slip.ticket() != 0 && !stale() ? TAKE : 0;
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        pressed = event.isLeftMouse() ? hit(event.x(), event.y()) : 0;
        return true;
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        int key = pressed;
        pressed = 0;
        if (!event.isLeftMouse() || key == 0 || hit(event.x(), event.y()) != key) return true;
        switch (key) {
            case BACK -> onClose();
            case RECHECK -> ask(stale() ? 0 : page, 0);
            case TAKE -> { if (slip != null) ask(page, slip.ticket()); }
            case NEXT -> ask(page + 1, 0);
            case PREVIOUS -> ask(page - 1, 0);
        }
        return true;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE || minecraft.options.keyInventory.matches(event)) onClose();
        return true;
    }

    private void middle(GuiGraphicsExtractor g, Component label, int x, int y, int w, int color) {
        WorkshopHud.text(g, label, x + Math.max(0, (w - font.width(label)) / 2), y, w, color);
    }

    private void button(GuiGraphicsExtractor g, int x, int w, Component text, int key, int hot, boolean enabled) {
        int tint = !enabled ? 0xFFA89E8A : hot == key ? 0xFF28776D : key == TAKE ? TEAL : NAVY;
        g.fill(x, h - 28, x + w, h - 8, INK);
        g.fill(x, h - 28, x + w, h - 10, tint);
        middle(g, text, x + 2, h - 23 + (pressed == key && hot == key ? 1 : 0), w - 4, enabled ? PAPER : INK);
    }

    private Component note() {
        if (timeout > 0) return tr("waiting");
        if (slip == null || slip.status() == Status.BUSY) return tr("busy");
        if (slip.status() == Status.TAKEN) return tr("carried", slip.count());
        if (stale() || slip.status() == Status.CHANGED) return tr("changed");
        if (slip.count() > 0) return tr("manual");
        if (slip.rows().stream().anyMatch(row -> row.wanted() > 0 && row.available() > 0)) return tr("space");
        return slip.rows().stream().anyMatch(row -> row.wanted() > 0) ? tr("empty") : tr("enough");
    }

    private static Component qty(int n, int cap) {
        return Component.literal(n > cap ? cap + "+" : Integer.toString(n));
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        if (!bench.atBench()) return;
        int hot = hit(g.mouseX(), g.mouseY());
        g.fill(0, 0, width, height, 0xB5081319);
        g.pose().pushMatrix();
        g.pose().translate(left, top);
        g.pose().scale(scale);
        g.fill(0, 2, W, h, 0xFF0C191E);
        g.fill(2, 2, W - 2, h - 3, PAPER);
        g.fill(2, 0, W - 2, 23, NAVY);
        g.fill(2, 0, 5, 23, GOLD);
        WorkshopHud.text(g, title, 10, 7, 81, GOLD);
        var topic = slip == null ? null : TechTree.find(slip.project());
        if (topic != null) WorkshopHud.text(g, topic.title(), 96, 7, 169, MINT);
        WorkshopHud.text(g, tr("part"), 11, 28, 95, INK);
        middle(g, tr("held"), 107, 28, 39, INK);
        middle(g, tr("due"), 146, 28, 39, WARN);
        middle(g, tr("bay"), 185, 28, 39, INK);
        middle(g, tr(slip != null && slip.status() == Status.TAKEN ? "moved" : "pick"), 224, 28, 40, TEAL);
        int hover = -1;
        if (slip != null) for (int i = 0; i < icons.length; i++) {
            int y = 41 + i * ROW;
            var line = slip.rows().get(i);
            if ((g.mouseX() - left) / scale >= 8 && (g.mouseX() - left) / scale < 264
                    && (g.mouseY() - top) / scale >= y && (g.mouseY() - top) / scale < y + ROW) hover = i;
            g.fill(8, y, 224, y + ROW - 1, hover == i ? 0xFFFFF2D6 : SHADE);
            g.fill(224, y, 264, y + ROW - 1, line.take() > 0 ? TEAL : 0xFFD2C7AD);
            g.item(icons[i], 10, y + 2);
            WorkshopHud.text(g, icons[i].getHoverName(), 30, y + 6, 76, INK);
            int moved = slip.status() == Status.TAKEN ? line.take() : 0;
            int due = line.wanted() - moved;
            middle(g, qty(line.carried() + moved, 9999), 107, y + 6, 39, INK);
            middle(g, qty(due, 9999), 146, y + 6, 39, due > 0 ? WARN : INK);
            middle(g, qty(line.available() - moved, 99), 185, y + 6, 39, INK);
            middle(g, qty(line.take(), 64), 224, y + 6, 40, line.take() > 0 ? PAPER : INK);
        }
        WorkshopHud.text(g, note(), 9, h - 43, 254, INK);
        button(g, 8, 54, Component.translatable("gui.back"), BACK, hot, true);
        button(g, 68, 54, tr("again"), RECHECK, hot, timeout == 0);
        if (pages > 1) {
            button(g, 126, 15, Component.literal("<"), PREVIOUS, hot, timeout == 0 && page > 0);
            middle(g, Component.literal(String.valueOf(page + 1)), 141, h - 23, 20, INK);
            button(g, 161, 15, Component.literal(">"), NEXT, hot, timeout == 0 && page + 1 < pages);
        }
        int count = slip == null ? 0 : slip.count();
        boolean active = timeout == 0 && slip != null && slip.ticket() > 0 && !stale();
        button(g, 180, 84, active ? tr("take", count) : tr("takeNone"), TAKE, hot, active);
        g.pose().popMatrix();
        if (hover >= 0 || hot == TAKE) {
            var label = hover < 0 ? title : icons[hover].getHoverName();
            g.setComponentTooltipForNextFrame(font, List.of(label, tr("deduct"), tr("pack")), g.mouseX(), g.mouseY());
        }
    }
}
