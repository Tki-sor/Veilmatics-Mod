package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.MachinePortsMenu;
import io.github.tki_sor.veilmatics.server.SalvageBenchBlock.Job;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.SalvageBenchBlock.*;

/// The selected machine and the protected stock form a single order. Do
/// not start a newly selected job while the operator is still choosing a floor.
final class SalvagePicker {
    private static final int TOGGLE = -1, APPLY = -2, ANY = -3;
    private static final int[] STEPS = {0, 1, 2, 4, 8, 16, 32, 64};
    private static final int ROW = 100;
    private static final int FACE = 0xff1a343e, BRASS = 0xffb36c43, RIM = 0xff3f6470;
    private static final String KEY = "screen.veilmatics.salvage_bench.";
    private int draft, initial;
    boolean open;

    record Pad(int id, int x, int y, int width, int height, Component name) {}

    List<Pad> controls() {
        var keys = new ArrayList<Pad>();
        keys.add(new Pad(TOGGLE, 97, 2, 105, 16, Component.translatable(KEY + "pick")));
        for (var job : Job.ALL) {
            int n = job.ordinal();
            keys.add(new Pad(n, 6 + 16 * n, 24, 16, 20, SalvageGauge.stock(job).worn().getHoverName()));
        }
        keys.add(new Pad(ANY, 6, 48, 50, 18, Component.translatable(KEY + "all")));
        keys.add(new Pad(APPLY, 148, 48, 50, 18, Component.translatable("gui.done")));
        for (int i = 0; i < STEPS.length; ++i)
            keys.add(new Pad(ROW + STEPS[i], 46 + 19 * i, 73, 19, 18, Component.literal(String.valueOf(STEPS[i]))));
        return keys;
    }

    void sync(MachinePortsMenu menu) {
        if (!menu.editable() || menu.salvageOrder() != initial) open = false;
    }

    boolean visible(Pad pad) { return open || pad.id == TOGGLE; }
    boolean enabled(Pad pad) { return pad.id < ROW || choice(draft) != null; }

    int press(MachinePortsMenu menu, Pad pad) {
        if (!menu.editable() || !visible(pad) || !enabled(pad)) return -1;
        if (pad.id == TOGGLE) {
            open = !open;
            draft = initial = menu.salvageOrder();
        } else if (menu.salvageOrder() != initial) {
            open = false;
        } else if (pad.id == APPLY) {
            open = false;
            return menu.requestSalvage(draft);
        } else if (pad.id == ANY) {
            draft = 0;
        } else if (pad.id >= ROW) {
            draft = order(choice(draft), pad.id - ROW);
        } else {
            draft = order(Job.ALL.get(pad.id), draft < 0 ? 0 : keep(draft));
        }
        return -1;
    }

    void plate(GuiGraphicsExtractor g) {
        g.fill(3, 20, 201, 95, INK);
        g.outline(3, 20, 201, 95, RIM);
        var job = choice(draft);
        if (job != null) {
            var parts = SalvageGauge.stock(job);
            g.item(parts.worn(), 60, 49);
            g.fill(79, 56, 90, 57, GOLD);
            for (int i = 0; i < 4; ++i) g.fill(89 - i, 56 - i, 90 - i, 57 + i, GOLD);
            drawItem(g, parts.main(), 94);
            drawItem(g, parts.spare(), 124);
            g.fill(114, 56, 121, 57, SILVER);
            g.fill(117, 53, 118, 60, SILVER);
        }
        text(g, Component.translatable(KEY + "keep"), 25, 78, 36, job == null ? RIM : SILVER);
    }

    private static void drawItem(GuiGraphicsExtractor g, ItemStack stack, int x) {
        g.item(stack, x, 49);
        if (stack.getCount() > 1) g.itemDecorations(Minecraft.getInstance().font, stack, x, 49);
    }

    void draw(GuiGraphicsExtractor g, MachinePortsMenu menu, Pad pad, int x, int y, boolean hover) {
        int id = pad.id, w = pad.width, h = pad.height;
        var job = choice(open ? draft : menu.salvageOrder());
        boolean icon = id >= 0 && id < ROW;
        boolean chosen = icon ? job != null && job.ordinal() == id
                : id == ANY ? draft == 0 : id >= ROW ? job != null && keep(draft) == id - ROW : id == APPLY;
        int rim = hover ? GOLD : chosen || id == TOGGLE && job != null ? MINT : RIM;
        g.fill(x, y, x + w, y + h, chosen ? 0xff275450 : hover ? 0xff2b4851 : FACE);
        if (icon) {
            g.item(SalvageGauge.stock(Job.ALL.get(id)).worn(), x, y + 2);
            g.fill(x + 1, y + h - 2, x + w - 1, y + h, chosen || hover ? rim : INK);
        } else if (id == TOGGLE) {
            var label = open ? Component.translatable("gui.cancel") : job == null
                    ? Component.translatable(KEY + "all") : SalvageGauge.stock(job).worn().getHoverName();
            if (!open && job != null) g.item(SalvageGauge.stock(job).worn(), x, y);
            int shift = !open && job != null ? 16 : 0;
            centered(g, label, x + shift, y, w - shift - 13, h, rim);
            for (int n = 0; n < 4; n++) {
                int dy = open ? 9 - n : 6 + n;
                g.fill(x + w - 11 + n, y + dy, x + w - 4 - n, y + dy + 1, rim);
            }
            g.fill(x, y + h - 1, x + w, y + h, open ? BRASS : rim);
        } else {
            centered(g, pad.name, x, y, w, h, !enabled(pad) ? RIM : chosen || hover ? rim : PAPER);
            g.fill(x + 1, y + h - 2, x + w - 1, y + h, chosen || hover ? rim : INK);
        }
        if (!hover) return;
        var tip = id >= ROW ? Component.translatable(KEY + "protect", id - ROW)
                : id == TOGGLE && !open ? Component.translatable(KEY + "pick")
                : icon ? pad.name : null;
        if (tip != null) g.setComponentTooltipForNextFrame(Minecraft.getInstance().font,
                List.of(tip), g.mouseX(), g.mouseY());
    }

    private static void centered(GuiGraphicsExtractor g, Component label, int x, int y, int w, int h, int color) {
        text(g, label, x + w / 2, y + (h - 8) / 2, w - 2, color);
    }
}
