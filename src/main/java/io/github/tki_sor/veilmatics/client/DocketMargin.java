package io.github.tki_sor.veilmatics.client;

import io.github.tki_sor.veilmatics.server.DocketRun;
import io.github.tki_sor.veilmatics.server.KitOrder;
import io.github.tki_sor.veilmatics.server.KitQuote;
import io.github.tki_sor.veilmatics.simulation.AssemblyClock;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
    private static final int DIRECT = ALL + 4, PREPARE = DIRECT + 1, JOBS = DIRECT + 2;

    private final KitQuote quote;
    private final Inventory pack;
    private final ItemStack[] products;
    private int focus = -1, sheet, ticks, mode = DIRECT;
    private boolean subtract = true;
    private MaterialForecast forecast;
    private final Set<Item> supplied = new HashSet<>();

    DocketMargin(KitQuote quote, Inventory pack, ItemStack[] products) {
        this.quote = quote;
        this.pack = pack;
        this.products = products;
        forecast = MaterialForecast.calculate(quote, pack, subtract, focus, mode != DIRECT, supplied);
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
    boolean supportsRun() { return !quote.tools().isEmpty(); }
    DocketRun.Plan arrange() { return DocketRun.plan(quote, subtract ? pack : null, focus, supplied); }

    void pressPage(int id) {
        if (id == PREV || id == NEXT) press(id);
    }

    List<Item> stockedParts() {
        return forecast.jobs().stream().filter(MaterialForecast.Job::supplied).map(MaterialForecast.Job::product).toList();
    }

    boolean toggleStock(int id) {
        if (mode != JOBS || id < PART || id - PART >= forecast.jobs().size()) return false;
        var part = forecast.jobs().get(id - PART).product();
        if (!supplied.add(part)) supplied.remove(part);
        int page = sheet;
        calculate();
        sheet = Math.min(page, pages() - 1);
        return true;
    }

    void showRun() {
        mode = JOBS;
        calculate();
    }

    int pageHit(int a, int b) {
        int id = hit(a, b);
        return id == PREV || id == NEXT || id >= PART ? id : -1;
    }

    private int size() { return mode == JOBS ? forecast.jobs().size() : forecast.inputs().size(); }
    int pages() { return Math.max(1, Math.ceilDiv(size(), PAGE)); }

    void turn(int step) { sheet = Math.floorMod(sheet + step, pages()); }

    private void calculate() {
        forecast = MaterialForecast.calculate(quote, pack, subtract, focus, mode != DIRECT, supplied);
        sheet = 0;
    }

    void focus(int key) {
        focus = key == focus ? -1 : key;
        calculate();
    }

    void press(int id) {
        if (toggleStock(id)) return;
        switch (id) {
            case CARRY -> {
                subtract = !subtract;
                calculate();
            }
            case ALL -> focus(-1);
            case DIRECT, PREPARE, JOBS -> {
                if (id == mode || id != DIRECT && quote.tools().isEmpty()) return;
                mode = id;
                calculate();
            }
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
            if (index < size()) return PART + index;
        }
        if (b >= 167 && b < 181) return DIRECT + (a - 7) / 48;
        return -1;
    }

    private Item example(MaterialForecast.Material item) {
        var list = item.options().alternatives();
        return list.get(Math.floorMod(ticks / 30, list.size()));
    }

    /// The cell itself has room for four digits. Exact quantities, including
    /// non-round inventory targets, remain available on hover.
    private static String amount(BigInteger value) {
        String s = value.toString();
        if (s.length() <= 4) return s;
        int e = (s.length() - 1) / 3;
        String prefix = switch (e) {
            case 1 -> "k"; case 2 -> "M"; case 3 -> "G"; case 4 -> "T"; default -> "e" + e * 3;
        };
        return s.substring(0, s.length() - e * 3) + prefix;
    }

    private void mode(GuiGraphicsExtractor g, int key, String name, int over) {
        int left = 7 + 48 * (key - DIRECT);
        boolean selected = mode == key;
        boolean enabled = key == DIRECT || !quote.tools().isEmpty();
        g.fill(left, 167, left + 47, 181, enabled && key == over ? STEEL : selected ? BLUE : NAVY);
        if (selected) g.fill(left + 1, 179, left + 46, 181, key == DIRECT ? GREEN : ORANGE);
        center(g, tr(name), left, 169, 47, !enabled ? STEEL : selected ? INK : DIM);
    }

    void draw(GuiGraphicsExtractor g, int over) {
        var list = forecast.inputs();
        g.fill(7, 7, 77, 27, over == ALL ? STEEL : BLUE);
        g.fill(79, 7, 150, 27, over == CARRY ? STEEL : BLUE);
        if (focus < 0) g.fill(8, 25, 76, 27, ORANGE);
        if (subtract) g.fill(80, 25, 149, 27, GREEN);
        center(g, tr("all"), 8, 12, 68, INK);
        center(g, tr(subtract ? "cut" : "whole"), 80, 12, 69, GREEN);
        var heading = focus < 0 ? tr(mode == JOBS ? "cutList" : mode == PREPARE ? "stockList" : "input") : products[focus].getHoverName();
        if (pages() > 1) heading = Component.literal((sheet + 1) + "/" + pages() + "  ").append(heading);
        center(g, heading, 26, 32, 105, INK);
        if (pages() > 1) {
            center(g, Component.literal("<"), 8, 32, 17, over == PREV ? INK : ORANGE);
            center(g, Component.literal(">"), 131, 32, 17, over == NEXT ? INK : ORANGE);
        }
        g.fill(7, 45, 151, 139, NAVY);
        for (int i = 0; i < PAGE; i++) {
            int a = 7 + 48 * (i % 3), b = 46 + 23 * (i / 3);
            int index = sheet * PAGE + i;
            if (index >= size()) {
                g.fill(a + 17, b + 11, a + 31, b + 12, BLUE);
                continue;
            }
            boolean job = mode == JOBS;
            boolean any = !job && list.get(index).options().alternatives().size() > 1;
            var icon = job ? forecast.jobs().get(index).product() : example(list.get(index));
            boolean stock = job && forecast.jobs().get(index).supplied();
            var quantity = stock ? forecast.jobs().get(index).output()
                    : job ? forecast.jobs().get(index).batches() : list.get(index).amount();
            g.fill(a + 1, b + 1, a + 47, b + 22, over == PART + index ? STEEL : BLUE);
            if (stock) {
                // The raised edge becomes a shelf. The amount is the number
                // of pieces to fetch, not the number of manufacturing cycles.
                g.fill(a + 2, b + 20, a + 46, b + 22, GREEN);
                g.fill(a + 2, b + 17, a + 4, b + 20, GREEN);
                g.fill(a + 44, b + 17, a + 46, b + 20, GREEN);
            } else if (any || job) g.fill(a + 2, b + 1, a + 18, b + 3, ORANGE);
            g.item(icon.getDefaultInstance(), a + 2, b + 4);
            center(g, Component.literal(amount(quantity)), a + 19, b + 7, 27, stock ? GREEN : any || job ? ORANGE : INK);
        }
        int unknown = forecast.unknown();
        if (size() == 0) center(g, tr(unknown > 0 ? "noFormula"
                : mode == JOBS && forecast.batches() > 0 ? "noCuts" : "noDeficit"), 8, 82, 141, GREEN);
        var plan = mode == JOBS ? tr("batchSplit", amount(forecast.cuts()), forecast.batches())
                : forecast.spare() == 0 && forecast.batches() > 0 ? tr("noSurplus", forecast.batches())
                : tr("surplus", forecast.batches(), forecast.spare());
        center(g, plan, 7, 143, 144, GREEN);
        if (unknown > 0) center(g, tr("unresolved", unknown), 7, 156, 144, ORANGE);
        else if (mode != DIRECT && forecast.batches() > 0)
            center(g, tr("work", EngineeringUnits.energy(forecast.energy().doubleValue())), 7, 156, 144, ORANGE);
        else center(g, tr("tapEstimate"), 7, 156, 144, DIM);
        mode(g, DIRECT, "direct", over);
        mode(g, PREPARE, "prep", over);
        mode(g, JOBS, "jobs", over);
    }

    Component help(int key) {
        return switch (key) {
            case ALL -> tr("wholeHelp");
            case CARRY -> tr("cutHelp");
            case DIRECT -> tr("oneStage");
            case PREPARE, JOBS -> tr("noTools");
            case PREV, NEXT -> tr("turn");
            default -> tr("tapEstimate");
        };
    }

    boolean detail(GuiGraphicsExtractor g, int key) {
        if (key < PART && (key != PREPARE && key != JOBS || quote.tools().isEmpty())) return false;
        var content = new ArrayList<Component>();
        if (key == PREPARE || key == JOBS) {
            content.add(tr(key == PREPARE ? "prepHelp" : "jobsHelp"));
            content.add(tr("prepScope"));
            content.add(tr("workHelp", EngineeringUnits.energy(AssemblyClock.BATCH_J)));
        } else if (mode == JOBS) {
            var job = forecast.jobs().get(key - PART);
            content.add(tr("itemCount", job.product().getDefaultInstance().getHoverName(), job.output().toString()));
            if (!job.supplied()) content.add(tr("prepLeft", job.batches().toString(), job.spare().toString()));
            content.add(tr(job.supplied() ? "run.make" : "run.useStock").copy().withColor(job.supplied() ? ORANGE : GREEN));
            addUses(content, job.where());
        } else {
            var input = forecast.inputs().get(key - PART);
            var item = example(input);
            content.add(tr("itemCount", item.getDefaultInstance().getHoverName(), input.amount().toString()));
            if (input.options().alternatives().size() > 1) {
                content.add(tr("choice", input.options().alternatives().size()));
            } else if (BigInteger.valueOf(KitOrder.carrying(pack, item)).compareTo(input.amount()) < 0) {
                var tech = KitScreen.missing(item);
                if (tech != null) content.add(KitScreen.requirement(tech));
            }
            addUses(content, input.where());
        }
        g.setComponentTooltipForNextFrame(Minecraft.getInstance().font, content, g.mouseX(), g.mouseY());
        return true;
    }

    private static void addUses(ArrayList<Component> content, java.util.List<MaterialForecast.Part> uses) {
        for (var pair : uses)
            content.add(tr("useOf", pair.product().getDefaultInstance().getHoverName(), pair.amount().toString()));
    }
}
