package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.bootstrap.ContentRegistry;
import io.github.tki_sor.veilmatics.server.DocketRun;
import io.github.tki_sor.veilmatics.server.KitOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

import static io.github.tki_sor.veilmatics.client.WorkshopHud.text;

/// The paper half of an open Work Order. Nothing is spent while flipping
/// through the individual sheets. The stamp is armed only for the exact
/// quantities in view; the server will check their dies and paper stock.
final class DocketSpread {
    private static final int BACK = 0x582, SEND = 0x583, SHEET = 0x590;
    private static final int INK = 0xFF342D28, WAX = 0xFF914025, COPPER = 0xFFFFBA78;
    private static final int PAPER = 0xFFF1DDB1, FOLD = 0xFFC1A474, BAND = 0xFF125B55;
    private static final int START = 32, PITCH = 24, LEFT = 165, WIDTH = 132;
    private static final ItemStack PULP = new ItemStack(Items.PAPER);
    private final Inventory inventory;
    private final @Nullable DocketRun run;
    private final Component issue;
    private final boolean creative;
    private int outstanding, before;
    private boolean received, stale;

    DocketSpread(DocketRun.Plan plan, Inventory inventory) {
        this.inventory = inventory;
        var player = Minecraft.getInstance().player;
        creative = player != null && player.hasInfiniteMaterials();
        run = plan.run();
        issue = plan.problem() == null ? Component.empty() : tr(plan.problem().name().toLowerCase(Locale.ROOT));
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("screen.veilmatics.kit.run." + key, args);
    }

    private static void center(GuiGraphicsExtractor g, Component label, int x, int y, int width, int ink) {
        int delta = Math.max(0, (width - Minecraft.getInstance().font.width(label)) / 2);
        text(g, label, x + delta, y, width, ink);
    }

    private int copies(DocketRun expected) {
        int count = 0;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++)
            if (expected.equals(inventory.getItem(i).get(ContentRegistry.PRINT_RUN.get()))) ++count;
        return count;
    }

    boolean editable() { return outstanding == 0 && !received && !stale; }

    void tick() {
        if (outstanding > 0 && run != null) {
            if (copies(run) > before) {
                received = true;
                outstanding = 0;
            } else if (--outstanding == 0) stale = true;
        }
    }

    int hit(int a, int b) {
        if (a >= 277 && a < 298 && b >= 9 && b < 28) return BACK;
        if (a < LEFT || a >= LEFT + WIDTH) return -1;
        if (b >= 150 && b < 173) return SEND;
        if (run != null && b >= START && b < START + run.pages().size() * PITCH) return SHEET + (b - START) / PITCH;
        return -1;
    }

    /// Return true to unfold the original draft again, with its focus intact.
    boolean click(int key, int id, DocketMargin source) {
        if (key == BACK || key == SEND && (received || stale || run == null)) return true;
        if (key != SEND || run == null || outstanding != 0 || !run.fits(inventory, creative)) return false;
        if (!run.equals(source.arrange().run())) {
            stale = true;
            return false;
        }
        before = copies(run);
        outstanding = 60;
        ClientPacketDistributor.sendToServer(new DocketRun.Stamp(id, run, source.stockedParts()));
        return false;
    }

    private static void sheet(GuiGraphicsExtractor g, int x, int y, DocketRun run, int index, boolean over) {
        var rows = run.pages().get(index).rows();
        boolean last = index == run.pages().size() - 1;
        int stripe = last ? WAX : BAND;
        g.fill(x, y + 2, x + WIDTH, y + 22, FOLD);
        g.fill(x, y, x + WIDTH, y + 20, over ? 0xFFFFF1C9 : 0xFFFFE9BD);
        g.fill(x, y, x + 13, y + 20, stripe);
        center(g, Component.literal(Integer.toString(index + 1)), x, y + 6, 13, PAPER);
        if (!last) {
            g.fill(x + 5, y + 17, x + 8, y + 25, stripe);
            g.fill(x + 4, y + 20, x + 9, y + 22, stripe);
        }
        int a = x + 16;
        int end = x + WIDTH - 2;
        for (int i = 0; i < rows.size(); i++) {
            var item = rows.get(i);
            var amount = Component.literal("×" + item.target());
            int w = 18 + Minecraft.getInstance().font.width(amount);
            int reserved = i + 1 < rows.size() ? 20 : 0;
            if (a + w + reserved > end) {
                text(g, Component.literal("+" + (rows.size() - i)), a, y + 6, end - a, stripe);
                break;
            }
            var stack = item.item().getDefaultInstance();
            g.item(stack, a, y + 2);
            if (rows.size() == 1) {
                int number = end - w + 18;
                text(g, stack.getHoverName(), a + 19, y + 6, number - a - 20, INK);
                text(g, amount, number, y + 6, end - number, stripe);
            } else text(g, amount, a + 17, y + 6, w - 16, INK);
            a += w + 3;
        }
    }

    void draw(GuiGraphicsExtractor g, int over) {
        g.fill(159, 7, 301, 179, PAPER);
        g.fill(163, 10, 297, 27, INK);
        text(g, tr("title"), 167, 14, 105, PAPER);
        center(g, Component.literal("×"), 277, 14, 20, over == BACK ? COPPER : PAPER);
        if (run == null) {
            var font = Minecraft.getInstance().font;
            int y = 65;
            for (var line : font.split(issue, 122)) {
                g.text(font, line, 169, y, WAX, false);
                y += 12;
            }
        } else {
            for (int i = 0; i < run.pages().size(); i++)
                sheet(g, LEFT, START + PITCH * i, run, i, over == SHEET + i);
            center(g, tr(received ? "load" : stale ? "changed" : "add"), LEFT, 133, WIDTH, INK);
        }
        boolean done = run == null || received || stale;
        boolean enabled = done || outstanding == 0 && run != null && run.fits(inventory, creative);
        int color = !enabled ? FOLD : over == SEND ? 0xFF803119 : BAND;
        g.fill(LEFT, 150, LEFT + WIDTH, 173, INK);
        g.fill(LEFT, 150, LEFT + WIDTH, 171, color);
        if (run == null || done || outstanding > 0) {
            center(g, tr(received ? "printed" : outstanding > 0 ? "sending" : "back"), LEFT, 156, WIDTH, PAPER);
        } else {
            g.item(PULP, LEFT + 4, 152);
            text(g, Component.literal("×" + run.pages().size()), LEFT + 23, 156, 20, enabled ? PAPER : WAX);
            g.fill(LEFT + 42, 153, LEFT + 43, 168, enabled ? 0xFF73AD98 : INK);
            center(g, tr(enabled ? "stamp" : "short"), LEFT + 44, 156, WIDTH - 45, enabled ? PAPER : INK);
        }
    }

    void help(GuiGraphicsExtractor g, int key) {
        if (run == null || key == BACK) return;
        List<Component> tips = new ArrayList<>();
        if (key >= SHEET && key < SHEET + run.pages().size()) {
            int i = key - SHEET;
            tips.add(tr(i + 1 == run.pages().size() ? "final" : "parts", i + 1));
            for (var order : run.pages().get(i).rows()) {
                var name = order.item().getDefaultInstance().getHoverName();
                var row = Component.literal(order.target() + " × ").append(name);
                if (order.tool() != 0) row.append("  /  ").append(KitOrder.drawingLabel(order.tool()));
                tips.add(row);
            }
        } else if (key == SEND && !received && !stale && outstanding == 0) {
            if (creative) tips.add(tr("creative"));
            else tips.add(tr(run.fits(inventory, false) ? "pay" : "paper", run.pages().size()));
            tips.add(tr("route"));
        }
        if (!tips.isEmpty()) g.setComponentTooltipForNextFrame(Minecraft.getInstance().font, tips, g.mouseX(), g.mouseY());
    }

    record Ink(DocketRun run) implements ClientTooltipComponent {
        @Override public int getWidth(Font font) { return WIDTH; }
        @Override public int getHeight(Font font) { return PITCH * run.pages().size() + 15; }
        @Override public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor g) {
            for (int i = 0; i < run.pages().size(); i++) sheet(g, x, y + PITCH * i, run, i, false);
            center(g, tr("load"), x, y + PITCH * run.pages().size() + 1, WIDTH, COPPER);
        }
    }
}
