package io.github.tki_sor.veilmatics.client.jei;

import static io.github.tki_sor.veilmatics.bootstrap.ContentRegistry.*;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipe.text;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.card;
import static io.github.tki_sor.veilmatics.client.jei.MachineRecipes.stack;
import static io.github.tki_sor.veilmatics.client.process.ProcessArt.*;
import static io.github.tki_sor.veilmatics.simulation.BandingCycle.*;
import static io.github.tki_sor.veilmatics.simulation.BandTransit.SEGMENTS;
import static mezz.jei.api.recipe.RecipeIngredientRole.CRAFTING_STATION;
import static mezz.jei.api.recipe.RecipeIngredientRole.INPUT;

import io.github.tki_sor.veilmatics.client.ParcelInk;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Machine;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Port;
import io.github.tki_sor.veilmatics.client.jei.MachineRecipe.Stack;
import io.github.tki_sor.veilmatics.client.process.ProcessArt;
import io.github.tki_sor.veilmatics.client.process.Transmission;
import io.github.tki_sor.veilmatics.server.ParcelItem;
import io.github.tki_sor.veilmatics.simulation.BandTransit;
import io.github.tki_sor.veilmatics.simulation.Electrical;
import io.github.tki_sor.veilmatics.simulation.EngineeringUnits;
import java.util.List;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.recipe.IFocusGroup;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/// One live freight manifest, not a crafting shortcut. The selector changes
/// a real JEI stack at each end. The return press opens the exact same lot.
final class BandingPlate extends ProcessPlate {
    private static final Identifier PARTS = texture("banding_parts");
    private static final String LOOSE = "veilmatics.banding.loose", WRAP = "veilmatics.banding.wrap";
    private static final String[] FIT = {"press", "lane", "drive", "crate"};
    private static final int MINUS = 1, PLUS = 2, STOCK = 3, PRESET = 4;
    private static final int ORIGIN = 117, EXTENT = 62, IN = 39, OUT = 165;
    private static final String[] STAGE = {"seal", "ride", "open", "receive"};
    private static final BandTransit BASIC = new BandTransit(DEFAULT, false);
    private static final BandTransit FAST = new BandTransit(DEFAULT, true);
    private static final Component CYCLE = duration(CYCLE_TICKS);
    private static final Component COST = Component.literal(EngineeringUnits.energy(CYCLE_J));
    private static final List<Item> GOODS = BuiltInRegistries.ITEM.stream()
            .filter(ParcelItem::permitted).filter(i -> ParcelItem.loose(i.getDefaultInstance())).toList();
    private static final int COPPER = GOODS.indexOf(Items.COPPER_INGOT);

    private BandTransit trial = BASIC;
    private int selected = -1, active = -1, tint;
    private ItemStack raw = ItemStack.EMPTY, wrapped = ItemStack.EMPTY;
    private Component looseTime = Component.empty(), packageTime = Component.empty();
    private Component railTime = Component.empty(), quantity = Component.empty();

    static MachineRecipe recipe() {
        return card(Machine.WAREHOUSING, "banding", "band.title",
                List.of(new Stack(Port.LEFT, GOODS, DEFAULT)),
                List.of(stack(Port.TOP, BANDER_ITEM.get(), 2), stack(Port.FRONT, BELT_ITEM.get(), SEGMENTS),
                        new Stack(Port.BOTTOM, List.of(POWER_CABLE_ITEM.get(), SHAFT_ITEM.get()), 1),
                        new Stack(Port.REAR, List.of(WORKS_CRATE_ITEM.get(), Items.BARREL), 2)),
                List.of(stack(Port.RIGHT, PARCEL.get(), 1)),
                new ProcessStats(ProcessStats.Power.GRID_IN, BASIC.energy(), BASIC.sealed(), FAST.sealed()),
                text("band.lesson"), text("band.model"));
    }

    static void slots(IRecipeLayoutBuilder builder, MachineRecipe recipe, long bucket) {
        for (int i = 0; i < FIT.length; i++)
            builder.addSlot(CRAFTING_STATION, 4 + 20 * i, 23).addItemStacks(recipe.kept().get(i).displayStacks())
                    .addRichTooltipCallback(ProcessLayout.hint(text("band.fit." + FIT[i])));
        var raw = GOODS.stream().map(item -> new ItemStack(item, Math.min(DEFAULT, size(item)))).toList();
        var sealed = raw.stream().map(ParcelItem::seal).toList();
        builder.addInputSlot(5, 53).setSlotName(LOOSE).addItemStacks(raw)
                .addRichTooltipCallback(ProcessLayout.hint(text("band.stock")));
        builder.addOutputSlot(84, 23).setSlotName(WRAP).addItemStacks(sealed)
                .addRichTooltipCallback(ProcessLayout.hint(text("band.ticket")));
        builder.addInvisibleIngredients(INPUT).addItemStacks(sealed);
    }

    private static final class Travel implements Scrubber {
        int width = 132;
        @Override public boolean contains(double x, double y) {
            return x >= 22 && x < 27 + width && y >= 101 && y < 120;
        }
        @Override public double fraction(double x, double y) { return Math.clamp((x - 24) / width, 0, 1); }
    }

    private final Travel track;

    BandingPlate(MachineRecipe recipe) { this(recipe, new Travel()); }

    private BandingPlate(MachineRecipe recipe, Travel track) {
        super(recipe, new Modes(text("band.slow"), text("band.fast")), track);
        this.track = track;
    }

    private static int size(Item item) { return Math.min(64, item.getDefaultInstance().getMaxStackSize()); }

    void focus(IFocusGroup focuses) {
        for (var focus : focuses.getAllFocuses()) {
            var stack = focus.getTypedValue().getItemStack().orElse(ItemStack.EMPTY);
            var band = ParcelItem.lot(stack);
            int index = GOODS.indexOf(band == null ? stack.getItem() : band.material().value());
            if (index < 0) continue;
            preview().settingAt(0, index);
            if (band != null) preview().settingAt(1, band.count());
            return;
        }
    }

    private int choice() { return Math.clamp(preview().setting(0, COPPER), 0, GOODS.size() - 1); }
    private int limit() { return size(GOODS.get(choice())); }
    private int pieces() { return Math.clamp(preview().setting(1, DEFAULT), 2, limit()); }

    @Override boolean adjustable(IRecipeSlotDrawable slot) {
        String name = slot.getSlotName().orElse("");
        return LOOSE.equals(name) || WRAP.equals(name);
    }

    @Override void displayOrder(IRecipeSlotDrawable slot) {
        var order = LOOSE.equals(slot.getSlotName().orElse("")) ? raw : wrapped;
        var before = slot.getDisplayedItemStack().orElse(ItemStack.EMPTY);
        if (!ItemStack.matches(before, order)) {
            slot.clearDisplayOverrides();
            slot.createDisplayOverrides().add(order);
        }
    }

    private static Component duration(int ticks) {
        return Component.literal(EngineeringUnits.duration(Electrical.seconds(ticks)));
    }

    /// A restored JEI screen can have a different sample, speed and playhead.
    private void prepare() {
        int index = choice(), count = pieces();
        if (selected == index && active == count && trial.fast() == upgraded()) return;
        selected = index;
        active = count;
        trial = new BandTransit(count, upgraded());
        raw = new ItemStack(GOODS.get(index), count);
        wrapped = ParcelItem.seal(raw);
        tint = ParcelInk.color(raw.getItem());
        quantity = Component.literal(Integer.toString(count));
        looseTime = duration(trial.loose());
        packageTime = duration(trial.sealed());
        railTime = duration(trial.lane());
    }

    @Override int keyAt(double x, double y) {
        if (y >= 21 && y < 42) {
            if (x >= 102 && x < 115) return MINUS;
            if (x >= 187 && x < 202) return PLUS;
        }
        if (y >= 44 && y < 81 && x >= 181 && x < 202) return STOCK;
        if (y >= 44 && y < 63 && x >= 82 && x < 122) return PRESET;
        return -1;
    }

    @Override void pressKey(int code) {
        if (code == STOCK) preview().settingAt(0, (choice() + 1) % GOODS.size());
        if (code == PRESET) preview().settingAt(1, pieces() == limit() ? 2 : Math.min(limit(), next(pieces())));
        if (code == MINUS || code == PLUS)
            preview().settingAt(1, Math.clamp(pieces() + (code == PLUS ? 1 : -1), 2, limit()));
    }

    @Override boolean regulator(double x, double y) {
        return x >= 115 && x < 187 && y >= 21 && y < 42;
    }

    @Override void adjust(double x, double y) {
        double along = Math.clamp((x - ORIGIN) / EXTENT, 0, 1);
        preview().settingAt(1, 2 + (int) Math.round(along * (limit() - 2)));
    }

    @Override Component stage(double phase) {
        var model = upgraded() ? FAST : BASIC;
        double t = phase * model.sealed();
        int step = t < CYCLE_TICKS ? 0 : t < CYCLE_TICKS + model.lane() ? 1 : t < model.sealed() ? 2 : 3;
        return text("band.stage." + STAGE[step]);
    }

    @Override void drawProcess(GuiGraphicsExtractor g, ProcessPreview.Frame frame) {
        prepare();
        float t = frame.phase() * trial.sealed();
        int at = ORIGIN + Math.round(EXTENT * (active - 2f) / Math.max(1, limit() - 2));
        if (at > ORIGIN) g.fill(ORIGIN, 30, at, 32, MINT);
        part(g, at - 3, 24, adjusting() ? 8 : 0, 36, 7, 14);
        if (overKey(MINUS)) g.fill(102, 23, 115, 39, 0x48FFF0C4);
        if (overKey(PLUS)) g.fill(187, 23, 201, 39, 0x48FFF0C4);

        int pedal = (int) Math.floor((t - CYCLE_TICKS) / trial.step());
        Transmission.belt(g, 54, 70, 96, (int) t, trial.fast());
        for (int i = 0; i <= SEGMENTS; i++) {
            int x = 55 + i * 13;
            g.fill(x, 78, x + 3, 79, i == pedal - 1 ? MINT : 0xFF42606A);
        }
        ProcessArt.text(g, quantity, 102, 43, 22, overKey(PRESET) ? GOLD : PAPER);
        ProcessArt.text(g, COST, 67, 43, 27, GOLD);
        ProcessArt.text(g, COST, 137, 43, 27, GOLD);
        ProcessArt.text(g, CYCLE, 67, 53, 27, SILVER);
        ProcessArt.text(g, CYCLE, 137, 53, 27, SILVER);
        ProcessArt.text(g, railTime, 102, 53, 34, SILVER);
        if (overKey(STOCK)) g.fill(181, 50, 200, 72, 0x4951D9C0);
        g.item(raw, 183, 53);
        g.itemDecorations(Minecraft.getInstance().font, raw, 183, 53);
        // Reuse the actual goods here too. The little race legend must not
        // keep showing copper when JEI focused, for example, an amethyst lot.
        g.fill(4, 83, 20, 99, INK);
        g.fill(4, 102, 20, 118, INK);
        g.item(raw, 4, 83);
        g.item(wrapped, 4, 102);
        int x = IN + Math.round((OUT - IN) * trial.position(t));
        boolean belted = t >= TICKS && t < trial.sealed() - TICKS;
        // The drop is physically squeezed between the jaws. Its pigment
        // remains that of the live JEI material throughout both strokes.
        float seal = trial.closure(t, false), open = trial.closure(t, true);
        int jaw = Math.round(Math.max(seal, open) * 3);
        g.fill(x - 5, 63 + jaw, x + 5, 70, tint);
        part(g, x - 6, 62 + jaw, belted ? 13 : 0, 15, 12, 8 - jaw);
        jaw(g, IN, seal);
        jaw(g, OUT, open);

        int longer = Math.max(trial.loose(), trial.sealed());
        int free = Math.round(132f * trial.loose() / longer);
        int strapped = Math.round(132f * trial.sealed() / longer);
        track.width = strapped;
        float race = t / longer;
        int elapsed = Math.round(race * 132);
        scale(g, 91, free, Math.min(elapsed, free), 0xFFD89058, looseTime);
        scale(g, 110, strapped, elapsed, MINT, packageTime);
        // Use a shared clock: a two-piece lot can actually lose the race.
        int cut = Math.round(CYCLE_TICKS * 132f / longer);
        g.fill(24 + cut, 106, 25 + cut, 114, INK);
        g.fill(24 + strapped - cut, 106, 25 + strapped - cut, 114, INK);
        int marker = 24 + elapsed;
        g.fill(marker, 88, marker + 1, 115, 0xA4FCE3B3);
        part(g, marker - 2, 113, 31, 18, 5, 4);
        int delivered = trial.looseReceived((int) t);
        for (int i = 0; i < trial.pieces(); i++) {
            int edge = 24 + Math.round((trial.lane() + 2 * i * trial.step()) * 132f / longer);
            g.fill(edge, 88, edge + 1, 91, i < delivered ? PAPER : INK);
        }
    }

    private static void scale(GuiGraphicsExtractor g, int y, int length, int progress, int color, Component time) {
        if (length > 0) g.fill(24, y - 3, 24 + length, y + 3, 0xFF324753);
        if (progress > 0) g.fill(24, y - 2, 24 + progress, y + 2, color);
        g.fill(24 + length, y - 4, 25 + length, y + 4, color);
        ProcessArt.text(g, time, 180, y - 4, 38, color);
    }

    private static void jaw(GuiGraphicsExtractor g, int x, float punch) {
        int travel = Math.round(punch * 8);
        part(g, x - 9, 48 + travel, 0, 0, 18, 9);
        if (travel > 0) g.fill(x - 3, 48, x + 3, 48 + travel, 0xFF677B83);
        if (travel > 2) g.fill(x - 2, 45, x + 2, 47, GOLD);
    }

    private static void part(GuiGraphicsExtractor g, int x, int y, int u, int v, int width, int height) {
        g.blit(GuiPipeline.TEXTURED, PARTS, x, y, u, v, width, height, 64, 64);
    }

    @Override void describeMode(ITooltipBuilder tip, boolean fast, Ratings ignored) {
        var route = new BandTransit(pieces(), fast);
        tip.add(text("band.lane", SEGMENTS, duration(route.lane())));
        tip.add(text("band.threshold", route.threshold()));
        tip.add(text("band.model"));
    }

    @Override void describeProcess(ITooltipBuilder tip, double x, double y) {
        prepare();
        int action = keyAt(x, y);
        if (action == STOCK) {
            tip.add(raw.getHoverName());
            tip.add(text("band.choose"));
        } else if (action == MINUS || action == PLUS || action == PRESET || regulator(x, y)) {
            tip.add(text("band.size", active, limit()));
            tip.add(text("band.sample"));
            tip.add(text("band.threshold", trial.threshold()));
        } else if (y >= 82) {
            tip.add(text("band.race", active, looseTime, packageTime));
            int gap = trial.saved();
            tip.add(text(gap > 0 ? "band.win" : gap < 0 ? "band.loss" : "band.tie", duration(Math.abs(gap))));
            tip.add(text("band.cost", EngineeringUnits.energy(trial.energy())));
            tip.add(text("band.model"));
        } else if (x >= 54 && x <= 150 && y >= 63) {
            tip.add(text("band.lane", SEGMENTS, railTime));
            tip.add(text("band.cargo", active));
        } else if (y >= 43 && x >= 23 && x <= 181) {
            tip.add(text(x < 102 ? "band.bind" : "band.strip", active, raw.getHoverName()));
            tip.add(text("band.actuator", CYCLE, COST, EngineeringUnits.power(Electrical.watts(STEP_J, TICKS))));
            tip.add(text("band.order"));
        }
    }
}
