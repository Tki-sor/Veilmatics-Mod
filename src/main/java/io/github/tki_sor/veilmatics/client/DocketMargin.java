package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.KitOrder;
import io.github.tki_sor.veilmatics.server.KitQuote;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import static io.github.tki_sor.veilmatics.client.WorkshopHud.text;

/// A hinged calculator on the catalogue side. The right-hand ticket is
/// read-only while this leaf is open, to keep the estimate and lines paired.
final class DocketMargin {
    private static final int ALL = 0x600, CARRY = ALL + 1, PREV = ALL + 2, NEXT = ALL + 3, PART = 0x610;
    private static final int NAVY = 0xFF10202A, INK = 0xFFF3E2BE, BLUE = 0xFF254451, STEEL = 0xFF416270;
    private static final int GREEN = 0xFF89E2C9, ORANGE = 0xFFFFB277, DIM = 0xFFA0B7BC;
    private static final int PAGE = 12;

    private final KitQuote quote;
    private final Inventory pack;
    private final ItemStack[] products;
    private int focus = -1, sheet, ticks;
    private boolean subtract = true;
    private MaterialForecast forecast;

    DocketMargin(KitQuote quote, Inventory pack, ItemStack[] products) {
        this.quote = quote;
        this.pack = pack;
        this.products = products;
        forecast = MaterialForecast.calculate(quote, pack, subtract, focus);
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("screen.veilmatics.kit." + key, args);
    }

    private static void center(GuiGraphicsExtractor g, Component label, int a, int b, int w, int color) {
        int offset = Math.max(0, (w - Minecraft.getInstance().font.width(label)) / 2);
        text(g, label, a + offset, b, w, color);
    }

    void tick() { ticks++; }
    int focus() { return focus; }
    int pages() { return Math.max(1, Math.ceilDiv(forecast.inputs().size(), PAGE)); }

    void turn(int step) { sheet = Math.floorMod(sheet + step, pages()); }

    private void calculate() {
        forecast = MaterialForecast.calculate(quote, pack, subtract, focus);
        sheet = 0;
    }

    void focus(int key) {
        focus = key == focus ? -1 : key;
        calculate();
    }

    void press(int id) {
        switch (id) {
            case CARRY -> {
                subtract = !subtract;
                calculate();
            }
            case ALL -> focus(-1);
            case PREV -> turn(-1);
            case NEXT -> turn(1);
        }
    }

    int hit(int a, int b) {
        if (a < 7 || a >= 151) return -1;
        if (b >= 7 && b < 27) return a < 78 ? ALL : CARRY;
        if (b >= 29 && b < 45) return a < 26 ? PREV : a >= 131 ? NEXT : -1;
        if (b >= 46 && b < 138) {
            int index = sheet * PAGE + ((b - 46) / 23) * 3 + (a - 7) / 48;
            if (index < forecast.inputs().size()) return PART + index;
        }
        return -1;
    }

    private Item example(MaterialForecast.Material item) {
        var list = item.options().alternatives();
        return list.get(Math.floorMod(ticks / 30, list.size()));
    }

    void draw(GuiGraphicsExtractor g, int over) {
        var list = forecast.inputs();
        g.fill(7, 7, 77, 27, over == ALL ? STEEL : BLUE);
        g.fill(79, 7, 150, 27, over == CARRY ? STEEL : BLUE);
        if (focus < 0) g.fill(8, 25, 76, 27, ORANGE);
        if (subtract) g.fill(80, 25, 149, 27, GREEN);
        center(g, tr("all"), 8, 12, 68, INK);
        center(g, tr(subtract ? "cut" : "whole"), 80, 12, 69, GREEN);
        center(g, focus < 0 ? tr("input") : products[focus].getHoverName(), 26, 32, 105, INK);
        if (pages() > 1) {
            center(g, Component.literal("<"), 8, 32, 17, over == PREV ? INK : ORANGE);
            center(g, Component.literal(">"), 131, 32, 17, over == NEXT ? INK : ORANGE);
        }
        g.fill(7, 45, 151, 139, NAVY);
        for (int i = 0; i < PAGE; i++) {
            int a = 7 + 48 * (i % 3), b = 46 + 23 * (i / 3);
            int index = sheet * PAGE + i;
            if (index >= list.size()) {
                g.fill(a + 17, b + 11, a + 31, b + 12, BLUE);
                continue;
            }
            var input = list.get(index);
            boolean any = input.options().alternatives().size() > 1;
            g.fill(a + 1, b + 1, a + 47, b + 22, over == PART + index ? STEEL : BLUE);
            if (any) g.fill(a + 2, b + 1, a + 18, b + 3, ORANGE);
            g.item(example(input).getDefaultInstance(), a + 2, b + 4);
            int n = input.amount();
            String qty = n < 10_000 ? Integer.toString(n) : n < 1_000_000 ? n / 1000 + "k" : n / 1_000_000 + "M";
            center(g, Component.literal(qty), a + 19, b + 7, 27, any ? ORANGE : INK);
        }
        int unknown = forecast.unknown();
        if (list.isEmpty()) center(g, tr(unknown > 0 ? "noFormula" : "noDeficit"), 8, 82, 141, GREEN);
        center(g, tr("surplus", forecast.batches(), forecast.spare()), 7, 143, 144, GREEN);
        if (unknown > 0) center(g, tr("unresolved", unknown), 7, 156, 144, ORANGE);
        else center(g, tr("tapEstimate"), 7, 156, 144, DIM);
        g.fill(7, 167, 151, 180, NAVY);
        text(g, tr("oneStage"), 10, 169, 111, INK);
        center(g, Component.literal((sheet + 1) + "/" + pages()), 120, 169, 30, DIM);
    }

    Component help(int key) {
        return switch (key) {
            case ALL -> tr("wholeHelp");
            case CARRY -> tr("cutHelp");
            case PREV, NEXT -> tr("turn");
            default -> tr("tapEstimate");
        };
    }

    boolean detail(GuiGraphicsExtractor g, int key) {
        if (key < PART) return false;
        var input = forecast.inputs().get(key - PART);
        var content = new ArrayList<Component>();
        var item = example(input);
        content.add(tr("itemCount", item.getDefaultInstance().getHoverName(), input.amount()));
        if (input.options().alternatives().size() > 1) {
            content.add(tr("choice", input.options().alternatives().size()));
        } else if (KitOrder.carrying(pack, item) < input.amount()) {
            var tech = KitScreen.missing(item);
            if (tech != null) content.add(KitScreen.requirement(tech));
        }
        for (var pair : input.where())
            content.add(tr("itemCount", pair.product().getDefaultInstance().getHoverName(), pair.amount()));
        g.setComponentTooltipForNextFrame(Minecraft.getInstance().font, content, g.mouseX(), g.mouseY());
        return true;
    }
}
