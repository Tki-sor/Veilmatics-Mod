package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.server.CaseRollerEntity.*;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;
import static mezz.jei.api.recipe.RecipeIngredientRole.INPUT;

import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Stack;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.Transmission;
import io.github.tki_sor.veilmatics.server.KitDocketItem;
import io.github.tki_sor.veilmatics.server.KitOrder;
import io.github.tki_sor.veilmatics.server.SiteCaseItem;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import java.util.Map;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.recipe.IFocusGroup;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// Build slips and delivered cases are themselves browsable. Never enumerate
/// every case of a large order, or imply that a preview creates equipment.
final class StowagePlate extends ProcessPlate {
    private static final Identifier PRESS = texture("case_parts");
    private static final String NOTE = "veilmatics.crew.note", CASE = "veilmatics.crew.box";
    private static final String[] DOCK = {"roller", "desk", "stock"};
    private static final int BACK = 1, NEXT = 2, PART = 3;
    private static final int X = 110, Y = 42, W = 22, H = 20;
    private static final int SEEK_L = 9, SEEK_R = 149;
    private static final Component WATTS = Component.literal(
            EngineeringUnits.power(Electrical.watts(STEP_J, INTERVAL)));

    private static KitDocketItem.Bill example() {
        return new KitDocketItem.Bill(KitOrder.forEquipment(Map.of(
                FLUID_PIPE_ITEM.get(), 13, POWER_CABLE_ITEM.get(), 36,
                SHAFT_ITEM.get(), 8, WATER_WHEEL_ITEM.get(), 2,
                BELT_ITEM.get(), 21, SERVICE_DECK_ITEM.get(), 12)));
    }

    static MachineRecipe recipe() {
        var batch = example().page(0);
        int seal = strokes(batch.size());
        return card(Machine.WAREHOUSING, "case_exchange", "cases.title",
                List.of(stack(Port.LEFT, SITE_CASE.get(), 1)),
                List.of(stack(Port.TOP, CASE_ROLLER_ITEM.get(), 1),
                        stack(Port.FRONT, DISPATCH_TABLE_ITEM.get(), 1),
                        new Stack(Port.BOTTOM, List.of(WORKS_CRATE_ITEM.get(), PALLET_RACK_ITEM.get(), Items.BARREL), 1),
                        stack(Port.REAR, SITE_DOCKET.get(), 1)),
                List.of(stack(Port.RIGHT, SITE_CASE.get(), 1)),
                new ProcessStats(ProcessStats.Power.GRID_IN, seal * STEP_J, seal * INTERVAL, releases(batch) * INTERVAL),
                text("cases.lesson"), text("cases.live"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < DOCK.length; i++)
            builder.addSlot(CRAFTING_STATION, 4 + 20 * i, 23).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("cases." + DOCK[i])));
        builder.addSlot(CRAFTING_STATION, 64, 23).setSlotName(NOTE).add(new ItemStack(SITE_DOCKET.get()))
                .addRichTooltipCallback(ProcessLayout.hint(text("cases.note")));
        builder.addOutputSlot(84, 23).setSlotName(CASE).add(new ItemStack(SITE_CASE.get()))
                .addRichTooltipCallback(ProcessLayout.hint(text("cases.box")));
        builder.addInvisibleIngredients(INPUT).addItemStacks(List.of(
                new ItemStack(SITE_DOCKET.get()), new ItemStack(SITE_CASE.get())));
    }

    private KitDocketItem.Bill bill = example();
    private ItemStack slip = KitDocketItem.issue(bill), box = ItemStack.EMPTY;
    private List<ItemStack> parts = List.of();
    private int page = -1, count, cycles, pages = bill.pages();
    private boolean opening, supplied;
    private Component pageNumber = Component.empty(), weight = Component.empty(),
            cost = Component.empty(), time = Component.empty();

    StowagePlate(MachineRecipe recipe) {
        super(recipe, new Modes(text("cases.pack"), text("cases.open")), new Track(SEEK_L, 112, SEEK_R - SEEK_L));
        prepare();
    }

    void focus(IFocusGroup focuses) {
        for (var focus : focuses.getAllFocuses()) {
            var stack = focus.getTypedValue().getItemStack().orElse(ItemStack.EMPTY);
            if (stack.is(SITE_DOCKET.get())) {
                var suppliedBill = stack.get(EQUIPMENT_BILL.get());
                if (suppliedBill == null) continue;
                bill = suppliedBill;
            } else if (stack.is(SITE_CASE.get()) && SiteCaseItem.units(stack) > 0) {
                var suppliedBox = stack.get(CASE_PARTS.get());
                if (suppliedBox == null) continue;
                bill = suppliedBox.stock();
                selectUpgrade(true);
            } else continue;
            pages = bill.pages();
            slip = KitDocketItem.issue(bill);
            supplied = true;
            page = -1;
            prepare();
            return;
        }
    }

    @Override boolean adjustable(IRecipeSlotDrawable slot) {
        var name = slot.getSlotName().orElse("");
        return NOTE.equals(name) || CASE.equals(name);
    }

    @Override void displayOrder(IRecipeSlotDrawable slot) {
        var next = NOTE.equals(slot.getSlotName().orElse("")) ? slip : box;
        if (!ItemStack.matches(slot.getDisplayedItemStack().orElse(ItemStack.EMPTY), next)) {
            slot.clearDisplayOverrides();
            slot.createDisplayOverrides().add(next);
        }
    }

    private static int releases(SiteCaseItem.Contents load) {
        int ticks = 1; // returning the emptied case is a separate trip
        for (var row : load.stock().rows()) ticks += strokes(row.target());
        return ticks;
    }

    private static Component duration(int cycles) {
        return Component.literal(EngineeringUnits.duration(Electrical.seconds(cycles * INTERVAL)));
    }

    private void prepare() {
        int next = Math.clamp(preview().setting(0, 0), 0, pages - 1);
        if (page == next && opening == upgraded()) return;
        page = next;
        opening = upgraded();
        var load = bill.page(page);
        count = load.size();
        parts = load.stock().rows().stream().map(row -> new ItemStack(row.item(), row.target())).toList();
        box = new ItemStack(SITE_CASE.get());
        box.set(CASE_PARTS.get(), load);
        pageNumber = Component.literal((page + 1) + " / " + pages);
        weight = Component.literal(count + " / " + SiteCaseItem.LIMIT);
        cycles = opening ? releases(load) : strokes(count);
        cost = Component.literal(EngineeringUnits.energy(STEP_J * cycles));
        time = duration(cycles);
        preview().cycleTicks(cycles * INTERVAL, now());
    }

    private int units(ItemStack stack) {
        return opening ? strokes(stack.getCount()) : stack.getCount();
    }

    private int rowAt(double phase) {
        double point = Math.min(Math.nextDown(1.0), phase) * (opening ? cycles : count);
        for (int i = 0; i < parts.size(); i++) {
            point -= units(parts.get(i));
            if (point < 0) return i;
        }
        return -1;
    }

    @Override Component stage(double phase) {
        int line = rowAt(phase);
        if (line < 0) return text("cases.back");
        return parts.get(line).getHoverName();
    }

    @Override int keyAt(double x, double y) {
        if (y >= 21 && y < 40 && pages > 1) {
            if (x >= 108 && x < 125) return BACK;
            if (x >= 182 && x < 201) return NEXT;
        }
        if (x < X || x >= X + 4 * W || y < Y || y >= Y + 3 * H) return -1;
        int row = (int) (x - X) / W + (int) (y - Y) / H * 4;
        return row < parts.size() ? PART + row : -1;
    }

    @Override boolean regulator(double x, double y) {
        return pages > 1 && x >= 125 && x < 182 && y >= 21 && y < 40;
    }

    @Override void adjust(double x, double y) {
        preview().settingAt(0, Math.clamp((int) Math.round((x - 126) * (pages - 1) / 54), 0, pages - 1));
        prepare();
    }

    @Override void pressKey(int code) {
        if (code == BACK || code == NEXT) {
            preview().settingAt(0, Math.floorMod(page + (code == NEXT ? 1 : -1), pages));
            prepare();
        } else if (code >= PART && code - PART < parts.size()) {
            int before = 0;
            for (int i = 0; i < code - PART; i++) before += units(parts.get(i));
            preview().seek((before + .5) / (opening ? cycles : count), now());
        }
    }

    private static void blit(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) {
        g.blit(GuiPipeline.TEXTURED, PRESS, x, y, u, v, w, h, 64, 64);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        prepare();
        int tone = opening ? GOLD : MINT;
        float phase = frame.phase();
        int row = rowAt(phase);
        int pulse = Math.min((int) (cycles * phase), cycles - 1);
        float beat = cycles * phase - pulse;
        boolean returning = opening && row < 0;
        boolean stamping = !opening && pulse == cycles - 1;
        int lift = stamping || opening && !returning ? Math.round(5 * (float) Math.pow(Math.sin(beat * Math.PI), 2)) : 0;

        ProcessArt.text(g, pageNumber, 153, 25, 55, supplied ? MINT : PAPER);
        if (pages > 1) {
            int pos = 126 + Math.round(54F * page / (pages - 1));
            g.fill(126, 35, pos + 1, 36, 0xFF7CB4AC);
            g.fill(pos - 1, 34, pos + 2, 38, adjusting() ? PAPER : GOLD);
            if (overKey(BACK)) g.fill(110, 23, 125, 38, 0x55FFD49A);
            if (overKey(NEXT)) g.fill(183, 23, 198, 38, 0x55FFD49A);
        } else {
            g.fill(110, 23, 125, 38, 0xB5121F25);
            g.fill(183, 23, 198, 38, 0xB5121F25);
        }

        for (int i = 0; i < parts.size(); i++) {
            int x = X + i % 4 * W, y = Y + i / 4 * H;
            var item = parts.get(i);
            if (i == row || overKey(PART + i)) {
                g.fill(x, y, x + W, y + H, overKey(PART + i) ? PAPER : tone);
                g.fill(x + 1, y + 1, x + W - 1, y + H - 1, 0xFF263746);
            }
            g.item(item, x + 2, y + 2);
            g.itemDecorations(Minecraft.getInstance().font, item, x + 2, y + 2);
        }
        ProcessArt.text(g, weight, 178, 108, 44, count == SiteCaseItem.LIMIT ? GOLD : PAPER);
        ProcessArt.text(g, WATTS, 18, 43, 31, GOLD);
        ProcessArt.text(g, cost, 52, 43, 34, SILVER);
        ProcessArt.text(g, time, 87, 43, 31, PAPER);

        // Closing takes the whole sheet in one stroke. Unloading indexes a
        // single SKU every half second, then sends the empty case back.
        int tick = (int) (phase * cycles * INTERVAL);
        Transmission.belt(g, 4, 79, 96, tick, false);
        blit(g, 36, 57 + lift, 0, 0, 32, 14);
        g.fill(45, 57, 45 + Math.round(phase * 14), 60, tone);
        int travel = opening || stamping ? Math.round(Math.clamp((beat - .46F) / .54F, 0F, 1F) * 33) : 0;
        if (returning) {
            blit(g, 42 + travel, 67, 0, 32, 20, 16);
        } else if (opening) {
            blit(g, 42, 67, 0, 32, 20, 16);
            if (beat >= .36F) g.item(parts.get(row), 44 + travel, 63);
            if (pulse == 0 && beat < .36F) g.item(box, 6, 62);
        } else {
            blit(g, 42 + travel, 67, 0, stamping && beat > .52F ? 16 : 32, 20, 16);
            g.item(parts.get(row), 7 + Math.round(beat * 18), 62);
        }
        for (int i = 0; i < 8; i++) {
            int x = 40 + i * 3;
            g.fill(x, 93, x + 2, 96, i < Math.round(8 * phase) ? tone : 0xFF3F505A);
        }

        int thumb = SEEK_L + Math.round(phase * (SEEK_R - SEEK_L));
        if (thumb > SEEK_L) g.fill(SEEK_L, 110, thumb, 113, tone);
        for (int i = 1; i < cycles; i++) {
            int x = SEEK_L + Math.round(i * (SEEK_R - SEEK_L) / (float) cycles);
            g.fill(x, 109, x + 1, 114, INK);
        }
        blit(g, thumb - 4, 105, opening ? 23 : 33, 16, 9, 13);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean unload, Ratings ignored) {
        prepare();
        int steps = unload ? releases(bill.page(page)) : strokes(count);
        tip.add(text(unload ? "cases.remove" : "cases.fill"));
        tip.add(text("cases.terms", duration(steps), EngineeringUnits.energy(STEP_J * steps)));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        prepare();
        int key = keyAt(x, y);
        if (key >= PART) {
            var item = parts.get(key - PART);
            tip.add(text("cases.row", item.getHoverName(), item.getCount()));
            tip.add(text("cases.pause"));
        } else if (x >= 106 && y < 42) {
            tip.add(text(supplied ? "cases.actual" : "cases.example", bill.total(), pages));
            if (pages > 1) tip.add(text("cases.scrub"));
        } else if (x < 106 && y >= 42 && y < 103) {
            describeMode(tip, opening, rates());
        } else if (x >= 155 && y > 102) {
            tip.add(text("cases.bound", count, SiteCaseItem.LIMIT));
        }
    }
}
